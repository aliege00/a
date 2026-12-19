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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
    val settings by AppSettingsStore.settings.collectAsState()
    var showOfflineDialog by rememberSaveable { mutableStateOf(false) }
    var askResearch by rememberSaveable { mutableStateOf(false) }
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                } else if (settings.internetEnabled) {
                    askResearch = true
                } else {
                    showOfflineDialog = true
                }
            },
            enabled = (state.modelUri != null && !chat.running && state.download == null && state.regeneratingIndex == null) || state.running,
            active = state.running,
            modifier = Modifier.fillMaxWidth(),
        )
        StatusLine(state)
        InternetCard()
        PreviewCard(state, vm, pdfLauncher::launch, pptxLauncher::launch)
        if (askResearch) {
            ResearchPermissionDialog(
                onDismiss = { askResearch = false },
                onAllow = {
                    askResearch = false
                    askNotifications()
                    vm.run(research = true)
                },
                onNoResearch = {
                    askResearch = false
                    askNotifications()
                    vm.run(research = false)
                },
            )
        }
        if (showOfflineDialog) {
            OfflineDialog(
                onDismiss = { showOfflineDialog = false },
                onPaste = { showOfflineDialog = false },
                onAiOnly = {
                    showOfflineDialog = false
                    askNotifications()
                    vm.run(research = false)
                },
            )
        }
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
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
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
            Text(stringResource(R.string.resume_need_model), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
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
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
            disabledBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
            disabledTextColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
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
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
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
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState > initialState
                    (fadeIn(tween(220)) + slideInVertically(tween(260)) { if (forward) it / 2 else -it / 2 }) togetherWith
                        fadeOut(tween(140))
                },
                label = "counter",
            ) { p ->
                Text(
                    text = stringResource(R.string.preview_counter, p + 1, pages.size),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        VerticalGap(10)
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                (fadeIn(tween(260)) + scaleIn(tween(340), initialScale = 0.94f) +
                    slideInHorizontally(tween(320)) { if (forward) it / 7 else -it / 7 }) togetherWith
                    (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.97f))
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
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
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

        VerticalGap(10)
        PillButton(
            text = stringResource(R.string.editor_open),
            onClick = vm::openEditor,
            filled = true,
            modifier = Modifier.fillMaxWidth(),
        )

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
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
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
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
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
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            PillButton(text = stringResource(R.string.stop), onClick = onCancel)
        }
    }
}

@Composable
fun SlideEditDialog(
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
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.slide_edit_title), color = MaterialTheme.colorScheme.onBackground) },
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

@Composable
private fun InternetCard() {
    val settings by AppSettingsStore.settings.collectAsState()
    var askPermission by remember { mutableStateOf(false) }
    if (askPermission) {
        AlertDialog(
            onDismissRequest = { askPermission = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.internet_permission_title)) },
            text = { Text(stringResource(R.string.internet_permission_text)) },
            confirmButton = {
                TextButton(onClick = {
                    AppSettingsStore.setInternet(true)
                    askPermission = false
                }) { Text(stringResource(R.string.internet_permission_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { askPermission = false }) {
                    Text(stringResource(R.string.internet_permission_deny))
                }
            },
        )
    }
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CardTitle(stringResource(R.string.internet_title))
                VerticalGap(4)
                Text(
                    text = stringResource(
                        if (settings.internetEnabled) R.string.internet_on_info else R.string.internet_off_info
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = settings.internetEnabled,
                onCheckedChange = { on -> if (on) askPermission = true else AppSettingsStore.setInternet(false) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    uncheckedTrackColor = MaterialTheme.colorScheme.background,
                    uncheckedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f),
                ),
            )
        }
    }
}

@Composable
private fun ResearchPermissionDialog(
    onDismiss: () -> Unit,
    onAllow: () -> Unit,
    onNoResearch: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.research_permission_title), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.research_permission_text),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                PillButton(
                    text = stringResource(R.string.research_permission_allow),
                    onClick = onAllow,
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PillButton(
                    text = stringResource(R.string.research_permission_no_research),
                    onClick = onNoResearch,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.slide_edit_cancel))
            }
        },
    )
}

@Composable
private fun OfflineDialog(onDismiss: () -> Unit, onPaste: () -> Unit, onAiOnly: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.offline_dialog_title), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.offline_dialog_text),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                PillButton(
                    text = stringResource(R.string.offline_paste),
                    onClick = onPaste,
                    modifier = Modifier.fillMaxWidth(),
                )
                PillButton(
                    text = stringResource(R.string.offline_ai_only),
                    onClick = onAiOnly,
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.offline_paste_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.slide_edit_cancel))
            }
        },
    )
}
