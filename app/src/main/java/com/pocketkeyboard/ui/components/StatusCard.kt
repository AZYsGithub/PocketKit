package com.pocketkeyboard.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketkeyboard.hid.BluetoothHidSnapshot
import com.pocketkeyboard.hid.BluetoothHidState
import com.pocketkeyboard.hid.GadgetBackend
import com.pocketkeyboard.hid.GadgetEnvironment
import com.pocketkeyboard.hid.UsbBridgeServer
import com.pocketkeyboard.hid.UsbBridgeStatus
import com.pocketkeyboard.ui.theme.ArmedGreen
import com.pocketkeyboard.ui.theme.DisarmedRed
import com.pocketkeyboard.ui.theme.WarningAmber
import com.pocketkeyboard.viewmodel.ConnectionStatus
import com.pocketkeyboard.viewmodel.TransportMode

/**
 * Dedicated Connect page for switching between No-Root Bluetooth HID, USB Bridge, and Root USB HID,
 * and pairing/connecting hosts.
 */
@Composable
fun StatusCard(
    transportMode: TransportMode,
    bluetoothSnapshot: BluetoothHidSnapshot,
    bluetoothBridgeHost: String?,
    usbBridgeStatus: UsbBridgeStatus,
    rootAvailable: Boolean,
    gadgetEnvironment: GadgetEnvironment?,
    hidArmed: Boolean,
    connectionStatus: ConnectionStatus,
    isLoading: Boolean,
    errorMessage: String?,
    onSelectTransportMode: (TransportMode) -> Unit,
    onToggleBluetoothHid: (Boolean) -> Unit,
    onConnectBluetoothHost: (String) -> Unit,
    onDisconnectBluetoothHost: () -> Unit,
    onRefreshBluetooth: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onToggleUsbBridge: (Boolean) -> Unit,
    onRefreshUsbBridge: () -> Unit,
    onOpenTetherSettings: () -> Unit,
    onToggleHid: (Boolean) -> Unit,
    onRefreshEnvironment: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TransportModeSelector(
            selectedMode = transportMode,
            enabled = !isLoading,
            onSelectMode = onSelectTransportMode
        )

        when (transportMode) {
            TransportMode.BLUETOOTH -> {
                BluetoothStatusSection(
                    snapshot = bluetoothSnapshot,
                    bluetoothBridgeHost = bluetoothBridgeHost,
                    errorMessage = errorMessage,
                    isLoading = isLoading,
                    onToggleBluetoothHid = onToggleBluetoothHid,
                    onConnectBluetoothHost = onConnectBluetoothHost,
                    onDisconnectBluetoothHost = onDisconnectBluetoothHost,
                    onRefreshBluetooth = onRefreshBluetooth,
                    onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                    onRequestEnableBluetooth = onRequestEnableBluetooth,
                    onMakeDiscoverable = onMakeDiscoverable,
                    onOpenBluetoothSettings = onOpenBluetoothSettings
                )
            }

            TransportMode.USB_BRIDGE -> {
                UsbBridgeStatusSection(
                    status = usbBridgeStatus,
                    errorMessage = errorMessage,
                    isLoading = isLoading,
                    onToggleUsbBridge = onToggleUsbBridge,
                    onRefreshUsbBridge = onRefreshUsbBridge,
                    onOpenTetherSettings = onOpenTetherSettings
                )
            }

            TransportMode.USB_ROOT -> {
                UsbRootStatusSection(
                    rootAvailable = rootAvailable,
                    gadgetEnvironment = gadgetEnvironment,
                    hidArmed = hidArmed,
                    connectionStatus = connectionStatus,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onToggleHid = onToggleHid,
                    onRefreshEnvironment = onRefreshEnvironment
                )
            }
        }
    }
}

