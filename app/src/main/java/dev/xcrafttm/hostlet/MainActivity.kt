package dev.xcrafttm.hostlet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.spike.SpikeScreen
import dev.xcrafttm.hostlet.ui.theme.HostletTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HostletTheme { SpikeScreen() } }
    }
}
