package dev.xcrafttm.hostlet.servers

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.di.AppScope
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What kinds of server software exist (names, colors, icons), by category. The list comes from
 * mcjars.app; a copy is kept on the phone so names and icons are there at once on every start
 * and without a connection. The icons themselves are fetched once and kept by the image loader.
 */
@Singleton
class SoftwareCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mcJars: McJarsClient,
    @AppScope private val scope: CoroutineScope,
) {
    private val file = File(context.filesDir, "catalog/software.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), SoftwareType.serializer()))

    private val _types = MutableStateFlow(runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyMap()))
    /** Category to software id to its description; empty until known. */
    val types: StateFlow<Map<String, Map<String, SoftwareType>>> = _types

    fun type(software: String): SoftwareType? = _types.value.values.firstNotNullOfOrNull { it[software] }

    init { scope.launch { runCatching { refresh() } } }

    /** The list, from the phone when it is there; else it is fetched (and that may fail). */
    suspend fun load(): Map<String, Map<String, SoftwareType>> = _types.value.ifEmpty { refresh() }

    /** Fetches the list anew and makes sure every icon is on the phone. */
    suspend fun refresh(): Map<String, Map<String, SoftwareType>> {
        val fresh = mcJars.types()
        if (fresh.isNotEmpty()) {
            _types.value = fresh
            withContext(Dispatchers.IO) { file.parentFile?.mkdirs(); file.writeText(json.encodeToString(serializer, fresh)) }
            val loader = SingletonImageLoader.get(context)
            (fresh.values.flatMap { it.values }.mapNotNull { it.icon } + OWN_ICONS.values).distinct().forEach { url ->
                loader.enqueue(ImageRequest.Builder(context).data(url).build())
            }
        }
        return fresh
    }

    companion object {
        /** Software mcjars does not know: the pictures of their projects. */
        val OWN_ICONS = mapOf(
            Pumpkin.SOFTWARE to "https://github.com/Pumpkin-MC.png?size=128",
            Apps.NODE to "https://github.com/nodejs.png?size=128",
            Apps.PYTHON to "https://github.com/python.png?size=128",
        )
        private val OWN_COLORS = mapOf(Pumpkin.SOFTWARE to 0xFFE8792B, Apps.NODE to 0xFF5FA04E, Apps.PYTHON to 0xFF3776AB)

        fun ownIcon(software: String): String? = OWN_ICONS[software.uppercase()]
        fun ownColor(software: String): Long? = OWN_COLORS[software.uppercase()]

        /** What the software is called: mcjars' name, or the app's own for what mcjars does not list. */
        fun name(software: String, type: SoftwareType?): String = type?.name ?: when (software.uppercase()) {
            Pumpkin.SOFTWARE -> "Pumpkin"
            Apps.NODE, Apps.PYTHON -> Apps.name(software)
            else -> software
        }
    }
}
