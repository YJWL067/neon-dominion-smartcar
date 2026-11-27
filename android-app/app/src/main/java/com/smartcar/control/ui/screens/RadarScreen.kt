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

@Composable
fun RadarScreen(
    wifiStatus: NdStatus,
    wsStatus: NdStatus,
    selectedTab: NdTab,
    onTabSelected: (NdTab) -> Unit,
    estopLatched: Boolean,
    onEstopEngage: () -> Unit,
    onEstopRelease: () -> Unit,
    leftPanels: @Composable () -> Unit,
    ppiCanvas: @Composable () -> Unit,
    rightPanels: @Composable () -> Unit,
    bottomTelemetry: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        ConnectionBar(
            title = "TACTICAL RADAR",
            wifiStatus = wifiStatus,
            wsStatus = wsStatus,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            estopLatched = estopLatched,
            onEstopEngage = onEstopEngage,
            onEstopRelease = onEstopRelease,
        )
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(NdSpace.Sm),
            horizontalArrangement = Arrangement.spacedBy(NdSpace.Sm),
        ) {
            Box(Modifier.weight(0.24f).fillMaxHeight()) { leftPanels() }
            Box(Modifier.weight(0.52f).fillMaxHeight()) { ppiCanvas() }
            Box(Modifier.weight(0.24f).fillMaxHeight()) { rightPanels() }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = NdSpace.Sm, vertical = 4.dp)) {
            bottomTelemetry()
        }
    }
}
