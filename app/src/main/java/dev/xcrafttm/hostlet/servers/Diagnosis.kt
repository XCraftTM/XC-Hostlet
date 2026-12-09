package dev.xcrafttm.hostlet.servers

import dev.xcrafttm.hostlet.R

/** A known problem found in a server's console, with where it can be fixed. */
data class Problem(val text: Int, val detail: String = "", val fix: Fix? = null, val line: String = "") {
    enum class Fix { Settings, Content }
}

/** Recognizes common reasons a server does not start or run well, without any online service. */
object Diagnosis {
    private class Rule(val pattern: Regex, val text: Int, val fix: Problem.Fix?, val group: Int = 0)

    private val rules = listOf(
        Rule(Regex("""FAILED TO BIND TO PORT|Address already in use""", RegexOption.IGNORE_CASE), R.string.problem_port, Problem.Fix.Settings),
        Rule(Regex("""OutOfMemoryError|GC overhead limit exceeded|Could not reserve enough space"""), R.string.problem_memory, Problem.Fix.Settings),
        Rule(Regex("""UnsupportedClassVersionError|requires Java (\d+)|compiled by a more recent version of the Java Runtime""", RegexOption.IGNORE_CASE), R.string.problem_java, Problem.Fix.Settings),
        Rule(Regex("""You need to agree to the EULA"""), R.string.problem_eula, Problem.Fix.Settings),
        Rule(Regex("""Could not load '?(?:plugins[/\\])?([^']+?\.jar)'?""", RegexOption.IGNORE_CASE), R.string.problem_plugin, Problem.Fix.Content, 1),
        Rule(Regex("""Error occurred while enabling (\S+)"""), R.string.problem_plugin, Problem.Fix.Content, 1),
        Rule(Regex("""Missing or unsupported mandatory dependencies|Incompatible mods? found|requires .+ which is missing|Mod resolution encountered an incompatible mod set""", RegexOption.IGNORE_CASE), R.string.problem_mods, Problem.Fix.Content),
        Rule(Regex("""session\.lock.*already locked|already locked \(possibly by other Minecraft instance\?\)""", RegexOption.IGNORE_CASE), R.string.problem_locked, null),
        Rule(Regex("""Failed to load level|Exception reading .*level\.dat""", RegexOption.IGNORE_CASE), R.string.problem_world, null),
        Rule(Regex("""Can't keep up! Is the server overloaded\?"""), R.string.problem_overloaded, Problem.Fix.Settings),
    )

    private val KILLED = Regex("""^> process exited with code (137|9)$""")

    /** The most recent known problem in [console] (its newest lines), or null. */
    fun find(console: List<String>): Problem? {
        for (line in console.takeLast(300).asReversed()) {
            for (rule in rules) {
                val m = rule.pattern.find(line) ?: continue
                return Problem(rule.text, if (rule.group > 0) m.groupValues.getOrNull(rule.group).orEmpty() else "", rule.fix, line)
            }
        }
        // Nothing in the output explains it: a process that was killed (signal 9) went to Android's
        // low-memory killer, which leaves no message.
        console.takeLast(3).lastOrNull { KILLED.containsMatchIn(it) }?.let { return Problem(R.string.problem_killed, "", Problem.Fix.Settings, it) }
        return null
    }
}
