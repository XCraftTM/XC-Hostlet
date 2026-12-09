package dev.xcrafttm.hostlet.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Fallback palette for devices without dynamic color: a grassy green.
private val Light = lightColorScheme(primary = Color(0xFF3B6939), secondary = Color(0xFF54634D), tertiary = Color(0xFF386568))
private val Dark = darkColorScheme(primary = Color(0xFFA1D39A), secondary = Color(0xFFBBCBB2), tertiary = Color(0xFFA0CFD2))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HostletTheme(scale: Float = 0.9f, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    // The whole interface a notch smaller than Material's defaults: more fits on a phone screen,
    // which matters for an app with this much to show. Text still follows the system font size.
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density * scale, density.fontScale),
    ) {
        MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), typography = HostletType, content = content)
    }
}


/**
 * The app's text sizes. Material offers fifteen styles; used freely they make a screen jump
 * between sizes that differ by a point or two. Here they fall onto five steps, so the same kind
 * of text has the same size on every screen:
 *
 *  - 22 sp, heavy: the name of the thing a card or page is about (titleLarge, headlineSmall)
 *  - 17 sp, semi-bold: a heading inside a card, the title of a row (titleMedium, titleSmall)
 *  - 15 sp: what is read (bodyLarge, bodyMedium)
 *  - 13 sp: what explains or adds to it (bodySmall, labelMedium, labelSmall)
 *  - 14 sp, semi-bold: what is tapped (labelLarge: buttons, chips, tabs)
 *
 * Page titles in app bars and the first-start pages keep Material's larger headline sizes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val HostletType = androidx.compose.material3.Typography().let { m ->
    fun androidx.compose.ui.text.TextStyle.at(size: Int, line: Int, weight: Int) = copy(
        fontSize = androidx.compose.ui.unit.TextUnit(size.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp),
        lineHeight = androidx.compose.ui.unit.TextUnit(line.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp),
        fontWeight = androidx.compose.ui.text.font.FontWeight(weight), letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp),
    )
    m.copy(
        headlineSmall = m.headlineSmall.at(22, 28, 600), headlineSmallEmphasized = m.headlineSmallEmphasized.at(22, 28, 700),
        titleLarge = m.titleLarge.at(22, 28, 600), titleLargeEmphasized = m.titleLargeEmphasized.at(22, 28, 700),
        titleMedium = m.titleMedium.at(17, 24, 600), titleMediumEmphasized = m.titleMediumEmphasized.at(17, 24, 700),
        titleSmall = m.titleSmall.at(17, 24, 600), titleSmallEmphasized = m.titleSmallEmphasized.at(17, 24, 700),
        bodyLarge = m.bodyLarge.at(15, 22, 400), bodyLargeEmphasized = m.bodyLargeEmphasized.at(15, 22, 600),
        bodyMedium = m.bodyMedium.at(15, 22, 400), bodyMediumEmphasized = m.bodyMediumEmphasized.at(15, 22, 600),
        bodySmall = m.bodySmall.at(13, 18, 400), bodySmallEmphasized = m.bodySmallEmphasized.at(13, 18, 600),
        labelLarge = m.labelLarge.at(14, 20, 600), labelLargeEmphasized = m.labelLargeEmphasized.at(14, 20, 700),
        labelMedium = m.labelMedium.at(13, 18, 500), labelMediumEmphasized = m.labelMediumEmphasized.at(13, 18, 700),
        labelSmall = m.labelSmall.at(13, 18, 500), labelSmallEmphasized = m.labelSmallEmphasized.at(13, 18, 700),
    )
}
