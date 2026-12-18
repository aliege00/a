package com.slayt.uretici

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun PresentationTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val chat by vm.chat.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::selectModel)
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(vm::exportPdf)
    }
    val pptxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.presentationml.presentation")
    ) { uri ->
        uri?.let(vm::exportPptx)
    }
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val askNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ModelSection(
            state = state,
            vm = vm,
            chatRunning = chat.running,
            onPick = { picker.launch(arrayOf("*/*")) },
            onDownload = { id ->
                askNotifications()
                vm.downloadModel(id)
            },
        )
        if (!state.running && state.resume?.resumable == true) {
            ResumeCard(state, vm, chat.running)
        }
        InputField(state, vm)
        PrimaryButton(
            text = stringResource(if (state.running) R.string.stop else R.string.run),
            onClick = {
                if (state.running) {
                    vm.cancel()
                } else {
                    askNotifications()
                    vm.run()
                }
            },
            enabled = (state.modelUri != null && !chat.running && state.download == null && state.regeneratingIndex == null) || state.running,
            active = state.running,
            modifier = Modifier.fillMaxWidth(),
        )
        StatusLine(state)
        ActivityCard(state)
        MetricsCard(state)
        PreviewCard(state, vm, pdfLauncher::launch, pptxLauncher::launch)
    }
}

