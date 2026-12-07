/*
 * hostlet-launch: starts a Java runtime that lives in app-writable storage.
 *
 * Android 10+ refuses execve() of files in an app's data directory (W^X), but dlopen() from there
 * still works. This small executable is packaged as `libhostletlaunch.so` in the APK's native
 * library directory (which may be executed), loads the runtime's libjli.so and hands over to
 * JLI_Launch, the same entry point the regular `java` launcher uses.
 *
 * Usage: HOSTLET_JLI=<path/to/libjli.so> libhostletlaunch.so [java arguments...]
 * Example: HOSTLET_JLI=/data/.../jre21/lib/libjli.so libhostletlaunch.so -Xmx2G -jar server.jar nogui
 *
 * The libjli path comes from the environment, not argv, because JLI may re-exec /proc/self/exe
 * (this launcher) with the same argv to adjust LD_LIBRARY_PATH.
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <fcntl.h>
#include <stdarg.h>
#include <malloc.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

typedef unsigned char jboolean;
typedef int jint;

/* JLI's argument list (java.base/share/native/libjli/jli_util.h, JDK 9+). */
struct jli_list { char **elements; size_t size; size_t capacity; };
typedef struct jli_list *jli_list;
typedef jli_list (*jli_list_new_fn)(size_t capacity);
typedef void (*jli_list_add_fn)(jli_list list, char *str);
typedef jli_list (*jli_preprocess_arg_fn)(const char *arg, jboolean expand_source_opt);
typedef void (*jli_init_arg_processing_fn)(jboolean has_java_args, jboolean disable_argfile);
typedef jboolean (*jli_add_args_from_env_var_fn)(jli_list args, const char *var_name);

typedef int (*jli_launch_fn)(int argc, char **argv, int jargc, const char **jargv, int appclassc,
                             const char **appclassv, const char *fullversion, const char *dotversion,
                             const char *pname, const char *lname, jboolean javaargs,
                             jboolean cpwildcard, jboolean javaw, jint ergo);

/*
 * Keep stdin/stdout/stderr open.
 *
 * Some Android runtimes close file descriptor 0 by mistake: the Java 8 build's libnet does it
 * while probing for IPv6 on the first network use. The server's console (stdin) is then gone and
 * the number is reused by a socket or /dev/null, so commands never arrive (or garbage does).
 * This executable exports close(), which the dynamic linker prefers over libc's for every library
 * loaded later (the main executable is in the global lookup group), and ignores attempts of the
 * JVM process itself to close 0-2. Child processes (after fork) are not affected.
 */
static pid_t launcher_pid;
static int (*real_close)(int);

__attribute__((visibility("default"))) int close(int fd) {
    if (fd >= 0 && fd <= 2 && getpid() == launcher_pid) return 0;
    if (real_close == NULL) real_close = (int (*)(int))dlsym(RTLD_NEXT, "close");
    return real_close(fd);
}

/*
 * Files of a desktop Linux that Android lacks or hides from apps.
 *
 * Servers (oshi, used for crash reports) read these and warn when they cannot. The app writes
 * stand-ins with what it knows into the folder HOSTLET_SYSROOT; access() and the open() family
 * are redirected there for exactly these paths, and only when the real file is not readable.
 */
static const char *const fake_paths[] = {"/proc/stat", "/proc/version", "/etc/os-release", "/etc/lsb-release", NULL};

static int (*real_access)(const char *, int);

static const char *remap(const char *path, char *buf, size_t size) {
    if (path == NULL || path[0] != '/' || (path[1] != 'p' && path[1] != 'e')) return path;
    for (int i = 0; fake_paths[i] != NULL; i++) {
        if (strcmp(path, fake_paths[i]) != 0) continue;
        const char *root = getenv("HOSTLET_SYSROOT");
        if (root == NULL || root[0] == '\0') return path;
        if (real_access == NULL) real_access = (int (*)(const char *, int))dlsym(RTLD_NEXT, "access");
        if (real_access(path, R_OK) == 0) return path;
        if ((size_t)snprintf(buf, size, "%s%s", root, path) >= size) return path;
        return real_access(buf, R_OK) == 0 ? buf : path;
    }
    return path;
}

__attribute__((visibility("default"))) int access(const char *path, int mode) {
    char buf[512];
    path = remap(path, buf, sizeof buf);
    if (real_access == NULL) real_access = (int (*)(const char *, int))dlsym(RTLD_NEXT, "access");
    return real_access(path, mode);
}

