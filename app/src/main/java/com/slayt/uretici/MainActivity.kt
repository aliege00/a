package com.slayt.uretici

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/** Arka planda yavaşça nefes alan yumuşak renk ışımaları. */
@Composable
private fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val ambient = LocalAmbient.current
    val background = MaterialTheme.colorScheme.background
    val drift by rememberInfiniteTransition(label = "ambient").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Canvas(modifier = modifier) {
        drawRect(color = background)
        val radiusA = size.width * 0.95f
        val centerA = Offset(size.width * (0.95f - drift * 0.10f), size.height * (0.04f + drift * 0.04f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ambient.glowA, Color.Transparent),
                center = centerA,
                radius = radiusA,
            ),
            radius = radiusA,
            center = centerA,
        )
        val radiusB = size.width * 1.0f
        val centerB = Offset(size.width * (0.05f + drift * 0.10f), size.height * (0.96f - drift * 0.06f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ambient.glowB, Color.Transparent),
                center = centerB,
                radius = radiusB,
            ),
            radius = radiusB,
            center = centerB,
        )
    }
}

@Composable
private fun AppScreen(vm: PresentationViewModel) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientBackdrop(Modifier.fillMaxSize())
        AnimatedContent(
            targetState = state.editorOpen,
            transitionSpec = {
                (fadeIn(tween(280)) + scaleIn(tween(300), initialScale = 0.97f)) togetherWith
                    (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.98f))
            },
            label = "editor",
            modifier = Modifier.fillMaxSize(),
        ) { editorOpen ->
            if (editorOpen) {
                EditorScreen(vm, Modifier.fillMaxSize())
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    ScreenHeader()
                    TabBar(selected = tab, onSelect = { tab = it })
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val forward = targetState > initialState
                            (fadeIn(tween(260)) + scaleIn(tween(280), initialScale = 0.97f)) togetherWith
                                (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.98f))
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
        }
    }
}
