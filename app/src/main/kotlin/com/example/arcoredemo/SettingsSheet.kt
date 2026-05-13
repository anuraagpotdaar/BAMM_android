package com.example.arcoredemo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.arcoredemo.bamm.BackendMode
import com.example.arcoredemo.bamm.BackendModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    arMode: Boolean,
    onSetArMode: (Boolean) -> Unit,
    rigDisplayName: String,
    onCycleRig: () -> Unit,
    sceneDisplayName: String,
    onCycleScene: () -> Unit,
    backendModel: BackendModel,
    backendMode: BackendMode,
    onChangeUrl: () -> Unit,
    onOpenStageEditor: () -> Unit,
    onOpenAvatarEditor: () -> Unit,
    onReset: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("View mode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (arMode) "AR (camera passthrough)" else "3D (sci-fi stage)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AR", Modifier.padding(end = 6.dp))
                    Switch(checked = !arMode, onCheckedChange = { onSetArMode(!it) })
                    Text("3D", Modifier.padding(start = 6.dp))
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Avatar rig", style = MaterialTheme.typography.titleSmall)
                    Text(
                        rigDisplayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onCycleRig,
                    colors = ButtonDefaults.buttonColors(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Switch") }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Stage scene", style = MaterialTheme.typography.titleSmall)
                    Text(
                        sceneDisplayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onCycleScene,
                    enabled = !arMode,
                    colors = ButtonDefaults.buttonColors(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Switch") }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.padding(end = 12.dp)) {
                    Text("Backend", style = MaterialTheme.typography.titleSmall)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        ModelModeChip(text = backendModel.name, kind = ChipKind.Model)
                        ModelModeChip(
                            text = if (backendMode == BackendMode.LOCAL) "Local" else "Hosted",
                            kind = if (backendMode == BackendMode.LOCAL) ChipKind.Local
                            else ChipKind.Hosted,
                        )
                    }
                }
                Button(
                    onClick = onChangeUrl,
                    colors = ButtonDefaults.buttonColors(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Change") }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenStageEditor,
                    enabled = !arMode,
                    modifier = Modifier.weight(1f),
                ) { Text("Stage adjust") }
                Button(
                    onClick = onOpenAvatarEditor,
                    modifier = Modifier.weight(1f),
                ) { Text("Avatar adjust") }
            }

            Button(
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFC62828),
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) { Text("Reset session") }

        }
    }
}
