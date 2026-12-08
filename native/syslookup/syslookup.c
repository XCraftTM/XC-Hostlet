/*
 * A replacement for the Java runtime's libsyslookup.so, the library through which Java code looks
 * up functions of the C library (java.lang.foreign, "default lookup"). It depends on the same
 * system libraries as the original, so everything they have is still found, and adds the few
 * functions other systems' C libraries have and Android's does not. Programs that bind them at
 * start (Minecraft 26.4's system report, through OSHI) fail to initialise without them.
 *
 * The login records these functions read do not exist on Android: there is nothing to return.
 */
#include <stddef.h>

struct utmpx;

void setutxent(void) {}
struct utmpx *getutxent(void) { return NULL; }
void endutxent(void) {}