@Composable
private fun TransportModeSelector(
    selectedMode: TransportMode,
    enabled: Boolean,
    onSelectMode: (TransportMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TransportOptionPill(
                title = "Bluetooth",
                subtitle = "Wireless",
                icon = Icons.Filled.Bluetooth,
                selected = selectedMode == TransportMode.BLUETOOTH,
                enabled = enabled,
                onClick = { onSelectMode(TransportMode.BLUETOOTH) },
                modifier = Modifier.weight(1f)
            )
            TransportOptionPill(
                title = "USB Bridge",
                subtitle = "No Root • Fast",
                icon = Icons.Filled.Usb,
                selected = selectedMode == TransportMode.USB_BRIDGE,
                enabled = enabled,
                onClick = { onSelectMode(TransportMode.USB_BRIDGE) },
                modifier = Modifier.weight(1f)
            )
            TransportOptionPill(
                title = "USB Root",
                subtitle = "BIOS HID",
                icon = Icons.Filled.Shield,
                selected = selectedMode == TransportMode.USB_ROOT,
                enabled = enabled,
                onClick = { onSelectMode(TransportMode.USB_ROOT) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TransportOptionPill(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (selected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    } else {
        null
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = border
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = contentColor.copy(alpha = 0.8f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UsbBridgeStatusSection(
    status: UsbBridgeStatus,
    errorMessage: String?,
    isLoading: Boolean,
    onToggleUsbBridge: (Boolean) -> Unit,
    onRefreshUsbBridge: () -> Unit,
    onOpenTetherSettings: () -> Unit
) {
    val cardColor by animateColorAsState(
        targetValue = when {
            status.isConnected -> MaterialTheme.colorScheme.primaryContainer
            status.isListening -> MaterialTheme.colorScheme.secondaryContainer
            errorMessage != null -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "usbBridgeCardColor"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Usb,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = when {
                            status.isConnected -> ArmedGreen
                            status.isListening -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "PocketKeyboard",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = when {
                                status.isConnected ->
                                    "Connected via ${status.transportLabel ?: "USB Bridge"}"
                                status.isListening ->
                                    "Ready on port ${UsbBridgeServer.PORT} — run PocketPadXboxBridge.exe"
                                else -> "USB Bridge Stopped"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when {
                            status.isConnected -> "ACTIVE"
                            status.isListening -> "WAIT"
                            else -> "OFF"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            status.isConnected -> ArmedGreen
                            status.isListening -> MaterialTheme.colorScheme.primary
                            else -> DisarmedRed
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = status.isListening,
                        onCheckedChange = onToggleUsbBridge,
                        enabled = !isLoading,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ArmedGreen,
                            checkedTrackColor = ArmedGreen.copy(alpha = 0.5f)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = ArmedGreen
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "No Root Required",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.SportsEsports,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (status.isConnected) ArmedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "500 Hz Gamepad + Mouse + Keys",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (status.isConnected && status.peerAddress != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "PC Peer: ${status.peerAddress}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Low-Latency Wired Setup",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedButton(
                    onClick = onRefreshUsbBridge,
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh")
                }
            }

            Text(
                text = "1. USB Tethering (~1 ms raw UDP): Plug in a USB data cable, enable USB Tethering, and run PocketPadXboxBridge.exe on your PC. (Turn off mobile data if your PC uses Wi-Fi.)\n2. USB Debugging / ADB (~2-4 ms TCP): Enable USB Debugging once and run PocketPadXboxBridge.exe — keeps your PC Wi-Fi & ping completely untouched.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenTetherSettings,
                    modifier = Modifier.weight(1f),
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tether Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            HorizontalDivider()

            Text(
                text = if (status.localUsbIps.isEmpty()) {
                    "USB/LAN IPs (port ${UsbBridgeServer.PORT}): None active yet (ADB USB does not need a phone IP)"
                } else {
                    "USB/LAN IPs (port ${UsbBridgeServer.PORT}): ${status.localUsbIps.joinToString(", ")}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BluetoothStatusSection(
    snapshot: BluetoothHidSnapshot,
    bluetoothBridgeHost: String?,
    errorMessage: String?,
    isLoading: Boolean,
    onToggleBluetoothHid: (Boolean) -> Unit,
    onConnectBluetoothHost: (String) -> Unit,
    onDisconnectBluetoothHost: () -> Unit,
    onRefreshBluetooth: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    val cardColor by animateColorAsState(
        targetValue = when {
            snapshot.state == BluetoothHidState.CONNECTED || bluetoothBridgeHost != null ->
                MaterialTheme.colorScheme.primaryContainer
            snapshot.state == BluetoothHidState.READY ||
                snapshot.state == BluetoothHidState.CONNECTING ||
                snapshot.state == BluetoothHidState.REGISTERING ->
                MaterialTheme.colorScheme.secondaryContainer
            snapshot.state == BluetoothHidState.ERROR ||
                snapshot.state == BluetoothHidState.UNSUPPORTED ||
                snapshot.state == BluetoothHidState.NO_ADAPTER ->
                MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "btCardColor"
    )

    val btServiceActive = snapshot.state in setOf(
        BluetoothHidState.REGISTERING,
        BluetoothHidState.READY,
        BluetoothHidState.CONNECTING,
        BluetoothHidState.CONNECTED
    )
    val canToggleBtService = !isLoading && snapshot.state !in setOf(
        BluetoothHidState.UNSUPPORTED,
        BluetoothHidState.NO_ADAPTER,
        BluetoothHidState.PERMISSION_REQUIRED,
        BluetoothHidState.BLUETOOTH_OFF
    )
    val btReadyForDevices = snapshot.state !in setOf(
        BluetoothHidState.UNSUPPORTED,
        BluetoothHidState.NO_ADAPTER,
        BluetoothHidState.PERMISSION_REQUIRED,
        BluetoothHidState.BLUETOOTH_OFF
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> Icons.Filled.BluetoothConnected
                            BluetoothHidState.BLUETOOTH_OFF,
                            BluetoothHidState.NO_ADAPTER,
                            BluetoothHidState.UNSUPPORTED -> Icons.Filled.BluetoothDisabled
                            else -> Icons.Filled.Bluetooth
                        },
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> ArmedGreen
                            BluetoothHidState.READY,
                            BluetoothHidState.CONNECTING -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "PocketKeyboard",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = when {
                                snapshot.state == BluetoothHidState.CONNECTED ->
                                    "Connected to ${snapshot.connectedDeviceName ?: "Host"}"
                                bluetoothBridgeHost != null ->
                                    "Gamepad Bridge active ($bluetoothBridgeHost)"
                                snapshot.state == BluetoothHidState.CONNECTING -> "Connecting to host..."
                                snapshot.state == BluetoothHidState.READY -> "Ready — waiting for host"
                                snapshot.state == BluetoothHidState.REGISTERING -> "Starting Bluetooth HID..."
                                snapshot.state == BluetoothHidState.BLUETOOTH_OFF -> "Bluetooth is turned off"
                                snapshot.state == BluetoothHidState.PERMISSION_REQUIRED -> "Bluetooth permission needed"
                                snapshot.state == BluetoothHidState.NO_ADAPTER -> "No Bluetooth adapter found"
                                snapshot.state == BluetoothHidState.UNSUPPORTED -> "Requires Android 9 or higher"
                                snapshot.state == BluetoothHidState.ERROR -> "Bluetooth HID Error"
                                else -> "Bluetooth HID Inactive"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> "ACTIVE"
                            BluetoothHidState.READY -> "READY"
                            BluetoothHidState.REGISTERING,
                            BluetoothHidState.CONNECTING -> "WAIT"
                            else -> "OFF"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> ArmedGreen
                            BluetoothHidState.READY -> MaterialTheme.colorScheme.primary
                            else -> DisarmedRed
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = btServiceActive,
                        onCheckedChange = onToggleBluetoothHid,
                        enabled = canToggleBtService,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ArmedGreen,
                            checkedTrackColor = ArmedGreen.copy(alpha = 0.5f)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = ArmedGreen
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "No Root Required",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> Icons.Filled.BluetoothConnected
                            BluetoothHidState.ERROR -> Icons.Filled.Warning
                            else -> Icons.Filled.Bluetooth
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> ArmedGreen
                            BluetoothHidState.ERROR -> WarningAmber
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (snapshot.state) {
                            BluetoothHidState.CONNECTED -> "BT Connected"
                            BluetoothHidState.READY -> "Service Registered"
                            BluetoothHidState.CONNECTING,
                            BluetoothHidState.REGISTERING -> "Connecting..."
                            BluetoothHidState.ERROR -> "Error"
                            else -> "Disconnected"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (bluetoothBridgeHost != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.SportsEsports,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = ArmedGreen
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Xbox Gamepad Bridge: $bluetoothBridgeHost",
                        style = MaterialTheme.typography.labelMedium,
                        color = ArmedGreen
                    )
                }
            }

            if (snapshot.state == BluetoothHidState.PERMISSION_REQUIRED) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRequestBluetoothPermissions,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant Bluetooth Permission")
                }
            } else if (snapshot.state == BluetoothHidState.BLUETOOTH_OFF) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRequestEnableBluetooth,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Turn On Bluetooth")
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    if (btReadyForDevices) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Host Devices",
                        style = MaterialTheme.typography.titleMedium
                    )
                    OutlinedButton(
                        onClick = onRefreshBluetooth,
                        enabled = !isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Refresh")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "To pair a new PC, laptop, TV, or tablet: tap Make Discoverable, then select this phone from your host's Bluetooth settings.\nFor Windows PC games (Xbox 360 / XInput), run PocketPadXboxBridge.exe — it auto-connects via Bluetooth Direct Bridge (no unpairing needed). If you also want native Bluetooth HID Gamepad in testers without the bridge, forget & re-pair your phone once.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onMakeDiscoverable,
                        modifier = Modifier.weight(1f),
                        enabled = !isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Make Discoverable", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onOpenBluetoothSettings,
                        enabled = !isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("BT Settings")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))

                if (snapshot.pairedDevices.isEmpty()) {
                    Text(
                        text = "No paired Bluetooth devices yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshot.pairedDevices.forEach { device ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Devices,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                        tint = if (device.isConnected) {
                                            ArmedGreen
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = device.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (device.isConnected) {
                                                "${device.address} • Connected"
                                            } else {
                                                device.address
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (device.isConnected) {
                                                ArmedGreen
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                if (device.isConnected) {
                                    OutlinedButton(onClick = onDisconnectBluetoothHost) {
                                        Text("Disconnect")
                                    }
                                } else {
                                    Button(
                                        onClick = { onConnectBluetoothHost(device.address) },
                                        enabled = !isLoading &&
                                            snapshot.state != BluetoothHidState.CONNECTING
                                    ) {
                                        Text("Connect")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsbRootStatusSection(
    rootAvailable: Boolean,
    gadgetEnvironment: GadgetEnvironment?,
    hidArmed: Boolean,
    connectionStatus: ConnectionStatus,
    isLoading: Boolean,
    errorMessage: String?,
    onToggleHid: (Boolean) -> Unit,
    onRefreshEnvironment: () -> Unit
) {
    val cardColor by animateColorAsState(
        targetValue = when {
            !rootAvailable -> MaterialTheme.colorScheme.errorContainer
            hidArmed -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "usbCardColor"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Keyboard,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = if (hidArmed) ArmedGreen
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "PocketKeyboard",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = if (hidArmed) "USB Keyboard Active"
                            else "USB HID Inactive",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (hidArmed) "ARMED" else "DISARMED",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hidArmed) ArmedGreen else DisarmedRed
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = hidArmed,
                        onCheckedChange = onToggleHid,
                        enabled = rootAvailable && !isLoading,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ArmedGreen,
                            checkedTrackColor = ArmedGreen.copy(alpha = 0.5f)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (rootAvailable) ArmedGreen else DisarmedRed
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (rootAvailable) "Root OK" else "No Root",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when (connectionStatus) {
                            ConnectionStatus.CONNECTED -> Icons.Filled.Usb
                            ConnectionStatus.ERROR -> Icons.Filled.Warning
                            else -> Icons.Filled.UsbOff
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = when (connectionStatus) {
                            ConnectionStatus.CONNECTED -> ArmedGreen
                            ConnectionStatus.ERROR -> WarningAmber
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (connectionStatus) {
                            ConnectionStatus.CONNECTED -> "USB Connected"
                            ConnectionStatus.CONNECTING -> "Connecting..."
                            ConnectionStatus.ERROR -> "Error"
                            ConnectionStatus.DISCONNECTED -> "Disconnected"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    // Kernel / USB Gadget diagnostics card
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "USB Gadget Diagnostics",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedButton(
                    onClick = onRefreshEnvironment,
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-check")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val backendLabel = when (gadgetEnvironment?.backend) {
                GadgetBackend.CONFIGFS -> "ConfigFS (${gadgetEnvironment.configFsPath})"
                GadgetBackend.EXISTING_HIDG -> "Kernel HID Node (${gadgetEnvironment.hidDevicePath})"
                GadgetBackend.ANDROID_USB -> "Legacy android_usb"
                GadgetBackend.NONE -> "Not detected"
                null -> "Checking..."
            }
            Text(
                text = "Backend: $backendLabel",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "UDC: ${gadgetEnvironment?.udcName ?: "None"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Keyboard Node: ${gadgetEnvironment?.hidDevicePath ?: "Created when armed"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Mouse Node: ${gadgetEnvironment?.mouseDevicePath ?: "Created when armed"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Gamepad Node: ${gadgetEnvironment?.gamepadDevicePath ?: "Created when armed"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Tablet Node: ${gadgetEnvironment?.tabletDevicePath ?: "Created when armed (if 4 endpoints)"}",
                style = MaterialTheme.typography.bodySmall
            )
            if (gadgetEnvironment?.hasGadgetFs == true) {
                Text(
                    text = "GadgetFS (/dev/gadget): Present",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
