package io.github.ra1nify.luckyfuse.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RunningWithErrors
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.libxposed.service.HookedTarget
import io.github.ra1nify.luckyfuse.R

/** Framework-reported state of one hooked target process. */
@Composable
fun StateBadge(
    state: HookedTarget.State,
    modifier: Modifier = Modifier
) {
    val (icon, labelRes, color) = when (state) {
        HookedTarget.State.UP_TO_DATE -> Triple(
            Icons.Outlined.RadioButtonChecked,
            R.string.state_up_to_date,
            Color(0xFF4CAF50)
        )
        HookedTarget.State.STALE -> Triple(
            Icons.Outlined.Schedule,
            R.string.state_stale,
            Color(0xFFFF9800)
        )
        HookedTarget.State.RELOADING -> Triple(
            Icons.Outlined.RunningWithErrors,
            R.string.state_reloading,
            Color(0xFF2196F3)
        )
        HookedTarget.State.FAILED -> Triple(
            Icons.Outlined.AddCircleOutline,
            R.string.state_failed,
            Color(0xFFF44336)
        )
    }
    val label = stringResource(labelRes)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(16.dp),
            tint = color
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
