package com.example.arcoredemo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.arcoredemo.bamm.BackendMode
import com.example.arcoredemo.bamm.BackendModel
import com.example.arcoredemo.bamm.BackendUrlStore
import com.example.arcoredemo.bamm.BammClient
import com.example.arcoredemo.bamm.HostedBammClient
import com.example.arcoredemo.bamm.PingResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendUrlDialog(
    initialModel: BackendModel,
    initialMode: BackendMode,
    initialUrl: String,
    onDismiss: () -> Unit,
    onSave: (BackendModel, BackendMode, String) -> Unit,
) {
    val context = LocalContext.current
    var model by remember { mutableStateOf(initialModel) }
    var mode by remember { mutableStateOf(initialMode) }
    var input by remember(model, mode) {
        mutableStateOf(
            if (model == initialModel && mode == initialMode) initialUrl
            else BackendUrlStore.getCurrent(context, model, mode),
        )
    }
    val canSave = BackendUrlStore.normalize(input) != null
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val recents = remember(model, mode) { BackendUrlStore.getRecents(context, model, mode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backend") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val opts = listOf(BackendModel.MMM, BackendModel.BAMM)
                    opts.forEachIndexed { i, opt ->
                        SegmentedButton(
                            selected = model == opt,
                            onClick = { model = opt; testStatus = null },
                            shape = SegmentedButtonDefaults.itemShape(i, opts.size),
                        ) { Text(opt.name) }
                    }
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val opts = listOf(BackendMode.LOCAL, BackendMode.HOSTED)
                    opts.forEachIndexed { i, opt ->
                        SegmentedButton(
                            selected = mode == opt,
                            onClick = { mode = opt; testStatus = null },
                            shape = SegmentedButtonDefaults.itemShape(i, opts.size),
                        ) {
                            Text(if (opt == BackendMode.LOCAL) "Local" else "Hosted")
                        }
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        testStatus = null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        enabled = canSave && !testing,
                        onClick = {
                            val url = BackendUrlStore.normalize(input) ?: return@TextButton
                            testing = true
                            testStatus = "Testing…"
                            scope.launch {
                                val result = when (mode) {
                                    BackendMode.LOCAL -> BammClient(url).pingDetailed()
                                    BackendMode.HOSTED -> HostedBammClient(url).pingDetailed()
                                }
                                testOk = result is PingResult.Ok
                                testStatus = when (result) {
                                    is PingResult.Ok -> "OK"
                                    is PingResult.Failed -> result.reason
                                }
                                testing = false
                            }
                        },
                    ) { Text("Test") }
                    testStatus?.let { status ->
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                testing -> MaterialTheme.colorScheme.onSurfaceVariant
                                testOk -> Color(0xFF2E7D32)
                                else -> Color(0xFFC62828)
                            },
                            modifier = Modifier
                                .background(
                                    color = (if (testOk) Color(0xFFE8F5E9) else Color(0xFFFFEBEE))
                                        .copy(alpha = if (testing) 0.4f else 1f),
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (recents.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(recents.size) { i ->
                            val url = recents[i]
                            AssistChip(
                                onClick = { input = url; testStatus = null },
                                label = { Text(url) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    BackendUrlStore.normalize(input)?.let { onSave(model, mode, it) }
                },
                enabled = canSave,
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
