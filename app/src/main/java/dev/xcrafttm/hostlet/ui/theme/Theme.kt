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
fun HostletTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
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
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density * UI_SCALE, density.fontScale),
    ) {
        MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
    }
}

/** Size of everything relative to Material's defaults. */
private const val UI_SCALE = 0.86f
