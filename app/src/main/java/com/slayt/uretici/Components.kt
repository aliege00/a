package com.slayt.uretici

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Basıldığında yumuşakça küçülen ölçek değeri. */
@Composable
fun rememberPressedScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.96f): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return scale
}

@Composable
fun ScreenHeader(modifier: Modifier = Modifier) {
    val ambient = LocalAmbient.current
    val primary = MaterialTheme.colorScheme.primary
    val titleBrush = Brush.horizontalGradient(
        listOf(
            MaterialTheme.colorScheme.onBackground,
            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f),
            primary,
        )
    )
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(
                    brush = titleBrush,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                ),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.screen_subtitle),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 13.sp,
                letterSpacing = 0.1.sp,
            )
        }
        Spacer(Modifier.size(12.dp))
        Box(
            modifier = Modifier
                .size(42.dp)
                .shadow(12.dp, CircleShape, clip = false, ambientColor = primary.copy(alpha = 0.55f), spotColor = primary.copy(alpha = 0.35f))
                .background(
                    Brush.radialGradient(listOf(ambient.glowB, primary)),
                    CircleShape,
                )
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(R.string.tab_presentation, R.string.tab_chat, R.string.tab_live, R.string.tab_settings)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val shape = PillShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 4.dp)
            .shadow(12.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.3f))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceVariant,
                    )
                ),
                shape,
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f),
                    )
                ),
                shape,
            )
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { index, label ->
            val active = selected == index
            val bg by animateColorAsState(
                targetValue = if (active) primary else Color.Transparent,
                animationSpec = tween(260),
                label = "tabBg",
            )
            val fg by animateColorAsState(
                targetValue = if (active) onPrimary else onSurface.copy(alpha = 0.65f),
                animationSpec = tween(260),
                label = "tabFg",
            )
            val scale by animateFloatAsState(
                targetValue = if (active) 1f else 0.95f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "tabScale",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(shape)
                    .background(bg, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(label),
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val ambient = LocalAmbient.current
    val shape = RoundedCornerShape(26.dp)
    val primary = MaterialTheme.colorScheme.primary
    val onBackground = MaterialTheme.colorScheme.onBackground
    val borderBrush = Brush.linearGradient(
        listOf(
            onBackground.copy(alpha = if (ambient.light) 0.10f else 0.18f),
            primary.copy(alpha = if (ambient.light) 0.22f else 0.30f),
            onBackground.copy(alpha = 0.05f),
        )
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = primary.copy(alpha = if (ambient.light) 0.12f else 0.25f),
                spotColor = Color.Black.copy(alpha = if (ambient.light) 0.08f else 0.40f),
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ambient.cardTop, ambient.cardBottom)), shape)
            .border(1.dp, borderBrush, shape)
            .padding(18.dp),
    ) {
        content()
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val ambient = LocalAmbient.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressedScale(interaction, pressedScale = 0.975f)
    val shape = PillShape
    val glow by animateFloatAsState(
        targetValue = if (enabled && !active) 1f else 0f,
        animationSpec = tween(350),
        label = "primaryGlow",
    )
    val brush: Brush = when {
        enabled && !active -> Brush.horizontalGradient(ambient.accentGradient)
        active -> Brush.horizontalGradient(
            listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface)
        )
        else -> Brush.horizontalGradient(
            listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
        )
    }
    val textColor = when {
        active -> onSurface
        enabled -> onPrimary
        else -> onSurface.copy(alpha = 0.4f)
    }
    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interaction,
            shape = shape,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = onPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = onSurface.copy(alpha = 0.4f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .shadow(
                    elevation = (18f * glow).dp,
                    shape = shape,
                    clip = false,
                    ambientColor = primary.copy(alpha = 0.55f * glow),
                    spotColor = primary.copy(alpha = 0.4f * glow),
                )
                .background(brush, shape)
                .then(
                    if (active) Modifier.border(1.dp, primary.copy(alpha = 0.45f), shape) else Modifier
                ),
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            )
        }
    }
}

