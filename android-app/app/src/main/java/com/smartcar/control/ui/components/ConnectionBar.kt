package com.smartcar.control.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartcar.control.ui.theme.NdColors
import com.smartcar.control.ui.theme.NdSpace
import com.smartcar.control.ui.theme.NdStatus

enum class NdTab { Drive, Radar, Waypoint }

@Composable
fun ConnectionBar(
    title: String,
    wifiStatus: NdStatus,
    wsStatus: NdStatus,
    selectedTab: NdTab,
    onTabSelected: (NdTab) -> Unit,
    estopLatched: Boolean,
    onEstopEngage: () -> Unit,
    onEstopRelease: () -> Unit,
    modifier: Modifier = Modifier,
    batteryText: String? = null,
    clockText: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(NdColors.Surface.copy(alpha = 0.92f))
            .padding(horizontal = NdSpace.Md, vertical = NdSpace.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NdSpace.Sm),
    ) {
        Text(
            text = title,
            color = NdColors.Cyan,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        NdTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Text(
                text = when (tab) {
                    NdTab.Drive -> "驾驶"
                    NdTab.Radar -> "雷达"
                    NdTab.Waypoint -> "导航"
                },
                color = if (selected) NdColors.Cyan else NdColors.TextMuted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { onTabSelected(tab) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        StatusBadge("WiFi", wifiStatus)
        StatusBadge("WS", wsStatus)
        if (!batteryText.isNullOrBlank()) {
            Text(batteryText, color = NdColors.TextMuted, fontSize = 11.sp, maxLines = 1)
        }
        if (!clockText.isNullOrBlank()) {
            Text(clockText, color = NdColors.TextMuted, fontSize = 11.sp, maxLines = 1)
        }
        EStopButton(
            latched = estopLatched,
            onEngage = onEstopEngage,
            onRelease = onEstopRelease,
            diameter = 56.dp,
        )
    }
}
