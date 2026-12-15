package io.github.sproor.sleeptimer.ui.dial

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.core.TimeFormat
import io.github.sproor.sleeptimer.domain.DialMath
import io.github.sproor.sleeptimer.ui.theme.DialActionStyle
import io.github.sproor.sleeptimer.ui.theme.DialTimeStyle
import io.github.sproor.sleeptimer.ui.theme.Indigo
import io.github.sproor.sleeptimer.ui.theme.IndigoContainer
import io.github.sproor.sleeptimer.ui.theme.IndigoLight
import io.github.sproor.sleeptimer.ui.theme.OnIndigoContainer
import io.github.sproor.sleeptimer.ui.theme.Outline
import io.github.sproor.sleeptimer.ui.theme.SurfaceContainerHigh
import io.github.sproor.sleeptimer.ui.theme.TextSecondary
import io.github.sproor.sleeptimer.ui.theme.Track
import kotlin.math.hypot

private const val TALKBACK_STEP_MINUTES = 5

/**
 * Endless rotary dial: one turn is 60 minutes, counter-clockwise subtracts, 0–480 minutes.
 *
 * Rotation starts only on the ring; the middle belongs to [centerContent] (the Start/Stop button).
 * When [enabled] is false (while the timer runs) touches on the ring are ignored, the knob is hidden and the
 * arc shows [minutes] as the remaining time.
 */
@Composable
fun SleepDial(
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    centerContent: @Composable () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val currentOnChange by rememberUpdatedState(onMinutesChange)
    var totalDegrees by remember { mutableFloatStateOf(DialMath.degreesOf(minutes)) }
    // Read only outside composition, so writes during a drag cause no recomposition.
    val dragging = remember { BooleanHolder() }

    // Follow outside changes (the restored last time, TalkBack actions). During a drag the gesture leads:
    // [minutes] arrives a frame or two late and must not pull the knob back.
    LaunchedEffect(minutes) {
        if (!dragging.value && DialMath.minutesOf(totalDegrees) != minutes) totalDegrees = DialMath.degreesOf(minutes)
    }

    val colors = DialColors(
        track = Track,
        arc = Indigo,
        knob = IndigoLight,
        tick = Outline,
        hourDot = IndigoLight,
    )
    val description = stringResource(R.string.dial_description)
    val durationText = TimeFormat.duration(context, minutes)
    val stateText = if (enabled) durationText else stringResource(R.string.dial_remaining_description, durationText)
    val addLabel = stringResource(R.string.dial_action_add_five)
    val removeLabel = stringResource(R.string.dial_action_remove_five)

    BoxWithConstraints(
        modifier = modifier
            .semantics {
                contentDescription = description
                stateDescription = stateText
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = minutes.toFloat(),
                    range = 0f..DialMath.MAX_MINUTES.toFloat(),
                )
                if (enabled) {
                    customActions = listOf(
                        CustomAccessibilityAction(addLabel) {
                            currentOnChange((minutes + TALKBACK_STEP_MINUTES).coerceAtMost(DialMath.MAX_MINUTES))
                            true
                        },
                        CustomAccessibilityAction(removeLabel) {
                            currentOnChange((minutes - TALKBACK_STEP_MINUTES).coerceAtLeast(0))
                            true
                        },
                    )
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val geometry = DialGeometry.of(Size(size.width.toFloat(), size.height.toFloat()))
                    val startOffset = down.position - geometry.center
                    val startDistance = hypot(startOffset.x, startOffset.y)
                    if (startDistance < geometry.touchInnerRadius || startDistance > geometry.touchOuterRadius) {
                        return@awaitEachGesture
                    }
                    down.consume()
                    var previousAngle = DialMath.angleOf(startOffset.x, startOffset.y)
                    var lastLimit: DialMath.Limit? = null
                    Logx.d("SleepDial.gesture", "start", "minutes" to DialMath.minutesOf(totalDegrees))
                    dragging.value = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val offset: Offset = change.position - geometry.center
                            val angle = DialMath.angleOf(offset.x, offset.y)
                            if (hypot(offset.x, offset.y) < geometry.deadZoneRadius) {
                                // Too close to the middle: the angle jumps around, so skip this movement.
                                previousAngle = angle
                                change.consume()
                                continue
                            }
                            val step = DialMath.step(totalDegrees, previousAngle, angle)
                            previousAngle = angle
                            totalDegrees = step.totalDegrees
                            if (step.minuteChanged) {
                                view.dialTick(hourCrossed = step.hourCrossed)
                                currentOnChange(step.minutes)
                            }
                            if (step.hitLimit != null && step.hitLimit != lastLimit) {
                                Logx.d("SleepDial.gesture", "limit reached", "limit" to step.hitLimit)
                            }
                            lastLimit = step.hitLimit
                            change.consume()
                        }
                    } finally {
                        dragging.value = false
                    }
                    Logx.d("SleepDial.gesture", "end", "minutes" to DialMath.minutesOf(totalDegrees))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawDial(minutes = minutes, showKnob = enabled, colors = colors)
        }
        val geometry = DialGeometry.of(Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val centerDiameter = with(LocalDensity.current) {
            (geometry.ringRadius * 2f * DialGeometry.CENTER_BUTTON_FRACTION).toDp()
        }
        Box(modifier = Modifier.size(centerDiameter), contentAlignment = Alignment.Center) {
            centerContent()
        }
    }
}

/**
 * Round button in the middle of the dial: the time on top and the action ("START" / "STOP") below.
 * Both lines shrink to fit, so large font sizes never spill out of the circle.
 */
@Composable
fun DialCenterButton(
    timeText: String,
    actionText: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (enabled) IndigoContainer else SurfaceContainerHigh
    val content = if (enabled) OnIndigoContainer else TextSecondary
    val border = if (enabled) Indigo else Outline
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, border),
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            // Keep the text inside the square inscribed in the circle.
            val inset = maxWidth * 0.16f
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = inset, vertical = inset),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    text = timeText,
                    style = DialTimeStyle.copy(color = content, textAlign = TextAlign.Center),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = DialTimeStyle.fontSize),
                    modifier = Modifier.fillMaxWidth(),
                )
                BasicText(
                    text = actionText.uppercase(LocalConfiguration.current.locales[0]),
                    style = DialActionStyle.copy(color = content, textAlign = TextAlign.Center),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = DialActionStyle.fontSize),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

/** A plain mutable flag kept across recompositions; unlike Compose state, writing it triggers nothing. */
private class BooleanHolder(var value: Boolean = false)

/** Haptic tick for each minute and a stronger one when a whole hour is crossed. */
private fun View.dialTick(hourCrossed: Boolean) {
    val constant = when {
        !hourCrossed -> HapticFeedbackConstants.CLOCK_TICK
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.VIRTUAL_KEY
    }
    performHapticFeedback(constant)
}
