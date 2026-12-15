package io.github.sproor.sleeptimer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Sizes only in sp and no fixed heights on text containers, so the UI scales up to 200% font size.
private val Default = Typography()

val SleepTimerTypography = Typography(
    displayMedium = Default.displayMedium.copy(fontWeight = FontWeight.Light),
    headlineMedium = Default.headlineMedium.copy(fontWeight = FontWeight.Light),
    titleMedium = Default.titleMedium.copy(fontWeight = FontWeight.Medium),
    labelLarge = Default.labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp),
)

/** Time shown in the middle of the dial; the dial shrinks it to fit with auto-size. */
val DialTimeStyle = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Light)

/** "START" / "STOP" under the time in the middle of the dial. */
val DialActionStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp)
