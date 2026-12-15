package io.github.sproor.sleeptimer.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.setup.SetupItem
import io.github.sproor.sleeptimer.setup.SetupItemId
import io.github.sproor.sleeptimer.ui.theme.IndigoLight
import io.github.sproor.sleeptimer.ui.theme.Success
import io.github.sproor.sleeptimer.ui.theme.Warning

/** What the Setup screen can ask the activity to do. */
interface SetupActions {
    fun onAction(id: SetupItemId)
    fun onOpenAppInfo()
    fun onOpenUrl(url: String)
}

/** Everything that depends on the Android version or the phone maker, as a list of cards. */
@Composable
fun SetupScreen(items: List<SetupItem>, actions: SetupActions, onBack: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.setup_back))
                    }
                    Text(
                        text = stringResource(R.string.setup_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                val allRequiredDone = items.none { it.required && !it.done }
                Text(
                    text = stringResource(if (allRequiredDone) R.string.setup_all_done else R.string.setup_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                items.forEach { item -> SetupCard(item, actions) }
            }
        }
    }
}

@Composable
private fun SetupCard(item: SetupItem, actions: SetupActions) {
    val texts = textsFor(item.id)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusIcon(item)
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(texts.title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(statusText(item)),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor(item),
                    )
                }
            }
            Text(
                text = stringResource(texts.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.done) return@Column

            Text(text = stringResource(texts.degraded), style = MaterialTheme.typography.bodyMedium, color = Warning)
            item.vendor?.let { vendor ->
                Text(
                    text = stringResource(R.string.setup_battery_vendor_note, vendor.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Warning,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { actions.onAction(item.id) }) { Text(stringResource(texts.action)) }
                item.helpUrl?.let { url ->
                    OutlinedButton(onClick = { actions.onOpenUrl(url) }) {
                        val label = item.vendor?.let { stringResource(R.string.setup_battery_vendor_link, it.displayName) }
                            ?: stringResource(R.string.setup_battery_generic_link)
                        Text(label)
                    }
                }
            }
            if (item.showRestrictedHelp) RestrictedSettingsHelp(onOpenAppInfo = actions::onOpenAppInfo)
        }
    }
}

/** Expandable "Allow restricted settings" steps for APKs installed from a browser (Android 13+). */
@Composable
private fun RestrictedSettingsHelp(onOpenAppInfo: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(R.string.setup_lock_restricted_toggle))
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = stringResource(R.string.setup_lock_restricted_steps),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = onOpenAppInfo) { Text(stringResource(R.string.setup_lock_open_app_info)) }
            }
        }
    }
}

@Composable
private fun StatusIcon(item: SetupItem) {
    val icon = when {
        item.done -> R.drawable.ic_check_circle
        item.required -> R.drawable.ic_warning
        else -> R.drawable.ic_info
    }
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = statusColor(item),
        modifier = Modifier.size(24.dp),
    )
}

private fun statusText(item: SetupItem): Int = when {
    item.done -> R.string.setup_status_done
    item.required -> R.string.setup_status_required
    else -> R.string.setup_status_recommended
}

private fun statusColor(item: SetupItem): Color = when {
    item.done -> Success
    item.required -> Warning
    else -> IndigoLight
}

private data class SetupTexts(val title: Int, val description: Int, val degraded: Int, val action: Int)

private fun textsFor(id: SetupItemId): SetupTexts = when (id) {
    SetupItemId.NOTIFICATIONS -> SetupTexts(
        R.string.setup_notifications_title,
        R.string.setup_notifications_text,
        R.string.setup_notifications_degraded,
        R.string.setup_notifications_action,
    )
    SetupItemId.EXACT_ALARMS -> SetupTexts(
        R.string.setup_alarms_title,
        R.string.setup_alarms_text,
        R.string.setup_alarms_degraded,
        R.string.setup_alarms_action,
    )
    SetupItemId.LOCK_SERVICE -> SetupTexts(
        R.string.setup_lock_title,
        R.string.setup_lock_text,
        R.string.setup_lock_degraded,
        R.string.setup_lock_action,
    )
    SetupItemId.BATTERY -> SetupTexts(
        R.string.setup_battery_title,
        R.string.setup_battery_text,
        R.string.setup_battery_degraded,
        R.string.setup_battery_action,
    )
}
