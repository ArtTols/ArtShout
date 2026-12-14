// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ArtApps

package com.ArtApps.ArtShout

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val context = LocalContext.current
            val colors = when {
                Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive()) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

@Composable
private fun App() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("server", 0) }
    var host by remember { mutableStateOf(prefs.getString("host", "")!!) }
    var port by remember { mutableStateOf(prefs.getString("port", "8000")!!) }
    var password by remember { mutableStateOf(prefs.getString("password", "")!!) }
    var name by remember { mutableStateOf(prefs.getString("name", "ArtShout Live")!!) }
    var genre by remember { mutableStateOf(prefs.getString("genre", "Various")!!) }
    var bitrate by remember { mutableIntStateOf(prefs.getInt("bitrate", 128)) }
    var public by remember { mutableStateOf(prefs.getBoolean("public", false)) }
    var mp3 by remember { mutableStateOf(prefs.getBoolean("mp3", true)) }
    val state by StreamService.state.collectAsState()
    val idle = state.status == Status.IDLE
    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65534 }

    fun start() {
        prefs.edit().putString("host", host.trim()).putString("port", port)
            .putString("password", password).putString("name", name).putString("genre", genre)
            .putInt("bitrate", bitrate).putBoolean("public", public).putBoolean("mp3", mp3).apply()
        context.startForegroundService(Intent(context, StreamService::class.java)
            .putExtra("host", host.trim()).putExtra("port", portNumber!!)
            .putExtra("password", password).putExtra("name", name).putExtra("genre", genre)
            .putExtra("bitrate", bitrate).putExtra("public", public).putExtra("mp3", mp3))
    }

    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        if (!denied) start()
    }

    @Composable
    fun field(label: String, value: String, set: (String) -> Unit,
              type: KeyboardType = KeyboardType.Text, hidden: Boolean = false) =
        OutlinedTextField(value, set, Modifier.fillMaxWidth(), enabled = idle, singleLine = true,
            label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = type),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None)

    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("ArtShout", style = MaterialTheme.typography.displaySmallEmphasized)

        Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (state.status) {
                    Status.IDLE -> "Off air"
                    Status.CONNECTING -> "Connecting"
                    Status.LIVE -> "On air"
                }, style = MaterialTheme.typography.headlineMediumEmphasized)
                if (state.status == Status.CONNECTING) LoadingIndicator()
                else LinearWavyProgressIndicator(progress = { state.level }, modifier = Modifier.fillMaxWidth())
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (denied) Text("Allow microphone access in Android settings to go live.",
                    color = MaterialTheme.colorScheme.error)
            }
        }

        Button(
            onClick = {
                if (idle) ask.launch(if (Build.VERSION.SDK_INT >= 33)
                    arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
                    else arrayOf(Manifest.permission.RECORD_AUDIO))
                else context.startService(Intent(context, StreamService::class.java).setAction("stop"))
            },
            shapes = ButtonDefaults.shapes(),
            enabled = !idle || (host.isNotBlank() && portNumber != null && password.isNotEmpty()),
            modifier = Modifier.fillMaxWidth().height(80.dp),
        ) { Text(if (idle) "Go live" else "Stop", style = MaterialTheme.typography.titleLarge) }

        field("Server address", host, { host = it }, KeyboardType.Uri)
        field("Server port (source uses port + 1)", port, { port = it }, KeyboardType.Number)
        field("Source password", password, { password = it }, KeyboardType.Password, hidden = true)
        field("Station name", name, { name = it })
        field("Genre", genre, { genre = it })

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (mp3) "Format: MP3" else "Format: AAC (turn on for MP3)", Modifier.weight(1f))
            Switch(mp3, { mp3 = it }, enabled = idle)
        }
        Text("Bitrate in kbps (mono)")
        val rates = listOf(64, 96, 128)
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            rates.forEachIndexed { i, rate ->
                ToggleButton(
                    checked = bitrate == rate, onCheckedChange = { bitrate = rate }, enabled = idle,
                    modifier = Modifier.weight(1f),
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        rates.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                ) { Text("$rate") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("List in public directory", Modifier.weight(1f))
            Switch(public, { public = it }, enabled = idle)
        }
    }
}
