package com.isro.itantra.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isro.itantra.TelemetryMetrics

/**
 * Live Evaluation HUD displaying:
 *   - Real-time WER / CER (40% Accuracy)
 *   - Compressed payload bytes vs. raw 16kHz PCM & reduction ratio
 *   - End-to-end latency breakdown in ms (20% Latency)
 *   - ARQ packet-loss recovery rate (Link Reliability)
 */
@Composable
fun EvaluationDashboard(
    telemetry: TelemetryMetrics,
    sttBackend: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Live Evaluation Telemetry ($sttBackend)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    title = "WER / CER",
                    value = "${"%.2f".format(telemetry.wer)} / ${"%.2f".format(telemetry.cer)}",
                    subtitle = "Accuracy HUD",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Wire vs PCM",
                    value = "${telemetry.wireFrameBytes} B",
                    subtitle = "${"%.0f".format(telemetry.compressionRatio)}x (${telemetry.rawPcmBytes} B PCM)",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    title = "E2E Latency",
                    value = "${telemetry.totalLatencyMs} ms",
                    subtitle = "VAD ${telemetry.vadMs} | STT ${telemetry.sttMs} | ARQ ${telemetry.linkArqMs} | TTS ${telemetry.ttsMs}",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "ARQ Recovery",
                    value = "${"%.1f".format(telemetry.recoveryRatePct)}%",
                    subtitle = "Drops ${telemetry.simulatedDrops} | Retries ${telemetry.totalRetries}",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            val recoveryFraction = (telemetry.recoveryRatePct / 100f).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { recoveryFraction },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelSmall)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
