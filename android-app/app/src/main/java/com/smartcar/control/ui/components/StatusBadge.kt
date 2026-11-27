package com.smartcar.control.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartcar.control.ui.theme.NdColors
import com.smartcar.control.ui.theme.NdRadius
import com.smartcar.control.ui.theme.NdStatus
import com.smartcar.control.ui.theme.toColor

@Composable
fun StatusBadge(
    label: String,
    state: NdStatus,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val accent = state.toColor()
    val text = detail ?: when (state) {
        NdStatus.Ok -> "CONNECTED"
        NdStatus.Warn -> "DEGRADED"
        NdStatus.Bad -> "DISCONNECTED"
    }
    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(NdRadius.Pill))
            .background(if (state == NdStatus.Bad) accent.copy(alpha = 0.22f) else NdColors.Surface)
            .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(NdRadius.Pill))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = "$label $text" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = "$label  $text",
            color = NdColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}


