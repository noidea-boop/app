package dev.forge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private var running by mutableStateOf(false)
    private var logText by mutableStateOf("Run compiles Android/data/dev.forge/files/template\nFirst run downloads the toolchain; after that it's offline.\n")
    private var bound = false

    private val inbox = Messenger(Handler(Looper.getMainLooper()) { m ->
        val d = m.data
        when (m.what) {
            BuildService.MSG_LOG -> logText += d.getString("text") + "\n"
            BuildService.MSG_DONE -> {
                logText += if (d.getBoolean("ok")) "\nDONE: ${d.getString("text")}\n" else "\nFAILED\n${d.getString("text")}\n"
                finishRun()
            }
        }
        true
    })

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (!running) return
            Messenger(binder).send(Message.obtain(null, BuildService.MSG_RUN).apply { replyTo = inbox })
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (running) {
                logText += "\n!! build process died (almost certainly out of memory)\n"
                finishRun()
            }
        }
    }

    private fun startRun() {
        if (running) return
        running = true
        logText = ""
        bound = bindService(Intent(this, BuildService::class.java), conn, BIND_AUTO_CREATE)
    }

    private fun finishRun() {
        running = false
        if (bound) { bound = false; unbindService(conn) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Screen(running, logText, ::startRun) }
    }

    override fun onDestroy() {
        if (bound) { bound = false; unbindService(conn) }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Screen(running: Boolean, log: String, onRun: () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialExpressiveTheme(colorScheme = scheme) {
        Scaffold { pad ->
            Column(Modifier.padding(pad).padding(16.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRun, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text(if (running) "Building…" else "Run")
                    }
                    FilledTonalButton(
                        onClick = {
                            val cm = ctx.getSystemService(ClipboardManager::class.java)
                            cm.setPrimaryClip(ClipData.newPlainText("build log", log))
                        },
                        enabled = log.isNotEmpty(),
                    ) { Text("Copy log") }
                }
                if (running) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp))
                Text(
                    log,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 16.dp),
                )
            }
        }
    }
}
