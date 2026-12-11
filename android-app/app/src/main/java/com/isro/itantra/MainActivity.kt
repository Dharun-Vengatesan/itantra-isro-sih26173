package com.isro.itantra

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.isro.itantra.ui.WalkieTalkieScreen

class MainActivity : ComponentActivity() {

    private val viewModel: TransceiverViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions recorded; offline audio/BT features enabled as granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestTransceiverPermissions()

        setContent {
            MaterialTheme {
                val state by viewModel.uiState.collectAsState()
                WalkieTalkieScreen(
                    state = state,
                    onSelectSrcLang = viewModel::selectSourceLanguage,
                    onSelectTargetLang = viewModel::selectTargetLanguage,
                    onSelectTransport = viewModel::selectTransport,
                    onUpdateSimParams = viewModel::updateSimParams,
                    onToggleHandsFree = viewModel::toggleHandsFreeVad,
                    onStartTalk = viewModel::startTalk,
                    onStopTalk = viewModel::stopTalk,
                    onSendEmergency = viewModel::sendEmergencyPhrase,
                    onStartServer = viewModel::startTransportServer,
                    onConnectPeer = viewModel::connectTransportPeer
                )
            }
        }
    }

    private fun requestTransceiverPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
