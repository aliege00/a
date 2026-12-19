package com.slayt.uretici

import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Canlı sistem izleme sayfası: durum, canlı akış, araştırma, ölçüm ve cihaz bilgileri. */
@Composable
fun LiveTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val settings by AppSettingsStore.settings.collectAsState()
    val context = LocalContext.current
    var memory by remember { mutableStateOf(DeviceHealth.memory(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshHealth()
            memory = DeviceHealth.memory(context)
            delay(1500)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LiveStatusCard(state, settings)
        ActivityCard(state)
        ResearchCard(state)
        MetricsCard(state)
        SystemCard(state, memory)
    }
}

@Composable
private fun LiveStatusCard(state: PresentationUiState, settings: AppSettings) {
    SectionCard {
        CardTitle(stringResource(R.string.live_status_title))
        VerticalGap(8)
        val active = state.phase == Phase.LOADING_MODEL ||
            state.phase == Phase.RESEARCHING ||
            state.phase == Phase.SUMMARIZING ||
            state.phase == Phase.DRAFTING ||
            state.phase == Phase.GENERATING_SLIDES
        val status = when (state.phase) {
            Phase.LOADING_MODEL -> stringResource(R.string.status_loading)
            Phase.RESEARCHING -> stringResource(R.string.status_researching)
            Phase.SUMMARIZING -> stringResource(R.string.status_summarizing)
            Phase.DRAFTING -> stringResource(R.string.status_drafting)
            Phase.GENERATING_SLIDES -> stringResource(R.string.status_slides, state.slideCurrent, state.slideTotal)
            Phase.DONE -> stringResource(R.string.live_status_done)
            Phase.CANCELLED -> stringResource(R.string.status_cancelled)
            Phase.LOAD_FAILED -> stringResource(R.string.status_load_failed)
            Phase.ERROR -> stringResource(R.string.error_prefix, state.errorDetail.orEmpty())
            Phase.IDLE -> stringResource(R.string.live_status_idle)
        }
        Text(
            text = status,
            color = if (state.phase == Phase.ERROR || state.phase == Phase.LOAD_FAILED) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onBackground
            },
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        )
        if (active) {
            VerticalGap(8)
            val determinate = state.phase == Phase.GENERATING_SLIDES && state.slideTotal > 0
            val fraction by animateFloatAsState(
                targetValue = if (state.slideTotal > 0) (state.slideCurrent.toFloat() / state.slideTotal).coerceIn(0f, 1f) else 0f,
                animationSpec = tween(450),
                label = "liveFraction",
            )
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
        VerticalGap(10)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = stringResource(R.string.live_model),
                value = if (state.modelLoaded) stringResource(R.string.live_yes) else stringResource(R.string.live_no),
                modifier = Modifier.weight(1f),
                emphasized = state.modelLoaded,
            )
            MetricTile(
                label = stringResource(R.string.live_internet),
                value = stringResource(if (settings.internetEnabled) R.string.live_yes else R.string.live_no),
                modifier = Modifier.weight(1f),
                emphasized = settings.internetEnabled,
            )
        }
    }
}