@Composable
private fun ResumeCard(state: PresentationUiState, vm: PresentationViewModel, chatRunning: Boolean) {
    val cp = state.resume ?: return
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.resume_title))
        VerticalGap(6)
        Text(
            text = stringResource(R.string.resume_info, cp.outline.title, cp.slides.size, cp.outline.items.size),
            color = SlaytWhite.copy(alpha = 0.75f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        VerticalGap(10)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PillButton(
                text = stringResource(R.string.resume_continue),
                onClick = vm::resume,
                enabled = state.modelUri != null && !chatRunning && state.download == null,
                filled = true,
            )
            PillButton(
                text = stringResource(R.string.resume_discard),
                onClick = vm::discardResume,
                enabled = !chatRunning && state.download == null,
            )
        }
        if (state.modelUri == null) {
            VerticalGap(6)
            Text(stringResource(R.string.resume_need_model), color = SlaytError, fontSize = 12.sp)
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
            val dot = when (entry.status) {
                ActivityStatus.RUNNING -> SlaytBlue.copy(alpha = pulseAlpha)
                ActivityStatus.DONE -> SlaytWhite.copy(alpha = 0.8f)
                ActivityStatus.NOTE -> SlaytWhite.copy(alpha = 0.4f)
                ActivityStatus.WARN -> SlaytError
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .background(dot, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.text,
                        color = if (entry.status == ActivityStatus.WARN) SlaytError
                        else if (entry.status == ActivityStatus.NOTE) SlaytWhite.copy(alpha = 0.6f)
                        else SlaytWhite,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                    if (running && entry.kind == ActivityKind.SLIDE && state.liveOutput.isNotEmpty()) {
                        val partial = SlidePipeline.parsePartialSlide(state.liveOutput)
                        if (!partial.isEmpty) {
                            Spacer(Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SlaytNavy, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = partial.title.ifEmpty { stringResource(R.string.live_title_waiting) },
                                    color = SlaytWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 19.sp,
                                )
                                partial.bullets.forEach { bullet ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "• $bullet",
                                        color = SlaytWhite.copy(alpha = 0.85f),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                                if (partial.highlight.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = partial.highlight,
                                        color = SlaytBlue,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InputField(state: PresentationUiState, vm: PresentationViewModel) {
    OutlinedTextField(
        value = state.input,
        onValueChange = vm::onInputChange,
        label = { Text(stringResource(R.string.input_label)) },
        enabled = !state.running,
        minLines = 3,
        maxLines = 8,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MetricsCard(state: PresentationUiState) {
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.metrics_title))
        VerticalGap(8)
        val m = state.metrics
        MetricRow(stringResource(R.string.metric_load), ms(m.loadMs))
        MetricRow(stringResource(R.string.metric_prompt), ms(m.promptMs))
        MetricRow(stringResource(R.string.metric_first_token), ms(m.firstTokenMs))
        MetricRow(stringResource(R.string.metric_total), ms(m.totalMs))
        MetricRow(
            stringResource(R.string.metric_speed),
            m.tokensPerSec?.let { stringResource(R.string.value_speed, it) } ?: stringResource(R.string.value_none),
        )
        MetricRow(
            stringResource(R.string.metric_tokens),
            m.genTokens?.toString() ?: stringResource(R.string.value_none),
        )
        MetricRow(stringResource(R.string.metric_retries), m.retries.toString())
        MetricRow(stringResource(R.string.metric_fallbacks), m.fallbacks.toString())
        MetricRow(stringResource(R.string.metric_threads), m.threads.toString())
        val thermal = state.thermal
        val batteryPercent = thermal?.batteryPercent
        val batteryText = when {
            batteryPercent == null -> stringResource(R.string.value_none)
            thermal?.charging == true -> stringResource(R.string.value_battery_charging, batteryPercent)
            else -> stringResource(R.string.value_battery, batteryPercent)
        }
        MetricRow(stringResource(R.string.metric_battery), batteryText)
        val tempC = thermal?.tempC
        MetricRow(
            stringResource(R.string.metric_temperature),
            if (tempC == null) stringResource(R.string.value_none) else stringResource(R.string.value_temp, tempC),
        )
        if (tempC != null && tempC >= DeviceHealth.WARM_TEMP_C) {
            VerticalGap(6)
            Text(
                text = stringResource(R.string.thermal_warning),
                color = SlaytError,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        } else if (thermal?.lowBattery == true) {
            VerticalGap(6)
            Text(
                text = stringResource(R.string.battery_warning),
                color = SlaytError,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun PreviewCard(
    state: PresentationUiState,
    vm: PresentationViewModel,
    onExportPdf: (String) -> Unit,
    onExportPptx: (String) -> Unit,
) {
    SectionCard(modifier = Modifier.animateContentSize()) {
        if (state.pages.isEmpty()) {
            CardTitle(stringResource(R.string.preview_title))
            VerticalGap(8)
            Text(
                text = stringResource(R.string.preview_empty),
                color = SlaytWhite.copy(alpha = 0.6f),
                fontSize = 14.sp,
            )
            return@SectionCard
        }

        var pageIndex by rememberSaveable(state.presentationTitle) { mutableIntStateOf(0) }
        val pages = state.pages
        val page = pageIndex.coerceIn(0, pages.lastIndex)
        val slideIndex = pages[page].slideIndex.coerceIn(0, state.slides.lastIndex)
        var editing by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardTitle(stringResource(R.string.preview_title))
            Text(
                text = stringResource(R.string.preview_counter, page + 1, pages.size),
                color = SlaytWhite.copy(alpha = 0.6f),
                fontSize = 13.sp,
            )
        }
        VerticalGap(10)
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 }) togetherWith fadeOut(tween(150))
            },
            label = "page",
        ) { p ->
            SlidePreviewView(pages[p.coerceIn(0, pages.lastIndex)], Modifier.fillMaxWidth())
        }
        AnimatedVisibility(visible = pages.size > state.slides.size) {
            Column {
                VerticalGap(8)
                Text(
                    text = stringResource(R.string.overflow_info, state.slides.size, pages.size),
                    color = SlaytWhite.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                )
            }
        }
        VerticalGap(10)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PillButton(
                text = stringResource(R.string.preview_prev),
                onClick = { pageIndex = (page - 1).coerceAtLeast(0) },
                enabled = page > 0,
            )
            PillButton(
                text = stringResource(R.string.preview_next),
                onClick = { pageIndex = (page + 1).coerceAtMost(pages.lastIndex) },
                enabled = page < pages.lastIndex,
            )
        }

        SlideActions(
            state = state,
            slideIndex = slideIndex,
            onEdit = { editing = true },
            onRegenerate = { vm.regenerateSlide(slideIndex) },
            onMove = { delta ->
                vm.moveSlide(slideIndex, delta)
                pageIndex = firstPageOfSlide(vm, slideIndex + delta)
            },
            onDelete = {
                val nextSlide = slideIndex.coerceAtMost((state.slides.size - 2).coerceAtLeast(0))
                vm.deleteSlide(slideIndex)
                pageIndex = firstPageOfSlide(vm, nextSlide)
            },
            onCancel = vm::cancel,
        )

        AnimatedVisibility(visible = state.exportMessage != null) {
            Text(
                text = state.exportMessage.orEmpty(),
                color = SlaytWhite.copy(alpha = 0.75f),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        VerticalGap(12)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val exportEnabled = !state.exporting && !state.running && state.regeneratingIndex == null
            PillButton(
                text = stringResource(R.string.export_pdf),
                onClick = { onExportPdf("sunum.pdf") },
                enabled = exportEnabled,
                filled = true,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = stringResource(R.string.export_pptx),
                onClick = { onExportPptx("sunum.pptx") },
                enabled = exportEnabled,
                modifier = Modifier.weight(1f),
            )
        }

        if (editing) {
            val slide = state.slides.getOrNull(slideIndex)
            if (slide != null) {
                SlideEditDialog(
                    slide = slide,
                    onDismiss = { editing = false },
                    onSave = { title, bullets, highlight ->
                        vm.editSlide(slideIndex, title, bullets, highlight)
                        editing = false
                    },
                )
            }
        }
    }
}

private fun firstPageOfSlide(vm: PresentationViewModel, slideIndex: Int): Int =
    vm.state.value.pages.indexOfFirst { it.slideIndex == slideIndex }.coerceAtLeast(0)

@Composable
private fun SlideActions(
    state: PresentationUiState,
    slideIndex: Int,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val busy = state.running || state.regeneratingIndex != null || state.exporting
    VerticalGap(12)
    Text(
        text = stringResource(R.string.slide_actions_title, slideIndex + 1),
        color = SlaytWhite.copy(alpha = 0.7f),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
    VerticalGap(6)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PillButton(text = stringResource(R.string.slide_edit), onClick = onEdit, enabled = !busy)
        PillButton(text = stringResource(R.string.slide_regenerate), onClick = onRegenerate, enabled = !busy)
        PillButton(
            text = stringResource(R.string.slide_up),
            onClick = { onMove(-1) },
            enabled = !busy && slideIndex > 0,
        )
        PillButton(
            text = stringResource(R.string.slide_down),
            onClick = { onMove(1) },
            enabled = !busy && slideIndex < state.slides.lastIndex,
        )
        PillButton(
            text = stringResource(R.string.slide_delete),
            onClick = onDelete,
            enabled = !busy && state.slides.size > 1,
        )
    }
    state.regeneratingIndex?.let { i ->
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.slide_regenerating, i + 1),
                color = SlaytBlue,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            PillButton(text = stringResource(R.string.stop), onClick = onCancel)
        }
    }
}

@Composable
private fun SlideEditDialog(
    slide: Slide,
    onDismiss: () -> Unit,
    onSave: (String, List<String>, String) -> Unit,
) {
    var title by rememberSaveable(slide.number, slide.title) { mutableStateOf(slide.title) }
    var bullets by rememberSaveable(slide.number, slide.title) { mutableStateOf(slide.bullets.joinToString("\n")) }
    var highlight by rememberSaveable(slide.number, slide.title) { mutableStateOf(slide.highlight) }
    val bulletList = bullets.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val valid = title.isNotBlank() && bulletList.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlaytNavy,
        title = { Text(stringResource(R.string.slide_edit_title), color = SlaytWhite) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.slide_edit_title_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = bullets,
                    onValueChange = { bullets = it },
                    label = { Text(stringResource(R.string.slide_edit_bullets_label)) },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = highlight,
                    onValueChange = { highlight = it },
                    label = { Text(stringResource(R.string.slide_edit_highlight_label)) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
        confirmButton = {
            PillButton(
                text = stringResource(R.string.slide_edit_save),
                onClick = { onSave(title, bulletList, highlight) },
                enabled = valid,
                filled = true,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.slide_edit_cancel))
            }
        },
    )
}

@Composable
private fun ms(value: Long?): String =
    if (value == null) stringResource(R.string.value_none) else stringResource(R.string.value_ms, value)
