package com.isro.itantra.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isro.itantra.TransceiverUiState
import com.isro.itantra.codec.EmergencyPhrasebook
import com.isro.itantra.codec.LanguageRegistry
import com.isro.itantra.codec.LanguageSpec
import com.isro.itantra.transport.TransportMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WalkieTalkieScreen(
    state: TransceiverUiState,
    onSelectSrcLang: (LanguageSpec) -> Unit,
    onSelectTargetLang: (LanguageSpec) -> Unit,
    onSelectTransport: (TransportMode) -> Unit,
    onUpdateSimParams: (Int, Float) -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onStartTalk: () -> Unit,
    onStopTalk: () -> Unit,
    onSendEmergency: (Int) -> Unit,
    onStartServer: () -> Unit,
    onConnectPeer: (String) -> Unit
) {
    var showEmergencySheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("iTantra Offline Transceiver", fontWeight = FontWeight.Bold)
                        Text(
                            text = "${state.linkState.name} • ${state.linkStatusDetail}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                EvaluationDashboard(
                    telemetry = state.telemetry,
                    sttBackend = state.sttBackend
                )
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Languages (10 Indian + English)", fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LanguageDropdown(
                                label = "TX Speech",
                                selected = state.srcLang,
                                onSelected = onSelectSrcLang,
                                modifier = Modifier.weight(1f)
                            )
                            LanguageDropdown(
                                label = "RX Synthesis",
                                selected = state.targetLang,
                                onSelected = onSelectTargetLang,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Offline Link Layer", fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            TransportMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.transportMode == mode,
                                    onClick = { onSelectTransport(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        if (state.transportMode == TransportMode.LOSSY_SIM) {
                            Text(
                                text = "Bitrate: ${state.simBitrateBps} bps | Drop Rate: ${(state.simDropRate * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(300, 600, 1200, 2400).forEach { bps ->
                                    FilterChip(
                                        selected = state.simBitrateBps == bps,
                                        onClick = { onUpdateSimParams(bps, state.simDropRate) },
                                        label = { Text("$bps") }
                                    )
                                }
                            }
                            Slider(
                                value = state.simDropRate,
                                onValueChange = { onUpdateSimParams(state.simBitrateBps, it) },
                                valueRange = 0f..0.40f
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onStartServer) {
                                    Text("Listen (Server)")
                                }
                                if (state.pairedBtDevices.isNotEmpty()) {
                                    val firstAddr = state.pairedBtDevices.first().second
                                    OutlinedButton(onClick = { onConnectPeer(firstAddr) }) {
                                        Text("Connect ${state.pairedBtDevices.first().first}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Hands-Free Silero VAD")
                            Switch(
                                checked = state.handsFreeVad,
                                onCheckedChange = onToggleHandsFree
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { state.micLevel },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { if (state.isRecording) onStopTalk() else onStartTalk() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.isRecording) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            ) {
                                Icon(
                                    imageVector = if (state.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = null
                                )
                                Text(
                                    text = if (state.isRecording) " Stop & Transmit" else " Push-to-Talk"
                                )
                            }

                            Button(
                                onClick = { showEmergencySheet = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary
                                )
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null)
                                Text(" SOS (2B)")
                            }
                        }
                    }
                }
            }

            item {
                Text("Packet & Transcript Stream", fontWeight = FontWeight.SemiBold)
            }

            items(state.logEntries) { entry ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (entry.isEmergency) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "${entry.direction} [${entry.langCode.uppercase()}] • ${entry.wireBytes} B wire",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = entry.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    if (showEmergencySheet) {
        ModalBottomSheet(onDismissRequest = { showEmergencySheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "32 Language-Neutral 2-Byte Distress IDs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items((1..32).toList()) { pid ->
                        val preview = EmergencyPhrasebook.decode(pid, state.srcLang.langId)
                        OutlinedButton(
                            onClick = {
                                onSendEmergency(pid)
                                showEmergencySheet = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("#$pid • $preview")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageDropdown(
    label: String,
    selected: LanguageSpec,
    onSelected: (LanguageSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            val tag = if (selected.bundledDefault) "Core" else "Pack"
            Text("${selected.name} ($tag)")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LanguageRegistry.ALL.forEach { lang ->
                DropdownMenuItem(
                    text = { Text("${lang.name} (${lang.code}) ${if (lang.bundledDefault) "[Bundled]" else "[Swappable]"}") },
                    onClick = {
                        onSelected(lang)
                        expanded = false
                    }
                )
            }
        }
    }
}