/**
 * Ortak pill buton. Varsayılanı çerçeveli; [filled] dolgulu, [selected] seçili, [active] süren işlem.
 * Seçili buton tıklanmaz (zaten etkin seçenek).
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    selected: Boolean = false,
    active: Boolean = false,
) {
    val ambient = LocalAmbient.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onBackground = MaterialTheme.colorScheme.onBackground
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressedScale(interaction)
    val solid = filled || selected
    val container by animateColorAsState(
        targetValue = when {
            selected -> primary
            filled -> if (active) surface else ambient.accentGradient.first()
            else -> Color.Transparent
        },
        animationSpec = tween(240),
        label = "pillContainer",
    )
    val content by animateColorAsState(
        targetValue = when {
            selected || (filled && !active) -> onPrimary
            filled && active -> onSurface
            enabled -> onBackground
            else -> onBackground.copy(alpha = 0.4f)
        },
        animationSpec = tween(240),
        label = "pillContent",
    )
    val borderColor by animateColorAsState(
        targetValue = onBackground.copy(alpha = if (enabled) 0.25f else 0.12f),
        animationSpec = tween(240),
        label = "pillBorder",
    )
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !selected,
        interactionSource = interaction,
        shape = PillShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container,
            disabledContentColor = content,
        ),
        border = if (solid) null else BorderStroke(1.dp, borderColor),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (solid && enabled) {
                    Modifier.shadow(
                        elevation = 10.dp,
                        shape = PillShape,
                        clip = false,
                        ambientColor = primary.copy(alpha = 0.4f),
                        spotColor = primary.copy(alpha = 0.3f),
                    )
                } else Modifier
            ),
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = if (solid) FontWeight.SemiBold else FontWeight.Medium)
    }
}

/** Küçük pill etiket (ör. "Önerilen", "Seçili"). */
@Composable
fun PillBadge(text: String, modifier: Modifier = Modifier, highlighted: Boolean = true) {
    val ambient = LocalAmbient.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onBackground = MaterialTheme.colorScheme.onBackground
    Text(
        text = text,
        color = if (highlighted) onPrimary else onBackground,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .then(
                if (highlighted) {
                    Modifier.shadow(8.dp, PillShape, clip = false, ambientColor = primary.copy(alpha = 0.45f), spotColor = primary.copy(alpha = 0.3f))
                } else Modifier
            )
            .background(
                if (highlighted) {
                    Brush.horizontalGradient(ambient.accentGradient)
                } else {
                    Brush.horizontalGradient(
                        listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface)
                    )
                },
                PillShape,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f), fontSize = 13.sp)
        Text(text = value, color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Ölçüm kartındaki iki sütunlu küçük hücre. */
@Composable
fun MetricTile(label: String, value: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    val ambient = LocalAmbient.current
    val shape = RoundedCornerShape(16.dp)
    val onBackground = MaterialTheme.colorScheme.onBackground
    Column(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                    )
                ),
                shape,
            )
            .border(1.dp, onBackground.copy(alpha = if (ambient.light) 0.08f else 0.07f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(text = label, color = onBackground.copy(alpha = 0.55f), fontSize = 11.sp, lineHeight = 14.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            color = if (emphasized) MaterialTheme.colorScheme.primary else onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
        )
    }
}

@Composable
fun SlidePreviewView(slide: FittedSlide, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(20.dp)
    val borderBrush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.20f),
            primary.copy(alpha = 0.35f),
            Color.White.copy(alpha = 0.08f),
        )
    )
    val density = LocalDensity.current
    // Animasyon ajanı açıksa geçiş ve öğe animasyonları önizlemede oynatılır.
    val motionKey = listOf(slide.number, slide.title, slide.transition, slide.animations)
    val hasMotion = slide.transition != SlideTransition.NONE || slide.animations.isNotEmpty()
    val totalMs = remember(motionKey) {
        minOf(
            AnimationAgent.MAX_SLIDE_MS.toFloat(),
            maxOf(
                if (slide.transition != SlideTransition.NONE) TRANSITION_MS else 0f,
                (slide.animations.maxOfOrNull { it.delayMs + it.durationMs } ?: 0).toFloat(),
            ),
        ).coerceAtLeast(1f)
    }
    val progress = remember(motionKey) { Animatable(0f) }
    LaunchedEffect(motionKey) {
        if (!hasMotion) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(totalMs.toInt(), easing = LinearEasing))
    }
    val elapsed = if (hasMotion) progress.value * totalMs else totalMs
    val transT = if (slide.transition == SlideTransition.NONE) 1f else easeOutCubic((elapsed / TRANSITION_MS).coerceIn(0f, 1f))
    val transitionAlpha = when (slide.transition) {
        SlideTransition.FADE, SlideTransition.PUSH, SlideTransition.WIPE, SlideTransition.ZOOM_SUBTLE -> transT
        SlideTransition.NONE -> 1f
    }
    val transitionDx = when (slide.transition) {
        SlideTransition.PUSH -> (1f - transT) * with(density) { 64.dp.toPx() }
        SlideTransition.WIPE -> (1f - transT) * with(density) { 24.dp.toPx() }
        else -> 0f
    }
    val transitionScale = if (slide.transition == SlideTransition.ZOOM_SUBTLE) 0.92f + 0.08f * transT else 1f
    val blockStates = if (!hasMotion) null else slide.blocks.mapIndexed { i, _ ->
        val target = AnimationAgent.targetOf(slide, i)
        val anim = if (target == null) null else slide.animations.firstOrNull { it.target == target }
        if (anim == null) {
            BlockAnimState()
        } else {
            val local = if (anim.durationMs <= 0) 1f else ((elapsed - anim.delayMs) / anim.durationMs).coerceIn(0f, 1f)
            val e = easeOutCubic(local)
            when (anim.preset) {
                AnimationPreset.APPEAR -> BlockAnimState(alpha = if (local > 0f) 1f else 0f)
                AnimationPreset.FADE_IN -> BlockAnimState(alpha = e)
                AnimationPreset.SLIDE_IN_LEFT -> BlockAnimState(alpha = e, dx = (1f - e) * -80f)
                AnimationPreset.SLIDE_IN_UP -> BlockAnimState(alpha = e, dy = (1f - e) * 48f)
                AnimationPreset.SCALE_IN -> BlockAnimState(alpha = e, scale = 0.82f + 0.18f * e)
            }
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(SlideStyle.WIDTH / SlideStyle.HEIGHT)
            .shadow(18.dp, shape, clip = false, ambientColor = primary.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
            .border(1.dp, borderBrush, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = transitionAlpha
                    translationX = transitionDx
                    scaleX = transitionScale
                    scaleY = transitionScale
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scale = size.width / SlideStyle.WIDTH
                SlideDraw.draw(drawContext.canvas.nativeCanvas, slide, scale, blockStates)
            }
        }
    }
}

