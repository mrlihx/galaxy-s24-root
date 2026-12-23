package com.roottimer.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * Monochrome light/dark palettes selected from the system uiMode in
 * MainActivity.onCreate via applyRootTheme(isNight). The Activity is
 * recreated when the system dark-mode setting changes, so these top-level
 * values always match the current system theme.
 *
 * Dark: near-black canvas, layered graphite surfaces, periwinkle accent.
 * Light: soft white/gray canvas, white cards with hairline borders, deep
 *        indigo accent and darker text/danger/warn for contrast.
 */
var Accent = Color(0xFF9AA8FF)
    private set
var Accent2 = Color(0xFFC3B2FF)
    private set
var AccentSoft = Color(0xFF171A2B)
    private set
var TextPrimary = Color(0xFFF2F3F5)
    private set
var TextSecondary = Color(0xFF8C929D)
    private set
var TextTertiary = Color(0xFF5E6470)
    private set
var Danger = Color(0xFFFF6B6B)
    private set
var Warn = Color(0xFFF0B45A)
    private set
var CardBg = Color(0xFF111317)
    private set
var CardBgElevated = Color(0xFF171A1F)
    private set
var BgTop = Color(0xFF090A0C)
    private set
var BgBottom = Color(0xFF040405)
    private set
var DividerColor = Color(0xFF22252C)
    private set
var BorderColor = Color(0xFF242830)
    private set
var InsetBg = Color(0xFF0C0D10)
    private set
var NavBg = Color(0xFF090A0C)
    private set
var LogText = Color(0xFF9AA0AC)
    private set
var PrimaryBtnBg = Color(0xFFF2F3F5)
    private set
var PrimaryBtnFg = Color(0xFF08090B)
    private set
var PrimaryBtnRunningBg = Color(0xFF151820)
    private set
var PrimaryBtnDisabledBg = Color(0xFF16181C)
    private set
var PrimaryBtnDisabledFg = Color(0xFF5E6470)
    private set
var SwitchCheckedThumb = Color(0xFF0A0B0E)
    private set
var SwitchUncheckedThumb = Color(0xFF8C929D)
    private set
var SwitchUncheckedTrack = Color(0xFF23262D)
    private set
var SwitchUncheckedBorder = Color(0xFF2D313A)
    private set

var RootTimerColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF0A0B0E),
    primaryContainer = AccentSoft,
    onPrimaryContainer = TextPrimary,
    secondary = Accent2,
    onSecondary = Color(0xFF0A0B0E),
    background = BgTop,
    onBackground = TextPrimary,
    surface = CardBg,
    onSurface = TextPrimary,
    surfaceVariant = CardBgElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderColor,
    error = Danger,
    onError = Color(0xFF0A0B0E),
)
    private set

fun applyRootTheme(isDark: Boolean) {
    if (isDark) {
        Accent = Color(0xFF9AA8FF)
        Accent2 = Color(0xFFC3B2FF)
        AccentSoft = Color(0xFF171A2B)
        TextPrimary = Color(0xFFF2F3F5)
        TextSecondary = Color(0xFF8C929D)
        TextTertiary = Color(0xFF5E6470)
        Danger = Color(0xFFFF6B6B)
        Warn = Color(0xFFF0B45A)
        CardBg = Color(0xFF111317)
        CardBgElevated = Color(0xFF171A1F)
        BgTop = Color(0xFF090A0C)
        BgBottom = Color(0xFF040405)
        DividerColor = Color(0xFF22252C)
        BorderColor = Color(0xFF242830)
        InsetBg = Color(0xFF0C0D10)
        NavBg = Color(0xFF090A0C)
        LogText = Color(0xFF9AA0AC)
        PrimaryBtnBg = Color(0xFFF2F3F5)
        PrimaryBtnFg = Color(0xFF08090B)
        PrimaryBtnRunningBg = Color(0xFF151820)
        PrimaryBtnDisabledBg = Color(0xFF16181C)
        PrimaryBtnDisabledFg = Color(0xFF5E6470)
        SwitchCheckedThumb = Color(0xFF0A0B0E)
        SwitchUncheckedThumb = Color(0xFF8C929D)
        SwitchUncheckedTrack = Color(0xFF23262D)
        SwitchUncheckedBorder = Color(0xFF2D313A)
        RootTimerColors = darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF0A0B0E),
            primaryContainer = AccentSoft,
            onPrimaryContainer = TextPrimary,
            secondary = Accent2,
            onSecondary = Color(0xFF0A0B0E),
            background = BgTop,
            onBackground = TextPrimary,
            surface = CardBg,
            onSurface = TextPrimary,
            surfaceVariant = CardBgElevated,
            onSurfaceVariant = TextSecondary,
            outline = BorderColor,
            error = Danger,
            onError = Color(0xFF0A0B0E),
        )
    } else {
        Accent = Color(0xFF4D5FE6)
        Accent2 = Color(0xFF7558D9)
        AccentSoft = Color(0xFFECEEFF)
        TextPrimary = Color(0xFF111318)
        TextSecondary = Color(0xFF5B6370)
        TextTertiary = Color(0xFF8C93A0)
        Danger = Color(0xFFD14343)
        Warn = Color(0xFFB26B08)
        CardBg = Color(0xFFFFFFFF)
        CardBgElevated = Color(0xFFF0F2F8)
        BgTop = Color(0xFFFAFBFD)
        BgBottom = Color(0xFFF1F3F8)
        DividerColor = Color(0xFFE7E9F0)
        BorderColor = Color(0xFFE2E5ED)
        InsetBg = Color(0xFFF4F6FA)
        NavBg = Color(0xFFFFFFFF)
        LogText = Color(0xFF4F5865)
        PrimaryBtnBg = Color(0xFF17191F)
        PrimaryBtnFg = Color(0xFFFFFFFF)
        PrimaryBtnRunningBg = Color(0xFFEEF1F7)
        PrimaryBtnDisabledBg = Color(0xFFE7E9EF)
        PrimaryBtnDisabledFg = Color(0xFF9AA1AD)
        SwitchCheckedThumb = Color(0xFFFFFFFF)
        SwitchUncheckedThumb = Color(0xFFFFFFFF)
        SwitchUncheckedTrack = Color(0xFFDDE1E9)
        SwitchUncheckedBorder = Color(0xFFC9CED8)
        RootTimerColors = lightColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            primaryContainer = AccentSoft,
            onPrimaryContainer = TextPrimary,
            secondary = Accent2,
            onSecondary = Color.White,
            background = BgTop,
            onBackground = TextPrimary,
            surface = CardBg,
            onSurface = TextPrimary,
            surfaceVariant = CardBgElevated,
            onSurfaceVariant = TextSecondary,
            outline = BorderColor,
            error = Danger,
            onError = Color.White,
        )
    }
}
