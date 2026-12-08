package dev.xcrafttm.hostlet.servers

import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream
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

    /**
     * Writes [root] back as a gzip NBT file. Tag types follow the Kotlin types [read] produced, so
     * a value that is changed must keep its type (a `Float` stays a `Float`). The file is replaced
     * in one step; the previous one is kept next to it as `.bak`.
     */
    fun write(file: File, root: Map<String, Any?>) {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(GZIPOutputStream(tmp.outputStream().buffered())).use { out ->
            out.writeByte(10)
            out.writeUTF("")
            payload(out, root)
        }
        if (file.isFile) file.copyTo(File(file.path + ".bak"), overwrite = true)
        if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) { "cannot write ${file.name}" } }
    }

    private fun tag(v: Any?): Int = when (v) {
        is Byte -> 1; is Short -> 2; is Int -> 3; is Long -> 4; is Float -> 5; is Double -> 6
        is ByteArray -> 7; is String -> 8; is List<*> -> 9; is Map<*, *> -> 10; is IntArray -> 11; is LongArray -> 12
        else -> error("cannot store ${v?.javaClass} as nbt")
    }

    private fun payload(o: DataOutputStream, v: Any?) {
        when (v) {
            is Byte -> o.writeByte(v.toInt())
            is Short -> o.writeShort(v.toInt())
            is Int -> o.writeInt(v)
            is Long -> o.writeLong(v)
            is Float -> o.writeFloat(v)
            is Double -> o.writeDouble(v)
            is ByteArray -> { o.writeInt(v.size); o.write(v) }
            is String -> o.writeUTF(v)
            is List<*> -> {
                o.writeByte(if (v.isEmpty()) 0 else tag(v[0]))
                o.writeInt(v.size)
                v.forEach { payload(o, it) }
            }
            is Map<*, *> -> {
                for ((k, value) in v) { o.writeByte(tag(value)); o.writeUTF(k as String); payload(o, value) }
                o.writeByte(0)
            }
            is IntArray -> { o.writeInt(v.size); v.forEach(o::writeInt) }
            is LongArray -> { o.writeInt(v.size); v.forEach(o::writeLong) }
            else -> error("cannot store ${v?.javaClass} as nbt")
        }
    }
}