private const val TRANSITION_MS = 450f

private fun easeOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x) * (1f - x)
}

@Composable
fun ChatBubble(message: ChatMessage, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val ambient = LocalAmbient.current
    var shown by remember(message.text, message.fromUser) { mutableStateOf(false) }
    LaunchedEffect(message.text, message.fromUser) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(320), label = "bubbleAlpha")
    val offset by animateFloatAsState(if (shown) 0f else 14f, tween(320), label = "bubbleOffset")
    val shape = if (message.fromUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                translationY = offset
            },
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Text(
            text = message.text,
            color = if (message.fromUser) onPrimary else onSurface,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .shadow(
                    elevation = if (message.fromUser) 10.dp else 4.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = primary.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.25f),
                )
                .background(
                    if (message.fromUser) {
                        Brush.linearGradient(ambient.accentGradient)
                    } else {
                        Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceVariant)
                        )
                    },
                    shape,
                )
                .then(
                    if (message.fromUser) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f), shape)
                )
                .padding(horizontal = 15.dp, vertical = 11.dp),
        )
    }
}

@Composable
fun StatusLine(state: PresentationUiState) {
    val active = state.phase == Phase.LOADING_MODEL ||
        state.phase == Phase.RESEARCHING ||
        state.phase == Phase.SUMMARIZING ||
        state.phase == Phase.DRAFTING ||
        state.phase == Phase.GENERATING_SLIDES
    val text: String
    val color: Color
    when (state.phase) {
        Phase.LOADING_MODEL -> { text = stringResource(R.string.status_loading); color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) }
        Phase.RESEARCHING -> { text = stringResource(R.string.status_researching); color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) }
        Phase.SUMMARIZING -> { text = stringResource(R.string.status_summarizing); color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) }
        Phase.DRAFTING -> { text = stringResource(R.string.status_drafting); color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) }
        Phase.GENERATING_SLIDES -> {
            text = stringResource(R.string.status_slides, state.slideCurrent, state.slideTotal)
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
        }
        Phase.CANCELLED -> { text = stringResource(R.string.status_cancelled); color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) }
        Phase.LOAD_FAILED -> { text = stringResource(R.string.status_load_failed); color = MaterialTheme.colorScheme.error }
        Phase.ERROR -> { text = stringResource(R.string.error_prefix, state.errorDetail ?: ""); color = MaterialTheme.colorScheme.error }
        else -> return
    }
    val pulse by rememberInfiniteTransition(label = "statusPulse").animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "statusPulseValue",
    )
    val fraction by animateFloatAsState(
        targetValue = if (state.slideTotal > 0) (state.slideCurrent.toFloat() / state.slideTotal).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(450),
        label = "statusFraction",
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            color = if (active && state.phase != Phase.ERROR && state.phase != Phase.LOAD_FAILED) {
                color.copy(alpha = color.alpha * (0.75f + 0.25f * pulse))
            } else color,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        )
        if (active) {
            Spacer(Modifier.height(8.dp))
            val determinate = state.phase == Phase.GENERATING_SLIDES && state.slideTotal > 0
            if (determinate) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(PillShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(PillShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                )
            }
        }
    }
}

@Composable
fun MetricLabel(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
}

@Composable
fun CardTitle(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
}

@Composable
fun VerticalGap(height: Int) {
    Spacer(Modifier.height(height.dp))
}
