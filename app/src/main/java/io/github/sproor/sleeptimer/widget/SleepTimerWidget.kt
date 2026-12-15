package io.github.sproor.sleeptimer.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartService
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.TimerSource
import io.github.sproor.sleeptimer.timer.SleepTimerService

/**
 * Home screen widget with three quick starts. A tap starts the timer service in the foreground directly
 * (allowed after a tap on a widget); during a countdown it restarts the timer with the new time.
 * Narrow widgets show only the buttons, wide ones also the title.
 *
 * Buttons are boxes with a drawable background rather than Glance `Button`: below API 31 the emulated button
 * does not centre its text once stretched, and the drawable keeps the same look on every API level.
 */
class SleepTimerWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(NARROW, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Logx.d("SleepTimerWidget.provideGlance", "providing", "id" to id)
        provideContent { WidgetContent() }
    }

    @Composable
    private fun WidgetContent() {
        val context = LocalContext.current
        val size = LocalSize.current
        val wide = size.width >= WIDE.width
        Logx.d("SleepTimerWidget.content", "composing", "widthDp" to size.width.value, "heightDp" to size.height.value, "wide" to wide)

        val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceModifier.background(WIDGET_BACKGROUND).cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            GlanceModifier.background(ImageProvider(R.drawable.widget_background))
        }
        val root = GlanceModifier.fillMaxSize().appWidgetBackground().then(background).padding(horizontal = 8.dp)

        Row(modifier = root, verticalAlignment = Alignment.CenterVertically) {
            if (wide) {
                Text(
                    text = context.getString(R.string.widget_title),
                    style = TextStyle(
                        color = ColorProvider(WIDGET_TEXT),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = GlanceModifier.defaultWeight().padding(start = 8.dp, end = 4.dp),
                )
            }
            PRESETS.forEachIndexed { index, minutes ->
                if (index > 0) Spacer(GlanceModifier.width(6.dp))
                val width = if (wide) GlanceModifier.width(WIDE_BUTTON_WIDTH) else GlanceModifier.defaultWeight()
                StartButton(context, minutes, modifier = width)
            }
        }
    }

    @Composable
    private fun StartButton(context: Context, minutes: Int, modifier: GlanceModifier) {
        val description = context.resources.getQuantityString(R.plurals.widget_start_minutes, minutes, minutes)
        Box(
            modifier = modifier
                .height(BUTTON_HEIGHT)
                .background(ImageProvider(R.drawable.widget_button_background))
                .clickable(
                    actionStartService(
                        SleepTimerService.startIntent(context, minutes, TimerSource.WIDGET),
                        isForegroundService = true,
                    ),
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = minutes.toString(),
                style = TextStyle(
                    color = ColorProvider(WIDGET_BUTTON_TEXT),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }

    private companion object {
        val PRESETS = listOf(15, 30, 60)

        /** 2×1 cells: buttons only. */
        val NARROW = DpSize(110.dp, 40.dp)

        /** Wide enough for the title next to the buttons. */
        val WIDE = DpSize(250.dp, 40.dp)

        val BUTTON_HEIGHT = 40.dp
        val WIDE_BUTTON_WIDTH = 52.dp

        // The widget's own copy of the night palette (`ui/theme/Color.kt`: Black, TextPrimary,
        // OnIndigoContainer). Entry points do not import each other's internals.
        val WIDGET_BACKGROUND = Color(0xFF000000)
        val WIDGET_TEXT = Color(0xFFE0E0E0)
        val WIDGET_BUTTON_TEXT = Color(0xFFD5D9F2)
    }
}
