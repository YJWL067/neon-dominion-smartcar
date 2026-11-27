package com.smartcar.control.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.smartcar.control.ui.theme.NdColors
import com.smartcar.control.ui.theme.NdRadius
import com.smartcar.control.ui.theme.NdSpace

@Composable
fun NdCard(
    modifier: Modifier = Modifier,
    accent: Color = NdColors.Stroke,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(NdRadius.Card))
            .background(NdColors.Card)
            .border(BorderStroke(1.dp, accent), RoundedCornerShape(NdRadius.Card))
            .padding(NdSpace.Md),
    ) {
        content()
    }
}
