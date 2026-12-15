package io.github.sproor.sleeptimer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.ui.theme.Warning

/** "Finish setup (N)" above the dial while required Setup items are open. */
@Composable
fun SetupBanner(pendingCount: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (pendingCount <= 0) return
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = Warning,
        border = BorderStroke(1.dp, Warning.copy(alpha = 0.5f)),
        modifier = modifier.widthIn(max = 480.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.main_finish_setup, pendingCount),
                style = MaterialTheme.typography.labelLarge,
            )
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}
