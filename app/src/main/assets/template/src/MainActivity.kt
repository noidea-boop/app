package com.example.hello

import android.os.Bundle
import forge.support.ForgeActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class MainActivity : ForgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        setContent { App() }
    }
}

// Apps compiled by Forge have no resources.arsc. On some devices parts of the dynamic palette then
// resolve to fully transparent, which makes text and buttons invisible. Use dynamic colours only when sane.
@Composable
private fun appColors(): ColorScheme {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val dynamic = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    val usable = dynamic.primary.alpha > 0f && dynamic.onPrimary.alpha > 0f && dynamic.onSurface.alpha > 0f
    return when {
        usable -> dynamic
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun App() {
    MaterialExpressiveTheme(colorScheme = appColors()) {
        Surface(Modifier.fillMaxSize()) {
            var taps by remember { mutableIntStateOf(0) }
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Compiled on this phone", style = MaterialTheme.typography.headlineMedium)
                LoadingIndicator()
                Text("$taps taps", style = MaterialTheme.typography.displaySmall)
                Button(onClick = { taps++ }) { Text("Tap") }
            }
        }
    }
}
