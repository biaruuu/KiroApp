package com.biaruuu.kiro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R

/** The one accent: white for active states and progress, dark ink on top of it. */
/** Primary text and labels: crisp white on black. */
val KiroText = Color(0xFFFFFFFF)
val KiroAccent = KiroText
/** Kiro blue: bright enough to read on pure black, used for the main buttons and the hero progress bar. */
val KiroBlue = Color(0xFF3D8BFF)
val KiroOnAccent = Color.Black
val KiroBackground = Color(0xFF000000)
val KiroSurface = Color(0xFF1C1C1E)
val KiroSurfaceHigh = Color(0xFF2C2C2E)
/** Secondary labels: #EBEBF5 at 60%. */
val KiroOnSurfaceMuted = Color(0x99EBEBF5)
/** Hairlines and card outlines. */
val KiroOutline = Color(0xFF38383A)

private val KiroColors = darkColorScheme(
    primary = KiroAccent,
    onPrimary = KiroOnAccent,
    background = KiroBackground,
    onBackground = KiroText,
    surface = KiroBackground,
    onSurface = KiroText,
    surfaceVariant = KiroSurface,
    onSurfaceVariant = KiroOnSurfaceMuted,
    secondaryContainer = KiroSurfaceHigh,
    onSecondaryContainer = KiroText,
    outline = KiroOutline,
    outlineVariant = KiroOutline,
    error = Color(0xFFFF6B6B),
)

/** One soft radius scale for every card, sheet, dialog and field. */
private val KiroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Inter for everything you read: anime titles, chips, labels and navigation. A variable font, so one file gives every weight. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val AppFont = FontFamily(
    Font(R.font.inter, FontWeight.Light, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(300))),
    Font(R.font.inter, FontWeight.Normal, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(400))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(500))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(600))),
    Font(R.font.inter, FontWeight.Bold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(700))),
    Font(R.font.inter, FontWeight.ExtraBold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(800))),
    Font(R.font.inter, FontWeight.Black, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(900))),
)

/** Poppins for section headers and action buttons (the bundled file is the Medium weight). */
val HeadingFont = FontFamily(
    Font(R.font.poppins_medium, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_medium, FontWeight.SemiBold),
    Font(R.font.poppins_medium, FontWeight.Bold),
)

/** Crunchyroll Atyp: brand face for headings, buttons, card titles and navigation (Home / Browse only). */
val CrBrand = FontFamily(
    Font(R.font.crunchyroll_atyp_regular, FontWeight.Normal),
    Font(R.font.crunchyroll_atyp_regular, FontWeight.Medium),
    Font(R.font.crunchyroll_atyp_bold, FontWeight.SemiBold),
    Font(R.font.crunchyroll_atyp_bold, FontWeight.Bold),
    Font(R.font.crunchyroll_atyp_bold, FontWeight.ExtraBold),
)

/** DM Sans (variable) for body copy, descriptions and meta lines. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val CrBody = FontFamily(
    *listOf(300 to FontWeight.Light, 400 to FontWeight.Normal, 500 to FontWeight.Medium, 600 to FontWeight.SemiBold, 700 to FontWeight.Bold)
        .map { (w, fw) ->
            Font(R.font.dm_sans, fw, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
                androidx.compose.ui.text.font.FontVariation.weight(w), androidx.compose.ui.text.font.FontVariation.Setting("opsz", 14f)))
        }.toTypedArray()
)

/** Body text in DM Sans, headings and buttons in Atyp, inside Home, Browse and the bottom bar. */
@androidx.compose.runtime.Composable
fun CrunchyrollType(content: @androidx.compose.runtime.Composable () -> Unit) {
    val base = MaterialTheme.typography.withFont(CrBody)
    val t = base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = CrBrand),
        displayMedium = base.displayMedium.copy(fontFamily = CrBrand),
        displaySmall = base.displaySmall.copy(fontFamily = CrBrand),
        headlineLarge = base.headlineLarge.copy(fontFamily = CrBrand),
        headlineMedium = base.headlineMedium.copy(fontFamily = CrBrand),
        headlineSmall = base.headlineSmall.copy(fontFamily = CrBrand),
        titleLarge = base.titleLarge.copy(fontFamily = CrBrand),
        titleMedium = base.titleMedium.copy(fontFamily = CrBrand),
        labelLarge = base.labelLarge.copy(fontFamily = CrBrand),
        labelMedium = base.labelMedium.copy(fontFamily = CrBrand),
        labelSmall = base.labelSmall.copy(fontFamily = CrBrand),
    )
    MaterialTheme(colorScheme = MaterialTheme.colorScheme, shapes = MaterialTheme.shapes, typography = t, content = content)
}

private fun Typography.withFont(family: FontFamily): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

/** Calmer type scale: tighter headings, roomier body, small caps-free labels. */
private val KiroTypography = Typography().withFont(AppFont).let { t ->
    t.copy(
        // Poppins on headings and on button labels (labelLarge is what buttons use).
        displayLarge = t.displayLarge.copy(fontFamily = HeadingFont),
        displayMedium = t.displayMedium.copy(fontFamily = HeadingFont),
        displaySmall = t.displaySmall.copy(fontFamily = HeadingFont),
        headlineLarge = t.headlineLarge.copy(fontFamily = HeadingFont),
        headlineMedium = t.headlineMedium.copy(fontFamily = HeadingFont),
        headlineSmall = t.headlineSmall.copy(fontFamily = HeadingFont),
        titleLarge = t.titleLarge.copy(fontFamily = HeadingFont),
        labelLarge = t.labelLarge.copy(fontFamily = HeadingFont),
    ).let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(letterSpacing = (-0.4).sp),
        headlineSmall = t.headlineSmall.copy(letterSpacing = (-0.3).sp),
        titleLarge = t.titleLarge.copy(letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(letterSpacing = 0.sp),
        bodyLarge = t.bodyLarge.copy(lineHeight = 22.sp, letterSpacing = 0.sp),
        bodyMedium = t.bodyMedium.copy(lineHeight = 20.sp, letterSpacing = 0.sp),
        bodySmall = t.bodySmall.copy(lineHeight = 16.sp, letterSpacing = 0.1.sp),
        labelLarge = t.labelLarge.copy(letterSpacing = 0.1.sp),
        labelMedium = t.labelMedium.copy(letterSpacing = 0.2.sp),
        labelSmall = t.labelSmall.copy(letterSpacing = 0.3.sp),
    )
    }
}

@Composable
fun KiroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KiroColors,
        typography = KiroTypography,
        shapes = KiroShapes,
    ) {
        // Makes plain Text() calls (no explicit style) use the app font too.
        ProvideTextStyle(KiroTypography.bodyMedium, content)
    }
}
