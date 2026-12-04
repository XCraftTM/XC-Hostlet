package dev.xcrafttm.hostlet.tunnel

/** The playit.gg agent in libhostletplayit.so (native/playit). */
object PlayitNative {
    init { System.loadLibrary("hostletplayit") }

    /** Starts (or restarts) the agent with the account's secret key. */
    external fun start(secret: String, apiUrl: String)

    external fun stop()

    /** The agent's state as JSON (see [AgentState]). */
    external fun state(): String
}
