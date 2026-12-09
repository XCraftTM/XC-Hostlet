package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How much storage each server's folder takes. Counting a folder with a big world takes a moment,
 * so the last count is kept (also across app starts) and shown at once; [refresh] counts anew in
 * the background.
 */
@Singleton
class ServerSizes @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("sizes", Context.MODE_PRIVATE)
    private val _bytes = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (k.toLongOrNull() ?: return@mapNotNull null) to ((v as? Long) ?: return@mapNotNull null) }.toMap())
    /** Server id to bytes on the phone. */
    val bytes: StateFlow<Map<Long, Long>> = _bytes
    private val counting = ConcurrentHashMap.newKeySet<Long>()
    private val counted = ConcurrentHashMap<Long, Long>()

    /** Counts the folders of [ids] again; one that was counted less than [maxAgeMs] ago is left alone. */
    fun refresh(ids: Collection<Long>, maxAgeMs: Long = 20_000) {
        val now = System.currentTimeMillis()
        ids.filter { now - (counted[it] ?: 0) >= maxAgeMs && counting.add(it) }.forEach { id ->
            scope.launch(Dispatchers.IO) {
                try {
                    val dir = File(context.filesDir, "servers/$id")
                    val size = if (dir.isDirectory) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
                    counted[id] = System.currentTimeMillis()
                    _bytes.update { it + (id to size) }
                    prefs.edit().putLong(id.toString(), size).apply()
                } finally {
                    counting.remove(id)
                }
            }
        }
    }

    companion object {
        fun format(bytes: Long): String = when {
            bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toFloat())
            bytes >= 1L shl 20 -> "%d MB".format(bytes shr 20)
            else -> "%d KB".format(bytes shr 10)
        }
    }
}
