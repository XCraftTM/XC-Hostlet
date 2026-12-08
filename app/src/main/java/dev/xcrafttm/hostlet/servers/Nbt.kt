package dev.xcrafttm.hostlet.servers

import java.io.DataInputStream
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Reads Minecraft's NBT files (gzip, as used for player data and level.dat) into plain Kotlin
 * values: compounds become maps, lists become lists, arrays stay arrays.
 */
object Nbt {
    fun read(file: File): Map<String, Any?>? = runCatching {
        DataInputStream(GZIPInputStream(file.inputStream().buffered())).use { input ->
            if (input.readByte().toInt() != 10) return null
            input.readUTF()
            @Suppress("UNCHECKED_CAST")
            payload(input, 10, 0) as Map<String, Any?>
        }
    }.getOrNull()

    private fun payload(i: DataInputStream, type: Int, depth: Int): Any? {
        require(depth < 64) { "nbt too deep" }
        return when (type) {
            1 -> i.readByte()
            2 -> i.readShort()
            3 -> i.readInt()
            4 -> i.readLong()
            5 -> i.readFloat()
            6 -> i.readDouble()
            7 -> ByteArray(i.readInt().also { require(it in 0..(16 shl 20)) }).also(i::readFully)
            8 -> i.readUTF()
            9 -> {
                val of = i.readByte().toInt()
                val n = i.readInt().also { require(it in 0..(1 shl 20)) }
                List(n) { payload(i, of, depth + 1) }
            }
            10 -> {
                val map = LinkedHashMap<String, Any?>()
                while (true) {
                    val t = i.readByte().toInt()
                    if (t == 0) break
                    val name = i.readUTF()
                    map[name] = payload(i, t, depth + 1)
                }
                map
            }
            11 -> IntArray(i.readInt().also { require(it in 0..(4 shl 20)) }) { i.readInt() }
            12 -> LongArray(i.readInt().also { require(it in 0..(2 shl 20)) }) { i.readLong() }
            else -> error("unknown nbt tag $type")
        }
    }
}
