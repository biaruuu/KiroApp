@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import androidx.media3.ui.CaptionStyleCompat
import java.util.concurrent.ConcurrentHashMap

enum class DialogueMode(val label: String) {
    SMART("Smart"), REGULAR("Regular"), ITALIC("Italic")
}

/**
 * How captions look. Font is a name from [SubtitleOptions.fonts] ;
 * size, background and edge are indexes into the option lists below.
 *
 * The defaults copy Re:Anime X, which plays captions with mpv's standard style: Roboto, white with a thin
 * black outline, no shadow and no box, centred near the bottom.
 */
data class SubtitleStyle(
    val font: String = SubtitleOptions.DEFAULT_FONT,
    val size: Int = 1,
    val background: Int = SubtitleOptions.NO_BOX,
    val edge: Int = SubtitleOptions.OUTLINE,
    /** Optional: each new caption line fades in instead of popping on. */
    val fade: Boolean = false,
    /** Index into [SubtitleOptions.outlineColors]: Black or Navy. */
    val outline: Int = 0,
    /** mpv's 1.65 outline on each side of 38-unit text, as a share of the text size. */
    val strokePercent: Int = 11,
    /** mpv's 22-of-720 bottom margin; portrait uses [SubtitleOptions.PORTRAIT_BOTTOM]. */
    val bottomPermille: Int = 31,
    val delayMs: Int = 0,
    val dialogue: DialogueMode = DialogueMode.SMART,
)

object SubtitleOptions {
    /** Whatever font the phone itself uses, including one the owner picked where the phone allows it. */
    const val SYSTEM = "System"
    const val TREBUCHET = "Trebuchet MS"
    const val DEFAULT_FONT = "Roboto"

    /** Font name, bundled file (null = not a file) and the weight to use for variable fonts. */
    private data class Face(val asset: String?, val weight: Int)

    private val faces = linkedMapOf(
        SYSTEM to Face(null, 0),
        TREBUCHET to Face("fonts/trebuchet.ttf", 0),
        "Roboto" to Face("fonts/roboto_regular.ttf", 0),
        "Satoshi" to Face("fonts/satoshi_bold.otf", 0),
        "Inter" to Face("fonts/inter.ttf", 500),
        "Open Sans" to Face("fonts/opensans.ttf", 500),
        "Poppins" to Face("fonts/poppins_medium.ttf", 0),
        "Montserrat" to Face("fonts/montserrat.ttf", 500),
        "Cinzel" to Face("fonts/cinzel.ttf", 500),
        "Roboto Mono" to Face("fonts/robotomono.ttf", 500),
        "Comic Neue" to Face("fonts/comicneue_bold.ttf", 0),
    )

    val fonts: List<String> = faces.keys.toList()

    /** Same four sizes as before: Small, Medium, Large, Extra Large. */
    val sizes = listOf("Small" to 14f, "Medium" to 18f, "Large" to 24f, "Extra Large" to 30f)

    // mpv's size 38 is a line height on a 720-high screen; Roboto's line is 1.3188 times its text size.
    const val HEIGHT_FRACTION = 38f / 720f / 1.3188f
    /** mpv's side margin and the app's portrait bottom margin, both out of 720 of the picture height. */
    const val SIDE_MARGIN = 19f / 720f
    const val PORTRAIT_BOTTOM = 28f / 720f

    fun opticalScale(font: String): Float = when (font) {
        "Satoshi" -> .97f
        "Inter", "Open Sans", "Roboto Mono" -> .97f
        "Montserrat", "Poppins" -> .96f
        else -> 1f
    }

    val backgrounds = listOf(
        "Transparent" to Color.TRANSPARENT,
        "Semi-Transparent" to Color.argb(0x73, 0, 0, 0),
        "Solid" to Color.BLACK,
        "Dark Box" to Color.argb(0x5E, 0, 0, 0),
    )
    const val NO_BOX = 0
    const val DARK_BOX = 3
    val edges = listOf(
        "None" to CaptionStyleCompat.EDGE_TYPE_NONE,
        "Subtle Shadow" to CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
        "Outline" to CaptionStyleCompat.EDGE_TYPE_OUTLINE,
    )
    const val SHADOW = 1
    const val OUTLINE = 2

    /** Outline colours: black, or the deep navy some anime releases use. */
    val outlineColors = listOf("Black" to Color.BLACK, "Navy" to Color.rgb(0x0B, 0x0B, 0x5E))

    private val cache = ConcurrentHashMap<String, Typeface>()
    private val italicCache = HashMap<String, Typeface?>()

    /** A true italic of the phone's font, or one the app ships; null otherwise, and Android then slants the regular face. */
    fun italicTypeface(context: Context, font: String): Typeface? {
        if (font == SYSTEM) return Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        val asset = when (font) {
            TREBUCHET -> "fonts/trebuchet_italic.ttf"
            else -> return null
        }
        return italicCache.getOrPut(font) {
            try { Typeface.createFromAsset(context.assets, asset) } catch (_: Exception) { null }
        }
    }

    fun typeface(context: Context, font: String): Typeface = cache.getOrPut(font) {
        when (font) {
            SYSTEM -> Typeface.DEFAULT
            else -> faces[font]?.let { face ->
                try {
                    val builder = Typeface.Builder(context.assets, face.asset!!)
                    if (face.weight > 0) builder.setFontVariationSettings("'wght' ${face.weight}")
                    builder.build()
                } catch (_: Exception) {
                    null
                }
            }
        } ?: Typeface.SANS_SERIF
    }
}

object SubtitleStyleStore {
    private const val PREFS = "kiro_user_data"

    /** Captions look the same for everyone: Kiro's own style. Nothing a viewer picked earlier applies. */
    @Suppress("UNUSED_PARAMETER")
    fun load(context: Context): SubtitleStyle = SubtitleStyle()

    fun save(context: Context, style: SubtitleStyle) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("sub_font_name", style.font)
            .putInt("sub_size_idx", style.size)
            .putInt("sub_bg_idx", style.background)
            .putInt("sub_edge_idx", style.edge)
            .putBoolean("sub_fade", style.fade)
            .putInt("sub_outline_idx", style.outline)
            .putInt("sub_style_ver", 4)
            .putString("sub_dialogue_mode", style.dialogue.name)
            .remove("sub_italic")
            .putInt("sub_stroke_percent", style.strokePercent)
            .putInt("sub_bottom_permille", style.bottomPermille)
            .putInt("sub_delay_ms", style.delayMs)
            .apply()
    }
}
