package com.sharkaawy.carlauncher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Label on one side, [−] value [+] on the other. Big touch targets for use while parked in a car. */
@Composable
fun Stepper(
    label: String,
    value: Int,
    unit: String,
    format: (Int) -> String = { "$it$unit" },
    step: Int = 1,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassChip(false, { onChange(value - step) }, Modifier.size(52.dp), CircleShape) { Text("−", fontSize = 26.sp) }
            Text(
                format(value), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(130.dp), textAlign = TextAlign.Center,
            )
            GlassChip(false, { onChange(value + step) }, Modifier.size(52.dp), CircleShape) { Text("+", fontSize = 26.sp) }
        }
    }
}
