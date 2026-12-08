/*
 * hostlet_exec: lets programs from downloaded packages (Node.js, Python and what they start:
 * npm, pip, scripts in node_modules/.bin, ...) work inside an Android app.
 *
 * It is loaded into those programs with LD_PRELOAD and changes three things:
 *
 * 1. Starting programs. Android refuses to execute files from an app's data folder. Every exec*
 *    call is therefore rewritten: a native program is started through the system's program
 *    loader (linker64 <program> <args>), and a script through the interpreter its first line
 *    names ("#!/usr/bin/env node"), which is started the same way. Programs of the system itself
 *    (/system/bin/sh, ...) are started unchanged.
 *
 * 2. "Who am I". A program started through the loader sees the loader as /proc/self/exe. Node
 *    and npm use that path to start more copies of themselves, so reading it gives the real
 *    program instead (HOSTLET_EXE, set at every rewritten start).
 *
 * 3. Fixed paths. The packages come from Termux and carry its install folder in a few places
 *    (certificates, resolver config, script headers). Paths below that folder are redirected
 *    to where the packages really are (HOSTLET_PREFIX).
 */
#define _GNU_SOURCE
#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <unistd.h>

#define PACKAGED "/data/data/com.termux/files/usr"
#define LOADER "/system/bin/linker64"
#define SHELL "/system/bin/sh"
#define MAX_ARGS 4096

extern char **environ;

