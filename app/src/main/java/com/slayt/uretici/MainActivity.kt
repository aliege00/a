package com.slayt.uretici

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettingsStore.init(applicationContext)
        setContent {
            val settings by AppSettingsStore.settings.collectAsState()
            SlaytTheme(settings) {
                val vm: PresentationViewModel = viewModel()
                AppScreen(vm)
            }
        }
    }
}

@Composable
private fun AppScreen(vm: PresentationViewModel) {
    val state by vm.state.collectAsState()
    if (state.editorOpen) {
        EditorScreen(vm, Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenHeader()
        TabBar(selected = tab, onSelect = { tab = it })
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 }) togetherWith fadeOut(tween(150))
            },
            label = "tab",
            modifier = Modifier.weight(1f),
        ) { current ->
            when (current) {
                0 -> PresentationTab(vm, Modifier.fillMaxSize())
                1 -> ChatTab(vm, Modifier.fillMaxSize())
                2 -> LiveTab(vm, Modifier.fillMaxSize())
                else -> SettingsTab(vm, Modifier.fillMaxSize())
            }
        }
    }
}
