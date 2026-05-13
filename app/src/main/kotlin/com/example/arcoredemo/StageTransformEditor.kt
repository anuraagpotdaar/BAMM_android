package com.example.arcoredemo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun StageTransformEditor(
    title: String,
    rotX: Float, onRotX: (Float) -> Unit,
    rotY: Float, onRotY: (Float) -> Unit,
    rotZ: Float, onRotZ: (Float) -> Unit,
    scale: Float, onScale: (Float) -> Unit,
    posX: Float, onPosX: (Float) -> Unit,
    posY: Float, onPosY: (Float) -> Unit,
    posZ: Float, onPosZ: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onSave: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .background(Color(0xE61A1F26), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
        )
        Adjuster("Rot X", rotX, "°", { onRotX(wrap(rotX - 5f)) }, { onRotX(wrap(rotX + 5f)) })
        Adjuster("Rot Y", rotY, "°", { onRotY(wrap(rotY - 5f)) }, { onRotY(wrap(rotY + 5f)) })
        Adjuster("Rot Z", rotZ, "°", { onRotZ(wrap(rotZ - 5f)) }, { onRotZ(wrap(rotZ + 5f)) })
        Adjuster(
            "Scale", scale, "×",
            { onScale((scale - 0.05f).coerceAtLeast(0.05f)) },
            { onScale((scale + 0.05f).coerceAtMost(5.0f)) },
        )
        Adjuster("Pos X", posX, "m",
            { onPosX((posX - 0.05f).coerceAtLeast(-30f)) },
            { onPosX((posX + 0.05f).coerceAtMost(30f)) })
        Adjuster("Pos Y", posY, "m",
            { onPosY((posY - 0.05f).coerceAtLeast(-30f)) },
            { onPosY((posY + 0.05f).coerceAtMost(30f)) })
        Adjuster("Pos Z", posZ, "m",
            { onPosZ((posZ - 0.05f).coerceAtLeast(-30f)) },
            { onPosZ((posZ + 0.05f).coerceAtMost(30f)) })
        if (onSave != null) {
            FilledTonalButton(
                onClick = onSave,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF2E7D32),
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save", fontSize = 13.sp) }
        }
    }
}

@Composable
private fun Adjuster(
    label: String,
    value: Float,
    unit: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = Color(0xFFCCD7E5),
            fontSize = 13.sp,
            modifier = Modifier.padding(end = 4.dp),
        )
        Text(
            text = "${formatValue(value)}$unit",
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier
                .background(Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(
                onClick = onMinus,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF3B4453),
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) { Text("−", fontSize = 14.sp) }
            FilledTonalButton(
                onClick = onPlus,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF3B4453),
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) { Text("+", fontSize = 14.sp) }
        }
    }
}

private fun wrap(deg: Float): Float = ((deg + 540f) % 360f) - 180f

private fun formatValue(v: Float): String {
    val abs = kotlin.math.abs(v)
    return if (abs < 10f) "%+.2f".format(v) else "%+.1f".format(v)
}
