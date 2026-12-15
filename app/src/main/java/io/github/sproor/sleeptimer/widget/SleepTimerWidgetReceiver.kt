package io.github.sproor.sleeptimer.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** Entry point the launcher talks to; Glance renders [SleepTimerWidget]. */
class SleepTimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SleepTimerWidget()
}