#define OPEN_HOOK(name)                                                                  \
    __attribute__((visibility("default"))) int name(const char *path, int flags, ...) {  \
        static int (*real)(const char *, int, ...);                                      \
        char buf[512];                                                                   \
        mode_t mode = 0;                                                                 \
        if (flags & (O_CREAT | O_TMPFILE)) {                                             \
            va_list ap;                                                                  \
            va_start(ap, flags);                                                         \
            mode = (mode_t)va_arg(ap, int);                                              \
            va_end(ap);                                                                  \
        }                                                                                \
        if (real == NULL) real = (int (*)(const char *, int, ...))dlsym(RTLD_NEXT, #name); \
        return real(remap(path, buf, sizeof buf), flags, mode);                          \
    }

#define OPENAT_HOOK(name)                                                                        \
    __attribute__((visibility("default"))) int name(int dir, const char *path, int flags, ...) { \
        static int (*real)(int, const char *, int, ...);                                         \
        char buf[512];                                                                           \
        mode_t mode = 0;                                                                         \
        if (flags & (O_CREAT | O_TMPFILE)) {                                                     \
            va_list ap;                                                                          \
            va_start(ap, flags);                                                                 \
            mode = (mode_t)va_arg(ap, int);                                                      \
            va_end(ap);                                                                          \
        }                                                                                        \
        if (real == NULL) real = (int (*)(int, const char *, int, ...))dlsym(RTLD_NEXT, #name);  \
        return real(dir, remap(path, buf, sizeof buf), flags, mode);                             \
    }

#undef open
#undef open64
#undef openat
#undef openat64
OPEN_HOOK(open)
OPEN_HOOK(open64)
OPENAT_HOOK(openat)
OPENAT_HOOK(openat64)

/* bionic: mallopt option and value to turn heap pointer tagging off (API 31+). */
#ifndef M_BIONIC_SET_HEAP_TAGGING_LEVEL
#define M_BIONIC_SET_HEAP_TAGGING_LEVEL (-204)
#endif
#ifndef M_HEAP_TAGGING_LEVEL_NONE
#define M_HEAP_TAGGING_LEVEL_NONE 0
#endif

int main(int argc, char **argv) {
    /*
     * On arm64, Android tags heap pointers in their top byte. Java 8's JIT embeds such addresses
     * in instructions and dies with "Field too big for insn". Must happen before any thread
     * starts; a no-op on older Android versions and other architectures.
     */
    mallopt(M_BIONIC_SET_HEAP_TAGGING_LEVEL, M_HEAP_TAGGING_LEVEL_NONE);
    launcher_pid = getpid();
    real_close = (int (*)(int))dlsym(RTLD_NEXT, "close");
    const char *jli_path = getenv("HOSTLET_JLI");
    if (jli_path == NULL || jli_path[0] == '\0') {
        fprintf(stderr, "hostlet-launch: HOSTLET_JLI is not set\n");
        return 2;
    }
    void *jli = dlopen(jli_path, RTLD_NOW | RTLD_GLOBAL);
    if (jli == NULL) {
        fprintf(stderr, "hostlet-launch: cannot load %s: %s\n", jli_path, dlerror());
        return 3;
    }
    jli_launch_fn launch = (jli_launch_fn)dlsym(jli, "JLI_Launch");
    if (launch == NULL) {
        fprintf(stderr, "hostlet-launch: JLI_Launch not found: %s\n", dlerror());
        return 4;
    }
    /*
     * Do what the java launcher's main() does before JLI_Launch on JDK 9+: expand @argfiles
     * (Forge/NeoForge start with @libraries/.../unix_args.txt) and add JDK_JAVA_OPTIONS.
     * Java 8's libjli has none of these functions; it gets the arguments as they are.
     */
    jli_list_new_fn list_new = (jli_list_new_fn)dlsym(jli, "JLI_List_new");
    jli_list_add_fn list_add = (jli_list_add_fn)dlsym(jli, "JLI_List_add");
    jli_preprocess_arg_fn preprocess = (jli_preprocess_arg_fn)dlsym(jli, "JLI_PreprocessArg");
    jli_init_arg_processing_fn init_args = (jli_init_arg_processing_fn)dlsym(jli, "JLI_InitArgProcessing");
    jli_add_args_from_env_var_fn env_args = (jli_add_args_from_env_var_fn)dlsym(jli, "JLI_AddArgsFromEnvVar");
    int margc = argc;
    char **margv = argv;
    if (list_new && list_add && preprocess && init_args && env_args) {
        init_args(0, 0);
        jli_list args = list_new((size_t)argc + 1);
        list_add(args, strdup(argv[0]));
        env_args(args, "JDK_JAVA_OPTIONS");
        for (int i = 1; i < argc; i++) {
            jli_list from_file = preprocess(argv[i], 1);
            if (from_file == NULL) {
                list_add(args, strdup(argv[i]));
            } else {
                for (size_t k = 0; k < from_file->size; k++) list_add(args, from_file->elements[k]);
                free(from_file->elements);
                free(from_file);
            }
        }
        margc = (int)args->size;
        list_add(args, NULL);
        margv = args->elements;
    }
    /* The runtime home is found by JLI from the location of libjli.so (GetApplicationHomeFromDll).
     * Version strings are only used for -version output. */
    return launch(margc, margv, 0, NULL, 0, NULL, "1.8.0-internal", "1.8", "java", "openjdk",
                  0 /* javaargs */, 1 /* cpwildcard */, 0 /* javaw */, 0 /* ergo */);
}
