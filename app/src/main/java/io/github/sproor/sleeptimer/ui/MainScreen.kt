package io.github.sproor.sleeptimer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.core.TimeFormat
import io.github.sproor.sleeptimer.domain.DialLayout
import io.github.sproor.sleeptimer.domain.LayoutRules
import io.github.sproor.sleeptimer.ui.components.SetupBanner
import io.github.sproor.sleeptimer.ui.dial.DialCenterButton
import io.github.sproor.sleeptimer.ui.dial.SleepDial

/** Share of the height the dial may take in the vertical layout; the rest is for the controls. */
private const val VERTICAL_DIAL_HEIGHT_SHARE = 0.62f

/**
 * Main screen. Narrow windows put the dial on top and the controls below; landscape and wide windows put the
 * dial on the left and the controls on the right. The controls scroll when they do not fit (large fonts on
 * small screens), so nothing is cut off.
 */
@Composable
fun MainScreen(
    state: MainUiState,
    setupPending: Int,
    onMinutesChange: (Int) -> Unit,
    onCenterClick: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val widthDp = with(density) { windowSize.width.toDp().value }
    val heightDp = with(density) { windowSize.height.toDp().value }
    val layout = LayoutRules.chooseLayout(widthDp, heightDp)
    LaunchedEffect(layout, widthDp, heightDp, density.fontScale) {
        Logx.d(
            "MainScreen.layout",
            "chosen",
            "widthDp" to widthDp.toInt(),
            "heightDp" to heightDp.toInt(),
            "layout" to layout,
            "fontScale" to density.fontScale,
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
        ) {
            val dial: @Composable (Dp) -> Unit = { size ->
                MainDial(state = state, onMinutesChange = onMinutesChange, onCenterClick = onCenterClick, size = size)
            }
            val controls: @Composable () -> Unit = {
                ControlsPanel(state = state, onOpenSetup = onOpenSetup)
            }
            when (layout) {
                DialLayout.Vertical -> {
                    val paneHeight = maxHeight * VERTICAL_DIAL_HEIGHT_SHARE
                    val size = dialSize(maxWidth, paneHeight)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                    ) {
                        SetupBanner(pendingCount = setupPending, onClick = onOpenSetup)
                        dial(size)
                        controls()
                    }
                }
                DialLayout.Horizontal -> {
                    val paneWidth = maxWidth / 2
                    val size = dialSize(paneWidth, maxHeight)
                    val maxPaneHeight = maxHeight
                    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            dial(size)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = maxPaneHeight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                        ) {
                            SetupBanner(pendingCount = setupPending, onClick = onOpenSetup)
                            controls()
                        }
                    }
                }
            }
        }
    }
}

/** Dial diameter for a pane: [LayoutRules.dialSize], but never larger than the pane itself. */
private fun dialSize(paneWidth: Dp, paneHeight: Dp): Dp {
    val rule = LayoutRules.dialSize(paneWidth.value, paneHeight.value).dp
    return min(rule, min(paneWidth, paneHeight))
}

@Composable
private fun MainDial(state: MainUiState, onMinutesChange: (Int) -> Unit, onCenterClick: () -> Unit, size: Dp) {
    if (!state.loaded) {
        Box(Modifier.size(size))
        return
    }
    val context = LocalContext.current
    val idle = state.phase == Phase.IDLE
    SleepDial(
        minutes = state.dialMinutes,
        onMinutesChange = onMinutesChange,
        enabled = idle,
        modifier = Modifier.size(size),
    ) {
        DialCenterButton(
            timeText = TimeFormat.duration(context, state.dialMinutes),
            actionText = stringResource(if (idle) R.string.main_start else R.string.main_stop),
            enabled = !idle || state.selectedMinutes > 0,
            onClick = onCenterClick,
        )
    }
}

@Composable
private fun ControlsPanel(state: MainUiState, onOpenSetup: () -> Unit) {
    val context = LocalContext.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        when (state.phase) {
            Phase.IDLE -> {
                Text(
                    text = TimeFormat.duration(context, state.selectedMinutes),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.main_idle_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                    textAlign = TextAlign.Center,
                )
            }
            Phase.RUNNING -> {
                state.endAtWallClockMs?.let { endAt ->
                    Text(
                        text = TimeFormat.turnsOffAt(context, endAt),
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    text = stringResource(R.string.duration_min_left, state.remainingMinutes),
                    style = MaterialTheme.typography.titleMedium,
                    color = secondary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.main_running_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                    textAlign = TextAlign.Center,
                )
            }
            Phase.FADING -> Text(
                text = stringResource(R.string.main_fading_out),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Phase.FINISHING -> Text(
                text = stringResource(R.string.main_finishing),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
        }
        TextButton(onClick = onOpenSetup) {
            Text(text = stringResource(R.string.main_setup), style = MaterialTheme.typography.labelLarge)
        }
    }
}
