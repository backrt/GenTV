package com.gentv.core.ops

import com.gentv.core.lists.HomeApp
import com.gentv.core.lists.PackageName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A look for the compatible desktop home screen: its themes/ folders, or the
 * owner's own photo. [config] is the theme's config.json; [wallpapers] is a rotating collection.
 */
class LookFiles(
    val id: String,
    val config: String,
    val wallpaper: ByteArray? = null,
    val wallpapers: List<Pair<String, ByteArray>> = emptyList(),
    val captions: ByteArray? = null,
) {
    init {
        require(NAME.matches(id))
        wallpapers.forEach { require(NAME.matches(it.first)) { "unsupported wallpaper name" } }
    }

    companion object {
        val NAME = Regex("^[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}$")
    }
}

/**
 * Puts a look on the compatible desktop home screen: every file is
 * staged in /data/local/tmp, then written through the launcher's ThemeProvider so the launcher owns
 * it (on Android 14 a file the shell creates in Android/data can't be read by the app), with cp as
 * the fallback for launchers or Android versions without `content write`. The owner's dock is kept.
 * Nothing here changes which apps are on or off, so it isn't logged for Restore; uninstalling the
 * home screen removes its files.
 */
class LauncherLook(private val tv: TvShell, private val clock: () -> Long = System::currentTimeMillis) {
    private val pkg = HomeApp.GENTV.pkg

    /** True when the look is on the TV and Home was restarted with it. */
    suspend fun apply(look: LookFiles): Boolean {
        if (!Parse.lines(tv.run(Commands.makeConfigDir(pkg))).contains("ok")) return false
        val dock = currentDock()
        put("config.json", merged(look.config, dock).toByteArray())
        if (look.wallpaper != null) put("wallpaper.jpg", look.wallpaper) else tv.run(Commands.lookDelete(pkg, "wallpaper.jpg"))
        tv.run(Commands.lookClearWallpapers(pkg))
        for ((name, bytes) in look.wallpapers) put("wallpapers/$name", bytes)
        if (look.captions != null) put("wallpapers/captions.txt", look.captions) else tv.run(Commands.lookDelete(pkg, "wallpapers/captions.txt"))
        tv.run(Commands.lookDelete(pkg, "wallpaper.mp4"))
        put("theme_revision", clock().toString().toByteArray())
        return Parse.lines(tv.run(Commands.restartLook(pkg))).contains("restarted")
    }

    /** Streams an MP4 from the phone without buffering it in RAM, then opens it on Home. */
    suspend fun applyVideo(size: Long, open: () -> java.io.InputStream): Boolean {
        require(size in 12L..MAX_VIDEO_BYTES) { "Video must be an MP4 no larger than 100 MB" }
        open().use { source ->
            val header = ByteArray(12)
            var count = 0
            while (count < header.size) {
                val n = source.read(header, count, header.size - count)
                if (n <= 0) break
                count += n
            }
            require(count == header.size && String(header, 4, 4, Charsets.US_ASCII) == "ftyp") {
                "Video is not an MP4"
            }
        }
        if (!Parse.lines(tv.run(Commands.makeConfigDir(pkg))).contains("ok")) return false
        val dock = currentDock()
        val stage = Commands.lookStage("wallpaper.mp4")
        try {
            var sent = 0L
            open().use { tv.pushStream(it, size, stage) { count -> sent = count } }
            require(sent == size) { "Video changed while it was being sent" }
            if (!Parse.lines(tv.run(Commands.lookPut(pkg, "wallpaper.mp4"))).contains("put")) return false
        } finally {
            tv.run(Commands.lookRemoveStage("wallpaper.mp4"))
        }
        put("config.json", merged("{\"wallpaper\":true,\"background_color\":\"#000000\",\"dock_glass\":true}", dock).toByteArray())
        tv.run(Commands.lookDelete(pkg, "wallpaper.jpg"))
        tv.run(Commands.lookClearWallpapers(pkg))
        put("theme_revision", clock().toString().toByteArray())
        return Parse.lines(tv.run(Commands.restartLook(pkg))).contains("restarted")
    }

    /** Writes the dock alone, as the handover does after installing the home screen. */
    suspend fun writeDock(dockApps: List<String>) {
        if (!Parse.lines(tv.run(Commands.makeConfigDir(pkg))).contains("ok")) return
        put("config.json", Commands.dockConfig(dockApps).toByteArray())
        put("theme_revision", clock().toString().toByteArray())
    }

    private suspend fun put(name: String, bytes: ByteArray) {
        tv.push(bytes, Commands.lookStage(name))
        tv.run(Commands.lookPut(pkg, name))
    }

    /** The dock apps in the config.json on the TV now, so a new look keeps the owner's choice. */
    private suspend fun currentDock(): List<String> = runCatching {
        val text = tv.run(Commands.lookReadConfig(pkg))
        Json.parseToJsonElement(text.substring(text.indexOf('{'))).jsonObject["dock_apps"]!!.jsonArray
            .map { it.jsonPrimitive.content }.filter(PackageName::isValid)
    }.getOrDefault(emptyList())

    companion object {
        const val MAX_VIDEO_BYTES = 100L * 1024 * 1024
        /** The theme's settings with the owner's dock in place of the theme's sample dock. */
        fun merged(config: String, dock: List<String>): String {
            val theme = runCatching { Json.parseToJsonElement(config).jsonObject }.getOrDefault(JsonObject(emptyMap()))
            val out = theme.toMutableMap()
            if (dock.isNotEmpty()) out["dock_apps"] = JsonArray(dock.map { JsonPrimitive(it) })
            else out.remove("dock_apps")
            // Editing stays on unless the theme itself says otherwise.
            for (k in Commands.EDITABLE_HOME) out.putIfAbsent(k, JsonPrimitive(true))
            return JsonObject(out).toString() + "\n"
        }
    }
}
