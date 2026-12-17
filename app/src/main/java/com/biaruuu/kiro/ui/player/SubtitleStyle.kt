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
 * The defaults reproduce the anime-streaming look from the reference screenshots:
 * Trebuchet MS, white text, thick black outline, no box, centered near the bottom,
 * with italics only where the source requests them.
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
    val strokePercent: Int = 20,
    val bottomPermille: Int = 45,
    val delayMs: Int = 0,
    val dialogue: DialogueMode = DialogueMode.SMART,
)

object SubtitleOptions {
    /** Captions default to Trebuchet MS, like the reference. */
    const val TREBUCHET = "Trebuchet MS"
    const val DEFAULT_FONT = TREBUCHET

    /** Font name, bundled file (null = not a file) and the weight to use for variable fonts. */
    private data class Face(val asset: String?, val weight: Int)

    private val faces = linkedMapOf(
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

    // At 415px picture height the 15.63em reference line occupies about 370px.
    const val HEIGHT_FRACTION = 0.057f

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
    const val OUTLINE = 2

    /** Outline colours: black, or the deep navy some anime releases use. */
    val outlineColors = listOf("Black" to Color.BLACK, "Navy" to Color.rgb(0x0B, 0x0B, 0x5E))

    private val cache = ConcurrentHashMap<String, Typeface>()
    private var italicLoaded = false
    private var italicFace: Typeface? = null

    /**
     * A true italic for Trebuchet when the app ships one (assets/fonts/trebuchet_italic.ttf); null otherwise,
     * and Android then slants the regular face. Other fonts always use the slanted fallback.
     */
    fun italicTypeface(context: Context, font: String): Typeface? {
        if (font != TREBUCHET) return null
        if (!italicLoaded) {
            italicFace = try { Typeface.createFromAsset(context.assets, "fonts/trebuchet_italic.ttf") } catch (_: Exception) { null }
            italicLoaded = true
        }
        return italicFace
    }

    fun typeface(context: Context, font: String): Typeface = cache.getOrPut(font) {
        when (font) {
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

    fun load(context: Context): SubtitleStyle {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val size = p.getInt("sub_size_idx", 1).coerceIn(0, SubtitleOptions.sizes.lastIndex)
        val fade = p.getBoolean("sub_fade", false)
        val legacy = p.getInt("sub_style_ver", 0) < 3
        val stroke = p.getInt("sub_stroke_percent", 20).coerceIn(8, 32)
        val bottom = p.getInt("sub_bottom_permille", 45).coerceIn(20, 400)

        val font = p.getString("sub_font_name", SubtitleOptions.DEFAULT_FONT)
            ?.takeIf { it in SubtitleOptions.fonts } ?: SubtitleOptions.DEFAULT_FONT
        return SubtitleStyle(
            font = font,
            size = size,
            background = p.getInt("sub_bg_idx", SubtitleOptions.NO_BOX).coerceIn(0, SubtitleOptions.backgrounds.lastIndex),
            edge = p.getInt("sub_edge_idx", SubtitleOptions.OUTLINE).coerceIn(0, SubtitleOptions.edges.lastIndex),
            fade = fade,
            strokePercent = if (legacy && stroke == 18) 20 else stroke,
            bottomPermille = if (legacy && bottom == 55) 45 else bottom,
            // 1.0.78 saved true even if only the size changed. Both old states
            // migrate to Smart unless a new, unambiguous mode has been saved.
            dialogue = DialogueMode.entries.firstOrNull { it.name == p.getString("sub_dialogue_mode", null) }
                ?: DialogueMode.SMART,
            delayMs = p.getInt("sub_delay_ms", 0).coerceIn(-5000, 5000),
            outline = p.getInt("sub_outline_idx", 0).coerceIn(0, SubtitleOptions.outlineColors.lastIndex),
        )
    }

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
