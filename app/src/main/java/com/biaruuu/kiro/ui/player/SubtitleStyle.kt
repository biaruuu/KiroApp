@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import java.util.concurrent.ConcurrentHashMap

/**
 * How captions look. Font is a name from [SubtitleOptions.fonts] ;
 * size, background and edge are indexes into the option lists below.
 *
 * The defaults reproduce the anime-streaming look from the reference screenshots:
 * Trebuchet MS, white text, thick black outline, no box, centered near the bottom,
 * with italics kept for inner-thought lines.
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

    /** Captions are drawn at 1.1x the chosen size, in dp. Medium = ~5.5% of the video height. */
    const val TEXT_SCALE = 1.1f

    /**
     * Medium captions are this share of the video height: Trebuchet at 41 px on a 720 px high picture,
     * measured from the reference screenshots.
     */
    const val HEIGHT_FRACTION = 0.0572f

    /** Gap under the captions, as a fraction of the video height (the reference sits ~5.5% up). */
    const val BOTTOM_FRACTION = 0.055f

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
                if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.SANS_SERIF, 500, false) else Typeface.SANS_SERIF
            else -> faces[font]?.let { face ->
                try {
                    val builder = Typeface.Builder(context.assets, face.asset!!)
                    if (face.weight > 0) builder.setFontVariationSettings("'wght' ${face.weight}")
                    // Trebuchet stays at its regular weight: the thick outline gives it the reference's body.
                    // Italic lines ( <i> in the subtitle file ) are slanted by Android on top of this face.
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

    /** Bumped when the default look changes; older saved looks are reset once to the new one. */
    private const val STYLE_VERSION = 2

    fun load(context: Context): SubtitleStyle {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val size = p.getInt("sub_size_idx", 1).coerceIn(0, SubtitleOptions.sizes.lastIndex)
        val fade = p.getBoolean("sub_fade", false)

        if (p.getInt("sub_style_ver", 1) < STYLE_VERSION) {
            // One-time move to the anime look (Trebuchet, outline, no box). Size and fade are kept.
            val migrated = SubtitleStyle(size = size, fade = fade)
            save(context, migrated)
            return migrated
        }

        val font = p.getString("sub_font_name", SubtitleOptions.DEFAULT_FONT)
            ?.takeIf { it in SubtitleOptions.fonts } ?: SubtitleOptions.DEFAULT_FONT
        return SubtitleStyle(
            font = font,
            size = size,
            background = p.getInt("sub_bg_idx", SubtitleOptions.NO_BOX).coerceIn(0, SubtitleOptions.backgrounds.lastIndex),
            edge = p.getInt("sub_edge_idx", SubtitleOptions.OUTLINE).coerceIn(0, SubtitleOptions.edges.lastIndex),
            fade = fade,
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
            .putInt("sub_style_ver", STYLE_VERSION)
            .apply()
    }
}

/**
 * Applies the style to the player's caption view.
 * Our font, size, colour and edge win; the file's own <i> italics (inner thoughts) are kept.
 */
fun SubtitleView.applyKiroStyle(context: Context, style: SubtitleStyle, scale: Float = 1f) {
    // Keep italics/colour spans from the subtitle file, but never let it change the size.
    setApplyEmbeddedStyles(true)
    setApplyEmbeddedFontSizes(false)
    val edgeType = SubtitleOptions.edges[style.edge].second
    setStyle(
        CaptionStyleCompat(
            Color.WHITE,
            SubtitleOptions.backgrounds[style.background].second,
            Color.TRANSPARENT,
            edgeType,
            // Solid black outline like the reference; the subtle shadow is black at 85%.
            if (edgeType == CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW) Color.argb(0xD9, 0, 0, 0) else Color.BLACK,
            SubtitleOptions.typeface(context, style.font),
        ),
    )
    setFixedTextSize(
        android.util.TypedValue.COMPLEX_UNIT_DIP,
        SubtitleOptions.sizes[style.size].second * SubtitleOptions.TEXT_SCALE * scale,
    )
    // Centered, 32dp from the sides, and a bottom gap that scales with the video (~5.5% up).
    val d = context.resources.displayMetrics.density
    setBottomPaddingFraction(SubtitleOptions.BOTTOM_FRACTION)
    setPadding((32 * d * scale).toInt(), 0, (32 * d * scale).toInt(), 0)
}
