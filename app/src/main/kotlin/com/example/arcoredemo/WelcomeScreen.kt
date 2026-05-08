package com.example.arcoredemo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.arcoredemo.bamm.BackendMode
import com.example.arcoredemo.bamm.BackendModel

@Composable
fun WelcomeScreen(
    serverReachable: Boolean?,
    serverPingError: String?,
    backendModel: BackendModel,
    backendMode: BackendMode,
    onPickAr: () -> Unit,
    onPick3D: () -> Unit,
    onChangeUrl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E1419)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                "Welcome to BAMM AR",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .background(Color(0xFF1A1F26), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                val (dotColor, label) = when (serverReachable) {
                    null -> Color(0xFF888888) to "Checking server…"
                    true -> Color(0xFF4CAF50) to "Server connected"
                    false -> Color(0xFFE53935) to "Server unreachable"
                }
                Box(
                    Modifier
                        .size(10.dp)
                        .background(dotColor, CircleShape),
                )
                Text(label, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModelModeChip(text = backendModel.name, kind = ChipKind.Model)
                ModelModeChip(
                    text = if (backendMode == BackendMode.LOCAL) "Local" else "Hosted",
                    kind = if (backendMode == BackendMode.LOCAL) ChipKind.Local else ChipKind.Hosted,
                )
            }
            if (serverReachable == false && !serverPingError.isNullOrBlank()) {
                Text(
                    serverPingError,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFE57373),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .background(Color(0xFF2A1A1A), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Button(
                onClick = onChangeUrl,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2C3340),
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) { Text("Change backend", style = MaterialTheme.typography.bodySmall) }

            Button(
                onClick = onPickAr,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF1976D2),
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 16.dp),
            ) {
                Text(
                    "Enter AR Mode",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Button(
                onClick = onPick3D,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF6A4C9A),
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 16.dp),
            ) {
                Text(
                    "Enter 3D Studio",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

internal enum class ChipKind { Model, Local, Hosted }

@Composable
internal fun ModelModeChip(text: String, kind: ChipKind) {
    val (bg, fg) = when (kind) {
        ChipKind.Model -> Color(0xFF2E4A2A) to Color(0xFFCDEBC1)
        ChipKind.Local -> Color(0xFF1F3A52) to Color(0xFFB7D7F2)
        ChipKind.Hosted -> Color(0xFF3A2A52) to Color(0xFFD9C3F4)
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier
            .background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
