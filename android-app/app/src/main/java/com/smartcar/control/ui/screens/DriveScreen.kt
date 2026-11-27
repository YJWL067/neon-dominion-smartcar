package com.smartcar.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smartcar.control.ui.components.ConnectionBar
import com.smartcar.control.ui.components.NdTab
import com.smartcar.control.ui.theme.NdSpace
import com.smartcar.control.ui.theme.NdStatus

/**
 * Drive main screen shell (COMPOSE_SPEC §5.1).
 * Slot content keeps existing Control/Instrument/Telemetry panels; protocol unchanged.
 */
@Composable
fun DriveScreen(
    wifiStatus: NdStatus,
    wsStatus: NdStatus,
    selectedTab: NdTab,
    onTabSelected: (NdTab) -> Unit,
    estopLatched: Boolean,
    onEstopEngage: () -> Unit,
    onEstopRelease: () -> Unit,
    leftControls: @Composable () -> Unit,
    mainViewport: @Composable () -> Unit,
    rightSafety: @Composable () -> Unit,
    bottomTelemetry: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    batteryText: String? = null,
    clockText: String? = null,
) {
    Column(modifier.fillMaxSize()) {
        ConnectionBar(
            title = "NEON DOMINION",
            wifiStatus = wifiStatus,
            wsStatus = wsStatus,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            estopLatched = estopLatched,
            onEstopEngage = onEstopEngage,
            onEstopRelease = onEstopRelease,
            batteryText = batteryText,
            clockText = clockText,
        )
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(NdSpace.Sm),
            horizontalArrangement = Arrangement.spacedBy(NdSpace.Sm),
        ) {
            Box(Modifier.weight(0.22f).fillMaxHeight()) { leftControls() }
            Box(Modifier.weight(0.56f).fillMaxHeight()) { mainViewport() }
            Box(Modifier.weight(0.22f).fillMaxHeight()) { rightSafety() }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NdSpace.Sm, vertical = 4.dp),
        ) { bottomTelemetry() }
    }
}
