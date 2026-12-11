package app.proximityalarm.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.proximityalarm.domain.AlarmStatus
import app.proximityalarm.ui.theme.Spacing

@Composable
fun StatusPill(status: AlarmStatus) {
    val scheme = MaterialTheme.colorScheme
    val (label, bg, fg) = when (status) {
        AlarmStatus.INACTIVE -> Triple("Off", scheme.surfaceVariant, scheme.onSurfaceVariant)
        AlarmStatus.ARMING -> Triple("Starting", scheme.secondaryContainer, scheme.onSecondaryContainer)
        AlarmStatus.WAITING_TO_EXIT -> Triple("Arms once you leave", scheme.secondaryContainer, scheme.onSecondaryContainer)
        AlarmStatus.ARMED -> Triple("On", scheme.primaryContainer, scheme.onPrimaryContainer)
        AlarmStatus.TRIGGERED -> Triple("Arrived", scheme.tertiaryContainer, scheme.onTertiaryContainer)
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** A problem that will stop an alarm from ringing, with the one action that fixes it. */
@Composable
fun FixItCard(title: String, body: String, action: String, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = Spacing.m, end = Spacing.s, top = Spacing.m, bottom = Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp, end = Spacing.s))
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.m, top = Spacing.l, bottom = Spacing.xs),
    )
}

@Composable
fun SettingRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.m, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(title, subtitle, onClick = { onChange(!checked) }) { Switch(checked = checked, onCheckedChange = onChange) }

/** One line of the reliability checklist: green tick when fine, otherwise tap to open the fixing screen. */
@Composable
fun CheckRow(title: String, okText: String, problemText: String, ok: Boolean, onFix: () -> Unit) =
    SettingRow(title, if (ok) okText else problemText, onClick = if (ok) null else onFix) {
        if (ok) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "OK", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        } else {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = "Needs attention", tint = Color(0xFFB3261E), modifier = Modifier.size(24.dp))
        }
    }