#define REAL(ret, name, ...)                                         \
    static ret (*real_##name)(__VA_ARGS__);                          \
    static void load_##name(void) {                                  \
        if (real_##name == NULL) real_##name = (ret (*)(__VA_ARGS__))dlsym(RTLD_NEXT, #name); \
    }

/* A path below the packages' original folder, moved to where they are installed. */
static const char *remap(const char *path, char *buf, size_t size) {
    if (path == NULL) return path;
    size_t len = sizeof(PACKAGED) - 1;
    if (strncmp(path, PACKAGED, len) != 0 || (path[len] != '/' && path[len] != '\0')) return path;
    const char *prefix = getenv("HOSTLET_PREFIX");
    if (prefix == NULL) return path;
    snprintf(buf, size, "%s%s", prefix, path + len);
    return buf;
}

/* ------------------------------------------------------------------ fixed paths */

#define OPEN_LIKE(name)                                              \
    int name(const char *path, int flags, ...) {                     \
        static int (*real)(const char *, int, ...);                  \
        if (real == NULL) real = (int (*)(const char *, int, ...))dlsym(RTLD_NEXT, #name); \
        mode_t mode = 0;                                             \
        if (flags & (O_CREAT | O_TMPFILE)) { va_list a; va_start(a, flags); mode = (mode_t)va_arg(a, int); va_end(a); } \
        char buf[PATH_MAX];                                          \
        return real(remap(path, buf, sizeof buf), flags, mode);      \
    }
OPEN_LIKE(open)
OPEN_LIKE(open64)

#define OPENAT_LIKE(name)                                            \
    int name(int dir, const char *path, int flags, ...) {            \
        static int (*real)(int, const char *, int, ...);             \
        if (real == NULL) real = (int (*)(int, const char *, int, ...))dlsym(RTLD_NEXT, #name); \
        mode_t mode = 0;                                             \
        if (flags & (O_CREAT | O_TMPFILE)) { va_list a; va_start(a, flags); mode = (mode_t)va_arg(a, int); va_end(a); } \
        char buf[PATH_MAX];                                          \
        return real(dir, remap(path, buf, sizeof buf), flags, mode); \
    }
OPENAT_LIKE(openat)
OPENAT_LIKE(openat64)

#define FOPEN_LIKE(name)                                             \
    FILE *name(const char *path, const char *mode) {                 \
        static FILE *(*real)(const char *, const char *);            \
        if (real == NULL) real = (FILE *(*)(const char *, const char *))dlsym(RTLD_NEXT, #name); \
        char buf[PATH_MAX];                                          \
        return real(remap(path, buf, sizeof buf), mode);             \
    }
FOPEN_LIKE(fopen)
FOPEN_LIKE(fopen64)

#define STAT_LIKE(name)                                              \
    int name(const char *path, struct stat *st) {                    \
        static int (*real)(const char *, struct stat *);             \
        if (real == NULL) real = (int (*)(const char *, struct stat *))dlsym(RTLD_NEXT, #name); \
        char buf[PATH_MAX];                                          \
        return real(remap(path, buf, sizeof buf), st);               \
    }
STAT_LIKE(stat)
STAT_LIKE(lstat)
/* Programs built for large files call the "64" names; on 64-bit Android they are the same calls. */
int stat64(const char *path, struct stat64 *st) {
    static int (*real)(const char *, struct stat64 *);
    if (real == NULL) real = (int (*)(const char *, struct stat64 *))dlsym(RTLD_NEXT, "stat64");
    char buf[PATH_MAX];
    return real(remap(path, buf, sizeof buf), st);
}

int lstat64(const char *path, struct stat64 *st) {
    static int (*real)(const char *, struct stat64 *);
    if (real == NULL) real = (int (*)(const char *, struct stat64 *))dlsym(RTLD_NEXT, "lstat64");
    char buf[PATH_MAX];
    return real(remap(path, buf, sizeof buf), st);
}

int fstatat64(int dir, const char *path, struct stat64 *st, int flags) {
    static int (*real)(int, const char *, struct stat64 *, int);
    if (real == NULL) real = (int (*)(int, const char *, struct stat64 *, int))dlsym(RTLD_NEXT, "fstatat64");
    char buf[PATH_MAX];
    return real(dir, remap(path, buf, sizeof buf), st, flags);
}

int statx(int dir, const char *path, int flags, unsigned int mask, struct statx *st) {
    static int (*real)(int, const char *, int, unsigned int, struct statx *);
    if (real == NULL) real = (int (*)(int, const char *, int, unsigned int, struct statx *))dlsym(RTLD_NEXT, "statx");
    char buf[PATH_MAX];
    if (real == NULL) return (int)syscall(SYS_statx, dir, remap(path, buf, sizeof buf), flags, mask, st);
    return real(dir, remap(path, buf, sizeof buf), flags, mask, st);
}

/* What open() without a mode becomes in programs built with extra checks. */
int __open_2(const char *path, int flags) {
    static int (*real)(const char *, int);
    if (real == NULL) real = (int (*)(const char *, int))dlsym(RTLD_NEXT, "__open_2");
    char buf[PATH_MAX];
    return real(remap(path, buf, sizeof buf), flags);
}

int __openat_2(int dir, const char *path, int flags) {
    static int (*real)(int, const char *, int);
    if (real == NULL) real = (int (*)(int, const char *, int))dlsym(RTLD_NEXT, "__openat_2");
    char buf[PATH_MAX];
    return real(dir, remap(path, buf, sizeof buf), flags);
}

char *realpath(const char *path, char *resolved) {
    static char *(*real)(const char *, char *);
    if (real == NULL) real = (char *(*)(const char *, char *))dlsym(RTLD_NEXT, "realpath");
    char buf[PATH_MAX];
    return real(remap(path, buf, sizeof buf), resolved);
}

int fstatat(int dir, const char *path, struct stat *st, int flags) {
    static int (*real)(int, const char *, struct stat *, int);
    if (real == NULL) real = (int (*)(int, const char *, struct stat *, int))dlsym(RTLD_NEXT, "fstatat");
    char buf[PATH_MAX];
    return real(dir, remap(path, buf, sizeof buf), st, flags);
}

REAL(int, access, const char *, int)
int access(const char *path, int mode) {
    load_access();
    char buf[PATH_MAX];
    return real_access(remap(path, buf, sizeof buf), mode);
}

int faccessat(int dir, const char *path, int mode, int flags) {
    static int (*real)(int, const char *, int, int);
    if (real == NULL) real = (int (*)(int, const char *, int, int))dlsym(RTLD_NEXT, "faccessat");
    char buf[PATH_MAX];
    return real(dir, remap(path, buf, sizeof buf), mode, flags);
}

DIR *opendir(const char *path) {
    static DIR *(*real)(const char *);
    if (real == NULL) real = (DIR *(*)(const char *))dlsym(RTLD_NEXT, "opendir");
    char buf[PATH_MAX];
    return real(remap(path, buf, sizeof buf));
}

/* ------------------------------------------------------------------ who am I */

REAL(ssize_t, readlink, const char *, char *, size_t)

/* The real program when [path] asks for this process's program and that is the loader; else -1. */
static ssize_t self_exe(const char *path, char *out, size_t size) {
    if (path == NULL || strcmp(path, "/proc/self/exe") != 0) return -1;
    const char *exe = getenv("HOSTLET_EXE");
    if (exe == NULL) return -1;
    char now[PATH_MAX];
    /* The system call itself: libc's readlink() is readlinkat(), which is interposed here too and
     * would come straight back. */
    ssize_t n = syscall(SYS_readlinkat, AT_FDCWD, path, now, sizeof now - 1);
    if (n <= 0) return -1;
    now[n] = '\0';
    if (strstr(now, "/linker64") == NULL) return -1;
    size_t len = strlen(exe);
    if (len > size) len = size;
    memcpy(out, exe, len);
    return (ssize_t)len;
}

ssize_t readlink(const char *path, char *out, size_t size) {
    ssize_t self = self_exe(path, out, size);
    if (self >= 0) return self;
    load_readlink();
    char buf[PATH_MAX];
    return real_readlink(remap(path, buf, sizeof buf), out, size);
}

ssize_t readlinkat(int dir, const char *path, char *out, size_t size) {
    static ssize_t (*real)(int, const char *, char *, size_t);
    if (real == NULL) real = (ssize_t (*)(int, const char *, char *, size_t))dlsym(RTLD_NEXT, "readlinkat");
    ssize_t self = self_exe(path, out, size);
    if (self >= 0) return self;
    char buf[PATH_MAX];
    return real(dir, remap(path, buf, sizeof buf), out, size);
}

/* ------------------------------------------------------------------ starting programs */

REAL(int, execve, const char *, char *const *, char *const *)

static int starts_with(const char *s, const char *prefix) { return strncmp(s, prefix, strlen(prefix)) == 0; }

/* Programs of the system may be executed directly. */
static int is_system(const char *path) {
    return starts_with(path, "/system/") || starts_with(path, "/apex/") || starts_with(path, "/vendor/") ||
           starts_with(path, "/product/") || starts_with(path, "/system_ext/") || starts_with(path, "/odm/");
}

static const char *env_get(char *const envp[], const char *name) {
    size_t len = strlen(name);
    if (envp == NULL) return NULL;
    for (char *const *e = envp; *e != NULL; e++)
        if (strncmp(*e, name, len) == 0 && (*e)[len] == '=') return *e + len + 1;
    return NULL;
}

/* Finds [name] in the PATH of [envp]; the result is in [out]. */
static int find_in_path(const char *name, char *const envp[], char *out, size_t size) {
    load_access();
    const char *path = env_get(envp, "PATH");
    if (path == NULL) path = "/system/bin";
    while (*path != '\0') {
        const char *end = strchr(path, ':');
        size_t len = end != NULL ? (size_t)(end - path) : strlen(path);
        if (len > 0 && len + strlen(name) + 2 < size) {
            memcpy(out, path, len);
            out[len] = '/';
            strcpy(out + len + 1, name);
            if (real_access(out, F_OK) == 0) return 1;
        }
        if (end == NULL) break;
        path = end + 1;
    }
    return 0;
}

static const char *base_name(const char *path) {
    const char *slash = strrchr(path, '/');
    return slash != NULL ? slash + 1 : path;
}

static int run(const char *file, char *const argv[], char *const envp[], int depth);

/* Starts a native program from app storage through the system's loader. */
static int run_native(const char *path, char *const argv[], char *const envp[]) {
    int argc = 0;
    while (argv != NULL && argv[argc] != NULL && argc < MAX_ARGS) argc++;
    int envc = 0;
    while (envp != NULL && envp[envc] != NULL) envc++;

    char **args = malloc(sizeof(char *) * (size_t)(argc + 3));
    char **env = malloc(sizeof(char *) * (size_t)(envc + 2));
    char real[PATH_MAX];
    char *exe = malloc(PATH_MAX + 16);
    if (args == NULL || env == NULL || exe == NULL) { errno = ENOMEM; return -1; }

    args[0] = (char *)LOADER;
    args[1] = (char *)path;
    for (int i = 1; i < argc; i++) args[i + 1] = argv[i];
    args[argc < 1 ? 2 : argc + 1] = NULL;

    /* The program learns its own path from HOSTLET_EXE (see self_exe). */
    snprintf(exe, PATH_MAX + 16, "HOSTLET_EXE=%s", realpath(path, real) != NULL ? real : path);
    int n = 0;
    for (int i = 0; i < envc; i++)
        if (!starts_with(envp[i], "HOSTLET_EXE=")) env[n++] = envp[i];
    env[n++] = exe;
    env[n] = NULL;

    load_execve();
    int result = real_execve(LOADER, args, env);
    int saved = errno;
    free(args); free(env); free(exe);
    errno = saved;
    return result;
}

/* Starts a script through the interpreter its first line names. */
static int run_script(const char *path, char *header, char *const argv[], char *const envp[], int depth) {
    /* "#! interpreter [one argument]" */
    char *line = header + 2;
    char *end = strchr(line, '\n');
    if (end != NULL) *end = '\0';
    while (*line == ' ' || *line == '\t') line++;
    char *arg = line;
    while (*arg != '\0' && *arg != ' ' && *arg != '\t') arg++;
    if (*arg != '\0') { *arg++ = '\0'; while (*arg == ' ' || *arg == '\t') arg++; }
    for (char *t = arg + strlen(arg); t > arg && (t[-1] == ' ' || t[-1] == '\t' || t[-1] == '\r'); ) *--t = '\0';
    if (*arg == '\0') arg = NULL;
    if (*line == '\0') { errno = ENOEXEC; return -1; }

    char mapped[PATH_MAX], found[PATH_MAX];
    const char *interpreter = remap(line, mapped, sizeof mapped);
    load_access();

    /* "env node": the program is looked up in the PATH; "-S" and options of env are not needed here. */
    if (strcmp(base_name(interpreter), "env") == 0 && arg != NULL) {
        if (starts_with(arg, "-S")) { arg += 2; while (*arg == ' ') arg++; }
        char *rest = strchr(arg, ' ');
        if (rest != NULL) { *rest++ = '\0'; while (*rest == ' ') rest++; }
        if (!find_in_path(arg, envp, found, sizeof found)) { errno = ENOENT; return -1; }
        interpreter = found;
        arg = (rest != NULL && *rest != '\0') ? rest : NULL;
    } else if (real_access(interpreter, F_OK) != 0) {
        /* "/bin/sh", "/usr/bin/python3": paths of other systems; the name is what counts. */
        const char *name = base_name(interpreter);
        if (strcmp(name, "sh") == 0 || strcmp(name, "bash") == 0 || strcmp(name, "dash") == 0) interpreter = SHELL;
        else if (find_in_path(name, envp, found, sizeof found)) interpreter = found;
        else { errno = ENOENT; return -1; }
    }

    int argc = 0;
    while (argv != NULL && argv[argc] != NULL && argc < MAX_ARGS) argc++;
    char **args = malloc(sizeof(char *) * (size_t)(argc + 4));
    if (args == NULL) { errno = ENOMEM; return -1; }
    int n = 0;
    args[n++] = (char *)interpreter;
    if (arg != NULL) args[n++] = arg;
    args[n++] = (char *)path;
    for (int i = 1; i < argc; i++) args[n++] = argv[i];
    args[n] = NULL;
    int result = run(interpreter, args, envp, depth + 1);
    int saved = errno;
    free(args);
    errno = saved;
    return result;
}

/* The exec every variant ends in. [file] is a path, not a name to look up. */
static int run(const char *file, char *const argv[], char *const envp[], int depth) {
    load_execve();
    char mapped[PATH_MAX];
    const char *path = remap(file, mapped, sizeof mapped);
    if (path == NULL || depth > 4 || is_system(path)) return real_execve(path, argv, envp);

    /* A shell anywhere else ("/bin/sh", the packages' own path) is the system's shell. Its path is
     * not resolved first: Android refuses to resolve links that lead to system programs. */
    const char *name = base_name(path);
    if (strcmp(name, "sh") == 0 || strcmp(name, "bash") == 0 || strcmp(name, "dash") == 0) return real_execve(SHELL, argv, envp);

    char header[512];
    static int (*real_open)(const char *, int, ...);
    if (real_open == NULL) real_open = (int (*)(const char *, int, ...))dlsym(RTLD_NEXT, "open");
    int fd = real_open(path, O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return -1;
    ssize_t n = read(fd, header, sizeof header - 1);
    close(fd);
    if (n < 4) return real_execve(path, argv, envp);
    header[n] = '\0';

    if (memcmp(header, "\177ELF", 4) == 0) return run_native(path, argv, envp);
    if (header[0] == '#' && header[1] == '!') return run_script(path, header, argv, envp, depth);
    /* Anything else: the caller decides (a shell runs such a file itself after ENOEXEC). */
    errno = ENOEXEC;
    return -1;
}

/* Like execvp: a name without a slash is looked up in the PATH of [envp]. */
static int run_search(const char *file, char *const argv[], char *const envp[]) {
    if (file == NULL || *file == '\0') { errno = ENOENT; return -1; }
    if (strchr(file, '/') != NULL) return run(file, argv, envp, 0);
    char found[PATH_MAX];
    if (!find_in_path(file, envp, found, sizeof found)) { errno = ENOENT; return -1; }
    return run(found, argv, envp, 0);
}

int execve(const char *file, char *const argv[], char *const envp[]) { return run(file, argv, envp, 0); }
int execv(const char *file, char *const argv[]) { return run(file, argv, environ, 0); }
int execvp(const char *file, char *const argv[]) { return run_search(file, argv, environ); }
int execvpe(const char *file, char *const argv[], char *const envp[]) { return run_search(file, argv, envp); }

/* The list forms collect their arguments first. [with_env]: an environment follows the NULL. */
#define COLLECT(with_env)                                            \
    char *args[256];                                                 \
    int n = 0;                                                       \
    args[n++] = (char *)arg0;                                        \
    va_list list;                                                    \
    va_start(list, arg0);                                            \
    while (args[n - 1] != NULL && n < 255) args[n++] = va_arg(list, char *); \
    args[n < 256 ? n : 255] = NULL;                                  \
    char *const *envp = (with_env) ? va_arg(list, char *const *) : environ; \
    va_end(list);

int execl(const char *file, const char *arg0, ...) { COLLECT(0) return run(file, args, envp, 0); }
int execlp(const char *file, const char *arg0, ...) { COLLECT(0) return run_search(file, args, envp); }
int execle(const char *file, const char *arg0, ...) { COLLECT(1) return run(file, args, envp, 0); }
