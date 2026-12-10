package dev.xcrafttm.hostlet.mcjars

/** Things mcjars.app doesn't say about a software (ported from the Calagopus extension). */
enum class SoftwareTag { Official, Performance, Multithreaded, Configurable, Gameplay, Lightweight, Technical, Slime, Legacy, Modern }

enum class SoftwareRole { Server, Proxy, Limbo }

data class SoftwareInfo(
    val role: SoftwareRole,
    /** Mod loaders whose mods it runs. */
    val mods: List<String>,
    /** Plugin APIs whose plugins it runs. */
    val plugins: List<String>,
    val fork: String?,
    val tags: List<SoftwareTag>,
)

object Software {
    private data class Extra(val fork: String? = null, val tags: List<SoftwareTag> = emptyList())

    private val EXTRA = mapOf(
        "VANILLA" to Extra(tags = listOf(SoftwareTag.Official)),
        "PAPER" to Extra("Spigot", listOf(SoftwareTag.Performance)),
        "FABRIC" to Extra(tags = listOf(SoftwareTag.Lightweight)),
        "NEOFORGE" to Extra("Forge", listOf(SoftwareTag.Modern)),
        "VELOCITY" to Extra(tags = listOf(SoftwareTag.Modern, SoftwareTag.Performance)),
        "PURPUR" to Extra("Paper", listOf(SoftwareTag.Configurable, SoftwareTag.Gameplay)),
        "PUFFERFISH" to Extra("Paper", listOf(SoftwareTag.Performance)),
        "FOLIA" to Extra("Paper", listOf(SoftwareTag.Multithreaded)),
        "SPIGOT" to Extra("CraftBukkit"),
        "WATERFALL" to Extra("BungeeCord"),
        "QUILT" to Extra("Fabric"),
        "VELOCITY_CTD" to Extra("Velocity", listOf(SoftwareTag.Performance)),
        "CANVAS" to Extra("Folia", listOf(SoftwareTag.Multithreaded, SoftwareTag.Performance)),
        "ARCLIGHT" to Extra("Forge", listOf(SoftwareTag.Configurable)),
        "MOHIST" to Extra("Forge"),
        "YOUER" to Extra("NeoForge"),
        "MAGMA" to Extra("NeoForge"),
        "DIVINEMC" to Extra("Purpur", listOf(SoftwareTag.Performance, SoftwareTag.Multithreaded)),
        "LEAF" to Extra("Gale", listOf(SoftwareTag.Performance)),
        "LEAVES" to Extra("Paper", listOf(SoftwareTag.Technical)),
        "ASPAPER" to Extra("Paper", listOf(SoftwareTag.Slime)),
        "LEGACYFABRIC" to Extra("Fabric", listOf(SoftwareTag.Legacy)),
        "LEGACY_FABRIC" to Extra("Fabric", listOf(SoftwareTag.Legacy)),
        "PLUTO" to Extra("Pufferfish", listOf(SoftwareTag.Performance)),
        "LOOHPLIMBO" to Extra(tags = listOf(SoftwareTag.Lightweight)),
        "LOOHP_LIMBO" to Extra(tags = listOf(SoftwareTag.Lightweight)),
        "NANOLIMBO" to Extra(tags = listOf(SoftwareTag.Lightweight)),
    )

    // Sponge is listed as modded, but runs Sponge plugins
    private val LOADERS = setOf("fabric", "forge", "neoforge", "quilt")
    private val NAMES = mapOf(
        "fabric" to "Fabric", "forge" to "Forge", "neoforge" to "NeoForge", "quilt" to "Quilt", "sponge" to "Sponge",
        "paper" to "Paper", "purpur" to "Purpur", "spigot" to "Spigot", "folia" to "Folia",
        "velocity" to "Velocity", "bungeecord" to "BungeeCord",
    )

    fun info(id: String, type: SoftwareType): SoftwareInfo {
        val name = { c: String -> NAMES[c] ?: c }
        val extra = EXTRA[id.uppercase()] ?: Extra()
        val loaders = if ("modded" in type.categories) type.compatibility.filter { it in LOADERS } else emptyList()
        val apis = type.compatibility.filter { it !in LOADERS }
        return SoftwareInfo(
            role = when {
                "proxy" in type.categories -> SoftwareRole.Proxy
                "limbo" in type.categories -> SoftwareRole.Limbo
                else -> SoftwareRole.Server
            },
            mods = loaders.map(name),
            plugins = if ("plugins" in type.categories || ("modded" in type.categories && loaders.isEmpty())) apis.map(name) else emptyList(),
            fork = extra.fork,
            tags = extra.tags,
        )
    }

    /** Whether servers of this software are proxies (stop/flags defaults, no world). */
    fun isProxy(id: String, type: SoftwareType? = null): Boolean =
        type?.let { "proxy" in it.categories } ?: (id.uppercase() in setOf("VELOCITY", "BUNGEECORD", "WATERFALL", "VELOCITY_CTD"))

    /** Whether servers of this software are lightweight limbos (no worlds, no EULA, no plugins). */
    fun isLimbo(id: String, type: SoftwareType? = null): Boolean =
        type?.let { "limbo" in it.categories } ?: (id.uppercase() in setOf("LOOHP_LIMBO", "LOOHPLIMBO", "NANOLIMBO"))
}
