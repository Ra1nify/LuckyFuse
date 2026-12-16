package io.github.ra1nify.luckyfuse.ui.specs.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.data.pref.OShinPrefs
import io.github.ra1nify.luckyfuse.ui.components.SwitchRow
import io.github.ra1nify.luckyfuse.ui.specs.AppSection
import io.github.ra1nify.luckyfuse.ui.specs.SectionNav
import io.github.ra1nify.luckyfuse.viewmodel.OShinConfig
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

/** OShin information-disguise switches. */
object OShinPrivacySection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        var config by remember(packageName) { mutableStateOf(viewModel.getOShinConfig(packageName)) }

        fun update(transform: (OShinConfig) -> OShinConfig) {
            // Re-read before writing: other sections share the same stored config, and
            // writing this stale snapshot back would silently revert their switches.
            config = transform(viewModel.getOShinConfig(packageName))
            viewModel.setOShinConfig(packageName, config)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.oshin_group_disguise),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )

            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Device code (Dynamic / Override).
                    SwitchRow(
                        title = stringResource(R.string.oshin_device_code_title),
                        checked = config.deviceCodeSpoofEnabled,
                        onCheckedChange = { enabled ->
                            update { it.copy(deviceCodeSpoofEnabled = enabled) }
                        }
                    )
                    if (config.deviceCodeSpoofEnabled) {
                        DeviceCodeContent(
                            config = config,
                            onModeChange = { mode -> update { it.copy(deviceCodeMode = mode) } },
                            onCodeChange = { code -> update { it.copy(customDeviceCode = code) } }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }

                    // Widevine ID.
                    SwitchRow(
                        title = stringResource(R.string.oshin_item_widevine),
                        checked = config.widevineSpoofEnabled,
                        onCheckedChange = { enabled ->
                            update { it.copy(widevineSpoofEnabled = enabled) }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Customizable values.
                    ValueRow(
                        title = stringResource(R.string.oshin_field_android_id),
                        value = config.androidId,
                        enabled = config.androidIdSpoofEnabled,
                        valid = OShinPrefs.isValidAndroidId(config.androidId),
                        placeholder = OShinPrefs.DEFAULT_ANDROID_ID,
                        onEnabledChange = { enabled -> update { it.copy(androidIdSpoofEnabled = enabled) } },
                        onValueChange = { value -> update { it.copy(androidId = value) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ValueRow(
                        title = stringResource(R.string.oshin_field_mac),
                        value = config.mac,
                        enabled = config.macSpoofEnabled,
                        valid = OShinPrefs.isValidMac(config.mac),
                        placeholder = OShinPrefs.DEFAULT_MAC,
                        onEnabledChange = { enabled -> update { it.copy(macSpoofEnabled = enabled) } },
                        onValueChange = { value -> update { it.copy(mac = value) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ValueRow(
                        title = stringResource(R.string.oshin_field_device_name),
                        value = config.deviceName,
                        enabled = config.deviceNameSpoofEnabled,
                        valid = OShinPrefs.isValidText(config.deviceName),
                        placeholder = OShinPrefs.DEFAULT_DEVICE_NAME,
                        onEnabledChange = { enabled -> update { it.copy(deviceNameSpoofEnabled = enabled) } },
                        onValueChange = { value -> update { it.copy(deviceName = value) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ValueRow(
                        title = stringResource(R.string.oshin_field_serial),
                        value = config.serial,
                        enabled = config.serialSpoofEnabled,
                        valid = OShinPrefs.isValidText(config.serial),
                        placeholder = OShinPrefs.DEFAULT_SERIAL,
                        onEnabledChange = { enabled -> update { it.copy(serialSpoofEnabled = enabled) } },
                        onValueChange = { value -> update { it.copy(serial = value) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Coolapk follow verification.
                    SwitchRow(
                        title = stringResource(R.string.oshin_item_coolapk),
                        checked = config.coolapkBlocked,
                        onCheckedChange = { enabled -> update { it.copy(coolapkBlocked = enabled) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.oshin_restart_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/** A switch row with an optional custom-value field. */
@Composable
private fun ValueRow(
    title: String,
    value: String,
    enabled: Boolean,
    valid: Boolean,
    placeholder: String,
    onEnabledChange: (Boolean) -> Unit,
    onValueChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SwitchRow(title = title, checked = enabled, onCheckedChange = onEnabledChange)
        if (enabled) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                singleLine = true,
                isError = !valid,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                label = { Text(stringResource(R.string.oshin_field_hint)) },
                placeholder = { Text(placeholder) },
                supportingText = {
                    if (!valid) {
                        Text(
                            text = stringResource(R.string.oshin_field_invalid),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

/** Device-code mode selector and preview. */
@Composable
private fun DeviceCodeContent(
    config: OShinConfig,
    onModeChange: (String) -> Unit,
    onCodeChange: (String) -> Unit
) {
    val override = config.deviceCodeMode == OShinPrefs.MODE_OVERRIDE

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(
            text = stringResource(R.string.oshin_privacy_tips),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = override, onClick = { onModeChange(OShinPrefs.MODE_OVERRIDE) })
            Column(modifier = Modifier.padding(start = 4.dp)) {
                Text(
                    text = stringResource(R.string.oshin_device_code_mode_override),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.oshin_device_code_mode_override_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = !override, onClick = { onModeChange(OShinPrefs.MODE_DYNAMIC) })
            Column(modifier = Modifier.padding(start = 4.dp)) {
                Text(
                    text = stringResource(R.string.oshin_device_code_mode_dynamic),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.oshin_device_code_mode_dynamic_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (override) {
            val code = config.customDeviceCode
            val valid = OShinPrefs.isValidDeviceCode(code)
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = code.isNotEmpty() && !valid,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                label = { Text(stringResource(R.string.oshin_field_hint)) },
                placeholder = { Text("4a59eb0089874b9a97cc8c42") },
                supportingText = {
                    if (code.isNotEmpty() && !valid) {
                        Text(
                            text = stringResource(R.string.oshin_field_invalid),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ResultLine(
                text = if (valid) {
                    code.lowercase().chunked(12).joinToString(" ")
                } else {
                    stringResource(R.string.oshin_device_code_override_empty)
                }
            )
        } else {
            SegmentRow(
                label = stringResource(R.string.oshin_device_code_seg_a),
                value = OShinPrefs.SPOOFED_DRM_HEX,
                spoofed = true
            )
            Spacer(modifier = Modifier.height(8.dp))
            SegmentRow(
                label = stringResource(R.string.oshin_device_code_seg_b),
                value = if (config.androidIdSpoofEnabled) config.androidId else null,
                spoofed = config.androidIdSpoofEnabled
            )
            Spacer(modifier = Modifier.height(12.dp))
            ResultLine(
                text = config.derivedDeviceCode?.chunked(12)?.joinToString(" ")
                    ?: stringResource(R.string.oshin_device_code_unavailable)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ResultLine(text: String) {
    Text(
        text = stringResource(R.string.oshin_device_code_result),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium
    )
}

/** Displays one device-code segment and its source state. */
@Composable
private fun SegmentRow(label: String, value: String?, spoofed: Boolean) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (spoofed) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Text(
                    text = stringResource(
                        if (spoofed) {
                            R.string.oshin_device_code_state_spoofed
                        } else {
                            R.string.oshin_device_code_state_inherited
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = if (spoofed) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Text(
            text = value ?: "—",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