@Composable
private fun ActivityCard(state: PresentationUiState) {
    if (state.activity.isEmpty()) return
    val pulse = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.activity_title))
        VerticalGap(8)
        state.activity.forEach { entry ->
            val running = entry.status == ActivityStatus.RUNNING
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.text,
                        color = when (entry.status) {
                            ActivityStatus.WARN -> MaterialTheme.colorScheme.error
                            ActivityStatus.NOTE -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            ActivityStatus.RUNNING ->
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f + 0.4f * pulseAlpha)
                            ActivityStatus.DONE -> MaterialTheme.colorScheme.onBackground
                        },
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (running) FontWeight.Medium else FontWeight.Normal,
                    )
                    if (running && entry.kind == ActivityKind.SLIDE && state.liveOutput.isNotEmpty()) {
                        val partial = SlidePipeline.parsePartialSlide(state.liveOutput)
                        if (!partial.isEmpty) {
                            Spacer(Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                                MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                                            )
                                        ),
                                        RoundedCornerShape(16.dp),
                                    )
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = partial.title.ifEmpty { stringResource(R.string.live_title_waiting) },
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 19.sp,
                                )
                                partial.bullets.forEach { bullet ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "• $bullet",
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                                if (partial.highlight.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = partial.highlight,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }
                        }
                    }
                    if (running && (entry.kind == ActivityKind.RESEARCH || entry.kind == ActivityKind.OUTLINE) &&
                        state.liveOutput.isNotBlank()
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = SlidePipeline.truncate(state.liveOutput, 240),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResearchCard(state: PresentationUiState) {
    if (state.researchPlan.isEmpty() && state.researchSources.isEmpty() && state.researchImages.isEmpty()) return
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.research_title))
        if (state.researchPlan.isNotEmpty()) {
            VerticalGap(8)
            MetricLabel(stringResource(R.string.research_plan_title))
            VerticalGap(4)
            state.researchPlan.forEach { step ->
                Text(
                    text = "• $step",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
        if (state.researchSources.isNotEmpty()) {
            VerticalGap(10)
            MetricLabel(stringResource(R.string.research_sources_title, state.researchSources.size))
            VerticalGap(4)
            state.researchSources.forEach { source ->
                Text(
                    text = source.title,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = source.url,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }
        if (state.researchImages.isNotEmpty()) {
            VerticalGap(10)
            MetricLabel(stringResource(R.string.research_images_title, state.researchImages.size))
            VerticalGap(6)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.researchImages.forEach { path ->
                    val bitmap = remember(path) {
                        runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(112.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricsCard(state: PresentationUiState) {
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.metrics_title))
        VerticalGap(8)
        val m = state.metrics
        val thermal = state.thermal
        val batteryPercent = thermal?.batteryPercent
        val batteryText = when {
            batteryPercent == null -> stringResource(R.string.value_none)
            thermal?.charging == true -> stringResource(R.string.value_battery_charging, batteryPercent)
            else -> stringResource(R.string.value_battery, batteryPercent)
        }
        val tempC = thermal?.tempC
        val tempText = tempC?.let { stringResource(R.string.value_temp, it) } ?: stringResource(R.string.value_none)
        val items = listOf(
            stringResource(R.string.metric_load) to ms(m.loadMs),
            stringResource(R.string.metric_prompt) to ms(m.promptMs),
            stringResource(R.string.metric_first_token) to ms(m.firstTokenMs),
            stringResource(R.string.metric_total) to ms(m.totalMs),
            stringResource(R.string.metric_speed) to
                (m.tokensPerSec?.let { stringResource(R.string.value_speed, it) } ?: stringResource(R.string.value_none)),
            stringResource(R.string.metric_tokens) to (m.genTokens?.toString() ?: stringResource(R.string.value_none)),
            stringResource(R.string.metric_retries) to m.retries.toString(),
            stringResource(R.string.metric_fallbacks) to m.fallbacks.toString(),
            stringResource(R.string.metric_threads) to m.threads.toString(),
            stringResource(R.string.metric_battery) to batteryText,
            stringResource(R.string.metric_temperature) to tempText,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, value) ->
                        MetricTile(label = label, value = value, modifier = Modifier.weight(1f))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (tempC != null && tempC >= DeviceHealth.WARM_TEMP_C) {
            VerticalGap(8)
            Text(
                text = stringResource(R.string.thermal_warning),
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        if (thermal?.lowBattery == true) {
            VerticalGap(if (tempC != null && tempC >= DeviceHealth.WARM_TEMP_C) 4 else 8)
            Text(
                text = stringResource(R.string.battery_warning),
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun SystemCard(state: PresentationUiState, memory: LongArray?) {
    SectionCard {
        CardTitle(stringResource(R.string.live_system_title))
        VerticalGap(8)
        val d = state.device
        val thermal = state.thermal
        val tempC = thermal?.tempC
        val items = buildList {
            add(stringResource(R.string.hardware_device) to (d?.deviceName ?: stringResource(R.string.value_none)))
            add(stringResource(R.string.live_ram) to if (memory != null) {
                stringResource(R.string.live_ram_value, formatBytes(memory[0]), formatBytes(memory[1]))
            } else stringResource(R.string.value_none))
            add(stringResource(R.string.metric_threads) to state.metrics.threads.toString())
            add(stringResource(R.string.live_cores) to (d?.cores?.toString() ?: stringResource(R.string.value_none)))
            add(stringResource(R.string.metric_battery) to when {
                thermal?.batteryPercent == null -> stringResource(R.string.value_none)
                thermal.charging -> stringResource(R.string.value_battery_charging, thermal.batteryPercent)
                else -> stringResource(R.string.value_battery, thermal.batteryPercent)
            })
            add(stringResource(R.string.metric_temperature) to (tempC?.let { stringResource(R.string.value_temp, it) }
                ?: stringResource(R.string.value_none)))
            add(stringResource(R.string.live_backend) to state.backendName.ifBlank { stringResource(R.string.value_none) })
            add(stringResource(R.string.live_model) to (state.modelName ?: stringResource(R.string.value_none)))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, value) ->
                        MetricTile(label = label, value = value, modifier = Modifier.weight(1f))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ms(value: Long?): String =
    if (value == null) stringResource(R.string.value_none) else stringResource(R.string.value_ms, value)
