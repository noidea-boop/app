package com.example.hello

import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleEventObserver

// DIAGNOSTIC TEMPLATE: the status box at the top is a plain Android TextView (no Compose).
// Everything below it is Compose, tested in layers. Screenshot the whole screen.
class MainActivity : ComponentActivity() {
    private lateinit var status: TextView

    private fun note(msg: String) {
        runOnUiThread { status.append(msg + "\n") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(32, 32, 32))
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setPadding(24, 64, 24, 24)
            text = "view system: OK (sdk ${Build.VERSION.SDK_INT})\n"
        }
        lifecycle.addObserver(LifecycleEventObserver { _, e -> note("lifecycle: $e") })

        val compose = ComposeView(this).apply { setContent { Hello(::note) } }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(compose, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        note("setContentView done")
    }
}

private fun hex(c: ComposeColor) = "#%08X".format(c.toArgb())

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Hello(note: (String) -> Unit) {
    DisposableEffect(Unit) {
        note("compose: composition applied")
        onDispose { }
    }
    LaunchedEffect(Unit) { note("compose: coroutine + frame clock OK") }

    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val dyn = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    var taps by remember { mutableIntStateOf(0) }
    val white = TextStyle(color = ComposeColor.White)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(ComposeColor(0xFF0B3D2E)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText("dark=$dark  dynamic scheme:", style = white)
        BasicText("primary=${hex(dyn.primary)}", style = white)
        BasicText("surface=${hex(dyn.surface)}  onSurface=${hex(dyn.onSurface)}", style = white)

        BasicText("A: plain MaterialTheme + static darkColorScheme()", style = white)
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("A: Material3 Text")
                    Button(onClick = { taps++ }) { Text("A: Button $taps") }
                }
            }
        }

        BasicText("B: expressive + dynamic scheme, EXPLICIT colours", style = white)
        MaterialExpressiveTheme(colorScheme = dyn) {
            Column(Modifier.background(ComposeColor.DarkGray).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("B: Text, explicit white", color = ComposeColor.White)
                Button(
                    onClick = { taps++ },
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor.Red, contentColor = ComposeColor.White),
                ) { Text("B: Button $taps") }
            }
        }

        BasicText("C: expressive + dynamic scheme, default colours", style = white)
        MaterialExpressiveTheme(colorScheme = dyn) {
            Surface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("C: Material3 Text")
                    Button(onClick = { taps++ }) { Text("C: Button $taps") }
                }
            }
        }
    }
}
