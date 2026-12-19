package com.leantrack.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/*
 * LeanTrack design tokens: high-contrast motorsport telemetry theme.
 * Built for quick glances on a handlebar mount and for OLED screens.
 * Every color in the app comes from this file. No hex values anywhere else.
 */

object LeanTrackColors {

    /** false = Carbon Black (#0A0C10). true = pure OLED black (#000000). */
    const val USE_PURE_OLED_BLACK = false

    // ---- Palette ----
    val CarbonBlack = Color(0xFF0A0C10)
    val PureBlack = Color(0xFF000000)
    val AsphaltSlate = Color(0xFF1B212A)
    val CrispWhite = Color(0xFFF4F6F9)
    val MutedSteel = Color(0xFF8C96A6)
    val ApexOrangeRed = Color(0xFFFF4F1F)
    val TelemetryCyan = Color(0xFF00D1FF)
    val SignalAmber = Color(0xFFFFB020)

    // ---- Roles (use these in UI code, not the raw palette names) ----
    val ScreenBackground: Color = if (USE_PURE_OLED_BLACK) PureBlack else CarbonBlack
    val SpeedReadout = CrispWhite
    val UnitLabel = MutedSteel
    val GaugeTrack = AsphaltSlate
    val GaugeTicks = CrispWhite
    val LeanReadout = CrispWhite
    val StatLabel = MutedSteel
    val StatValue = CrispWhite
}

/** Lean-angle color thresholds. Tweak the numbers here and everything follows. */
object LeanThresholds {

    /** Absolute lean (degrees) where cyan hands over to amber. Below this stays cyan. */
    const val CAUTION_START_DEG = 30f

    /** Absolute lean (degrees) where amber hands over to orange-red. At or above this is peak. */
    const val PEAK_START_DEG = 45f

    /** How long the color takes to blend when a threshold is crossed. */
    const val COLOR_BLEND_MS = 200
}

/**
 * Instant color for a lean angle. Left or right does not matter, only the size of the lean.
 * Pass the same value you display so the color and the number always agree.
 */
fun leanColorFor(leanDeg: Float): Color {
    val angle = abs(leanDeg)
    return when {
        angle >= LeanThresholds.PEAK_START_DEG -> LeanTrackColors.ApexOrangeRed
        angle >= LeanThresholds.CAUTION_START_DEG -> LeanTrackColors.SignalAmber
        else -> LeanTrackColors.TelemetryCyan
    }
}

/** Same as [leanColorFor] but blends smoothly when a threshold is crossed. */
@Composable
fun animatedLeanColor(leanDeg: Float): State<Color> =
    animateColorAsState(
        targetValue = leanColorFor(leanDeg),
        animationSpec = tween(durationMillis = LeanThresholds.COLOR_BLEND_MS)
    )

object LeanTrackButtons {

    private const val PRESSED_DARKEN = 0.18f
    private const val DISABLED_FILL_ALPHA = 0.30f
    private const val DISABLED_TEXT_ALPHA = 0.45f
    private const val DISABLED_OUTLINE_ALPHA = 0.35f

    /** Primary ("Calibrate"): solid Apex Orange-Red fill, Carbon Black text. */
    @Composable
    fun primary(pressed: Boolean = false): ButtonColors {
        val fill = if (pressed) {
            lerp(LeanTrackColors.ApexOrangeRed, Color.Black, PRESSED_DARKEN)
        } else {
            LeanTrackColors.ApexOrangeRed
        }
        return ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = LeanTrackColors.CarbonBlack,
            disabledContainerColor = LeanTrackColors.ApexOrangeRed.copy(alpha = DISABLED_FILL_ALPHA),
            disabledContentColor = LeanTrackColors.CrispWhite.copy(alpha = DISABLED_TEXT_ALPHA)
        )
    }

    /** Secondary ("Reset max"): transparent fill, Crisp White text. Use with [secondaryBorder]. */
    @Composable
    fun secondary(pressed: Boolean = false): ButtonColors {
        val fill = if (pressed) LeanTrackColors.AsphaltSlate else Color.Transparent
        return ButtonDefaults.outlinedButtonColors(
            containerColor = fill,
            contentColor = LeanTrackColors.CrispWhite,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = LeanTrackColors.MutedSteel.copy(alpha = DISABLED_TEXT_ALPHA)
        )
    }

    /** 1dp Muted Steel outline for the secondary button. */
    fun secondaryBorder(enabled: Boolean = true): BorderStroke {
        val line = if (enabled) {
            LeanTrackColors.MutedSteel
        } else {
            LeanTrackColors.MutedSteel.copy(alpha = DISABLED_OUTLINE_ALPHA)
        }
        return BorderStroke(width = 1.dp, color = line)
    }
}

/** Primary button with the pressed state wired up. Same size and shape as a stock Material button. */
@Composable
fun LeanPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = LeanTrackButtons.primary(pressed),
        interactionSource = source,
        content = content
    )
}

/** Secondary (outlined) button with the pressed state wired up. */
@Composable
fun LeanSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = LeanTrackButtons.secondary(pressed),
        border = LeanTrackButtons.secondaryBorder(enabled),
        interactionSource = source,
        content = content
    )
}

/** Pass to MaterialTheme(colorScheme = LeanTrackColorScheme) so Material defaults match the palette. */
val LeanTrackColorScheme: ColorScheme = darkColorScheme(
    primary = LeanTrackColors.ApexOrangeRed,
    onPrimary = LeanTrackColors.CarbonBlack,
    secondary = LeanTrackColors.TelemetryCyan,
    onSecondary = LeanTrackColors.CarbonBlack,
    tertiary = LeanTrackColors.SignalAmber,
    onTertiary = LeanTrackColors.CarbonBlack,
    background = LeanTrackColors.ScreenBackground,
    onBackground = LeanTrackColors.CrispWhite,
    surface = LeanTrackColors.ScreenBackground,
    onSurface = LeanTrackColors.CrispWhite,
    surfaceVariant = LeanTrackColors.AsphaltSlate,
    onSurfaceVariant = LeanTrackColors.MutedSteel,
    outline = LeanTrackColors.MutedSteel,
    outlineVariant = LeanTrackColors.AsphaltSlate
)
