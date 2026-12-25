package com.lechixy.lyri.data.effects

import android.content.Context
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.screens.nowplaying.motion.LetterFlight
import com.lechixy.lyri.screens.nowplaying.motion.LetterMotion
import com.lechixy.lyri.screens.nowplaying.motion.LetterPose
import com.lechixy.lyri.screens.nowplaying.motion.MotionSheet
import com.lechixy.lyri.screens.nowplaying.motion.SymbolAnimation
import com.lechixy.lyri.screens.nowplaying.motion.SymbolMotion
import com.lechixy.lyri.screens.nowplaying.motion.scatter
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The lyric themes with their motions. The site publishes them as one file (lechixynext `public/lyrics/effects.json`);
 * the app carries a copy in its assets and downloads the site's newer one (see [EffectsUpdater]). [updated] is the time
 * the site last changed them, as ISO text, so that later text is newer.
 */
class LyricEffects(val updated: String, val catalog: ThemeCatalog, val sheet: MotionSheet) {
    companion object {
        /** The only layout of the site's file this app can read. */
        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }
        @Volatile private var loaded: LyricEffects? = null

        /** The newer of the app's own effects and the downloaded ones. Read once, so a download shows from the next start. */
        fun load(context: Context): LyricEffects = loaded ?: synchronized(this) {
            loaded ?: load(downloaded(context)) { name -> context.assets.open(name).bufferedReader().use { it.readText() } }.also { loaded = it }
        }

        internal fun load(download: File, asset: (String) -> String): LyricEffects {
            val own = json.parseToJsonElement(asset("lyric-motions.json")).jsonObject
            val ownDate = own.getValue("updated").jsonPrimitive.content
            // A file that cannot be read any more leaves the app with its own copy.
            val newer = runCatching { download.takeIf { it.exists() }?.readText()?.let(::parse) }.getOrNull()?.takeIf { it.updated > ownDate }
            return newer ?: LyricEffects(ownDate, ThemeCatalog.parseOrNull(asset("lyric-themes.json")) ?: ThemeCatalog.EMPTY, sheet(own))
        }

        fun downloaded(context: Context) = File(context.filesDir, "lyric-effects.json")

        /** Reads the site's file; throws when it is broken or made for a newer app. */
        internal fun parse(text: String): LyricEffects {
            val file = json.parseToJsonElement(text).jsonObject
            require(file.getValue("version").jsonPrimitive.int == VERSION) { "Unknown version" }
            val catalog = json.decodeFromJsonElement<ThemeCatalog>(file.getValue("themes"))
            require(catalog.themes.isNotEmpty()) { "No themes" }
            return LyricEffects(file.getValue("updated").jsonPrimitive.content, catalog, sheet(file))
        }

        /** Like [parse], and also puts everything in it to work once, so nothing downloaded can fail while a song plays. */
        internal fun check(text: String): LyricEffects = parse(text).also { effects ->
            require(effects.sheet.has(null)) { "No default motion" }
            LyricEmphasis(effects.catalog).plain("love, aşk")
        }

        /**
         * The motions in [file]. One this version cannot play (say, a new kind of drawing) is left out: its themes then
         * show the default burst, or letters that stay in place, instead of holding back every other change.
         */
        internal fun sheet(file: JsonObject): MotionSheet {
            fun <T : Any> read(part: String, decode: (kotlinx.serialization.json.JsonElement) -> T, play: (T) -> Unit) =
                file.getValue(part).jsonObject.mapNotNull { (name, value) ->
                    runCatching { decode(value).also(play) }.getOrNull()?.let { name to it }
                }.toMap()
            return MotionSheet(
                read("motions", { json.decodeFromJsonElement<SymbolMotion>(it) }, ::play),
                read("letters", { json.decodeFromJsonElement<LetterMotion>(it) }, ::play),
            )
        }

        private fun play(motion: SymbolMotion) {
            for (animation: SymbolAnimation in listOfNotNull(motion.box.animation, motion.before?.animation, motion.after?.animation)) {
                // Every keyframe is reached once: each may name a transform of its own.
                for (at in animation.transform.map { it.at }.plus(0f)) require(animation.matrixAt(at, 9f, 9f, 9f, 1).values.all { it.isFinite() })
            }
        }

        private fun play(motion: LetterMotion) {
            LetterFlight(motion, scatter(1, 0, 3)).pose(370f, 740f, motion.extra, LetterPose())
        }
    }
}
