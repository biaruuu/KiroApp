@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import androidx.media3.ui.CaptionStyleCompat
import java.util.concurrent.ConcurrentHashMap

enum class DialogueMode(val label: String) {
    SMART("Smart"), REGULAR("Regular"), ITALIC("Italic")
}

/**
 * How captions look. Font is a name from [SubtitleOptions.fonts] ;
 * size, background and edge are indexes into the option lists below.
 *
 * The defaults follow Netflix's Timed Text Style Guides and its phone preview: the phone's own font, white,
 * a black drop shadow, sized so 42 characters fit on a line, centred near the bottom, no box.
 */
data class SubtitleStyle(
    val font: String = SubtitleOptions.DEFAULT_FONT,
    val size: Int = 1,
    val background: Int = SubtitleOptions.NO_BOX,
    val edge: Int = SubtitleOptions.SHADOW,
    /** Optional: each new caption line fades in instead of popping on. */
    val fade: Boolean = false,
    /** Index into [SubtitleOptions.outlineColors]: Black or Navy. */
    val outline: Int = 0,
    val strokePercent: Int = 20,
    val bottomPermille: Int = 70,
    val delayMs: Int = 0,
    val dialogue: DialogueMode = DialogueMode.SMART,
)

object SubtitleOptions {
    /** Whatever font the phone itself uses, including one the owner picked where the phone allows it. */
    const val SYSTEM = "System"
    const val TREBUCHET = "Trebuchet MS"
    const val DEFAULT_FONT = SYSTEM

    /** Font name, bundled file (null = not a file) and the weight to use for variable fonts. */
    private data class Face(val asset: String?, val weight: Int)

    private val faces = linkedMapOf(
        SYSTEM to Face(null, 0),
        TREBUCHET to Face("fonts/trebuchet.ttf", 0),
        "Roboto" to Face(null, 0),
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

    // Of the picture height. A 42-character line then takes about 62% of a 16:9 picture.
    const val HEIGHT_FRACTION = 0.055f

    fun opticalScale(font: String): Float = when (font) {
        "Satoshi" -> .97f
        "Roboto" -> 1.01f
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
            "Roboto" ->
                if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 500, false)
                else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> faces[font]?.let { face ->
                try {
                    val builder = Typeface.Builder(context.assets, face.asset!!)
                    if (face.weight > 0) builder.setFontVariationSettings("'wght' ${face.weight}")
                    // Trebuchet stays at its regular weight: the thick outline gives it the reference's body.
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

    /** Captions look the same for everyone: Kiro's own style, Satoshi font. Nothing a viewer picked earlier applies. */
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
