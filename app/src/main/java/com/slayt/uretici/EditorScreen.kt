package com.slayt.uretici

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * AI sunumu bitirince açılan önizleme ve düzenleme sayfası.
 * Slaytlar elle değiştirilebilir veya AI'ya ne yapması gerektiği söylenebilir.
 */
@Composable
fun EditorScreen(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val pages = state.pages

    if (pages.isEmpty()) {
        LaunchedEffect(Unit) { vm.closeEditor() }
        return
    }

    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val page = pageIndex.coerceIn(0, pages.lastIndex)
    val slideIndex = pages[page].slideIndex.coerceIn(0, state.slides.lastIndex)
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var aiText by rememberSaveable { mutableStateOf("") }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(vm::exportPdf)
    }
    val pptxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.presentationml.presentation")
    ) { uri ->
        uri?.let(vm::exportPptx)
    }

    val busy = state.running || state.regeneratingIndex != null || state.exporting
    val exportEnabled = !state.exporting && !state.running && state.regeneratingIndex == null
    val hasModel = state.modelUri != null
    val defaultTitle = stringResource(R.string.add_slide_default_title)
    val defaultBullet = stringResource(R.string.add_slide_default_bullet)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardTitle(stringResource(R.string.editor_title))
            PillButton(text = stringResource(R.string.editor_close), onClick = vm::closeEditor)
        }
        Text(
            text = stringResource(R.string.editor_hint),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.95f)) togetherWith
                    (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.98f))
            },
            label = "editorPage",
        ) { p ->
            Column {
                Text(
                    text = stringResource(R.string.preview_counter, p + 1, pages.size),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                VerticalGap(8)
                SlidePreviewView(pages[p.coerceIn(0, pages.lastIndex)], Modifier.fillMaxWidth())
            }
        }
        if (pages.size > state.slides.size) {
            Text(
                text = stringResource(R.string.overflow_info, state.slides.size, pages.size),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
        }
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

        SectionCard {
            Text(
                text = stringResource(R.string.slide_actions_title, slideIndex + 1),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            VerticalGap(8)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(text = stringResource(R.string.slide_edit), onClick = { editing = true }, enabled = !busy)
                PillButton(text = stringResource(R.string.slide_add), onClick = { adding = true }, enabled = !busy)
                PillButton(
                    text = stringResource(R.string.slide_regenerate),
                    onClick = { vm.regenerateSlide(slideIndex) },
                    enabled = !busy && hasModel,
                )
                PillButton(
                    text = stringResource(R.string.slide_up),
                    onClick = {
                        vm.moveSlide(slideIndex, -1)
                        pageIndex = firstPageOfSlideIn(vm, slideIndex - 1)
                    },
                    enabled = !busy && slideIndex > 0,
                )
                PillButton(
                    text = stringResource(R.string.slide_down),
                    onClick = {
                        vm.moveSlide(slideIndex, 1)
                        pageIndex = firstPageOfSlideIn(vm, slideIndex + 1)
                    },
                    enabled = !busy && slideIndex < state.slides.lastIndex,
                )
                PillButton(
                    text = stringResource(R.string.slide_delete),
                    onClick = {
                        val nextSlide = slideIndex.coerceAtMost((state.slides.size - 2).coerceAtLeast(0))
                        vm.deleteSlide(slideIndex)
                        pageIndex = firstPageOfSlideIn(vm, nextSlide)
                    },
                    enabled = !busy && state.slides.size > 1,
                )
            }
            VerticalGap(10)
            Text(
                text = stringResource(R.string.slide_agent_title, slideIndex + 1),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            VerticalGap(6)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = stringResource(R.string.slide_agent_design),
                    onClick = { vm.runAgentOnSlide(slideIndex, AgentId.DESIGN) },
                    enabled = !busy && hasModel,
                )
                PillButton(
                    text = stringResource(R.string.slide_agent_typography),
                    onClick = { vm.runAgentOnSlide(slideIndex, AgentId.TYPOGRAPHY) },
                    enabled = !busy,
                )
                PillButton(
                    text = stringResource(R.string.slide_agent_animation),
                    onClick = { vm.runAgentOnSlide(slideIndex, AgentId.ANIMATION) },
                    enabled = !busy && hasModel,
                )
            }
            state.regeneratingIndex?.let {
                VerticalGap(8)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.aiBusyLabel
                            ?: stringResource(R.string.slide_regenerating, slideIndex + 1),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    PillButton(text = stringResource(R.string.stop), onClick = vm::cancel)
                }
            }
            state.agentResult?.let { result ->
                VerticalGap(8)
                Text(
                    text = result,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
        }

        SectionCard {
            Text(
                text = stringResource(R.string.editor_ai_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            VerticalGap(6)
            OutlinedTextField(
                value = aiText,
                onValueChange = { aiText = it },
                label = { Text(stringResource(R.string.editor_ai_label)) },
                enabled = !busy,
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalGap(8)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.editor_ai_note),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = stringResource(R.string.editor_ai_apply),
                    onClick = {
                        vm.aiEditSlide(slideIndex, aiText)
                        aiText = ""
                    },
                    enabled = !busy && hasModel && aiText.isNotBlank(),
                    filled = true,
                )
            }
            if (!hasModel) {
                VerticalGap(6)
                Text(
                    text = stringResource(R.string.resume_need_model),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                text = stringResource(R.string.export_pdf),
                onClick = { pdfLauncher.launch("sunum.pdf") },
                enabled = exportEnabled,
                filled = true,
                modifier = Modifier.weight(1f),
            )
            PillButton(
                text = stringResource(R.string.export_pptx),
                onClick = { pptxLauncher.launch("sunum.pptx") },
                enabled = exportEnabled,
                modifier = Modifier.weight(1f),
            )
        }
        state.exportMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                fontSize = 13.sp,
            )
        }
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

    if (adding) {
        AddSlideDialog(
            busy = busy,
            hasModel = hasModel,
            onDismiss = { adding = false },
            onManual = { topic ->
                val title = topic.trim().ifEmpty { defaultTitle }
                vm.addSlide(title, listOf(defaultBullet), "")
                adding = false
                pageIndex = firstPageOfSlideIn(vm, vm.state.value.slides.lastIndex)
                editing = true
            },
            onAi = { topic ->
                vm.aiAddSlide(topic)
                adding = false
            },
        )
    }
}

private fun firstPageOfSlideIn(vm: PresentationViewModel, slideIndex: Int): Int =
    vm.state.value.pages.indexOfFirst { it.slideIndex == slideIndex }.coerceAtLeast(0)

@Composable
private fun AddSlideDialog(
    busy: Boolean,
    hasModel: Boolean,
    onDismiss: () -> Unit,
    onManual: (String) -> Unit,
    onAi: (String) -> Unit,
) {
    var topic by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.add_slide_title), color = MaterialTheme.colorScheme.onBackground) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.add_slide_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text(stringResource(R.string.add_slide_topic_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = stringResource(R.string.add_slide_manual),
                    onClick = { onManual(topic) },
                    enabled = !busy,
                )
                PillButton(
                    text = stringResource(R.string.add_slide_ai),
                    onClick = { onAi(topic) },
                    enabled = !busy && hasModel && topic.isNotBlank(),
                    filled = true,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.slide_edit_cancel))
            }
        },
    )
}
