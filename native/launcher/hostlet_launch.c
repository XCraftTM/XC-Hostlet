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
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>

typedef unsigned char jboolean;
typedef int jint;

typedef int (*jli_launch_fn)(int argc, char **argv, int jargc, const char **jargv, int appclassc,
                             const char **appclassv, const char *fullversion, const char *dotversion,
                             const char *pname, const char *lname, jboolean javaargs,
                             jboolean cpwildcard, jboolean javaw, jint ergo);

int main(int argc, char **argv) {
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
    /* The runtime home is found by JLI from the location of libjli.so (GetApplicationHomeFromDll).
     * Version strings are only used for -version output. */
    return launch(argc, argv, 0, NULL, 0, NULL, "1.8.0-internal", "1.8", "java", "openjdk",
                  0 /* javaargs */, 1 /* cpwildcard */, 0 /* javaw */, 0 /* ergo */);
}
