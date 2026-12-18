package com.slayt.uretici

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

private val SlaytBlue = Color(0xFF2F7DF6)
private val SlaytNavy = Color(0xFF0E2A52)
private val SlaytBlack = Color(0xFF000000)
private val SlaytWhite = Color(0xFFFFFFFF)
private val SlaytError = Color(0xFFFF6B6B)

private val SlaytColors = darkColorScheme(
    primary = SlaytBlue,
    onPrimary = SlaytWhite,
    background = SlaytBlack,
    onBackground = SlaytWhite,
    surface = SlaytNavy,
    onSurface = SlaytWhite,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = SlaytColors) {
                val vm: PresentationViewModel = viewModel()
                AppScreen(vm)
            }
        }
    }
}

@Composable
private fun AppScreen(vm: PresentationViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize().background(SlaytBlack)) {
        Column(modifier = Modifier.padding(horizontal = 20.dp).padding(top = 20.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                color = SlaytWhite,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.screen_subtitle),
                color = SlaytWhite.copy(alpha = 0.6f),
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = tab, containerColor = SlaytBlack, contentColor = SlaytWhite) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_presentation)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_chat)) })
            }
        }
        if (tab == 0) {
            PresentationTab(vm, Modifier.weight(1f))
        } else {
            ChatTab(vm, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PresentationTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Model seçimi
        SectionCard {
            Text(
                text = stringResource(R.string.model_title),
                color = SlaytWhite.copy(alpha = 0.7f),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.modelName ?: stringResource(R.string.model_none),
                color = SlaytWhite,
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !state.running,
                shape = RoundedCornerShape(50),
            ) {
                Text(stringResource(R.string.choose_model))
            }
        }

        // Konu / notlar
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

        // Oluştur / Durdur
        Button(
            onClick = { if (state.running) vm.cancel() else vm.run() },
            enabled = (state.modelUri != null && !chat.running) || state.running,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.running) SlaytNavy else SlaytBlue,
                contentColor = SlaytWhite,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Text(
                text = stringResource(if (state.running) R.string.stop else R.string.run),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Durum satırı
        val status = statusText(state)
        if (status != null) {
            Text(text = status.first, color = status.second, fontSize = 14.sp)
        }

        // Canlı çıktı (üretim sürerken)
        if (state.running && state.liveOutput.isNotEmpty()) {
            SectionCard {
                Text(
                    text = stringResource(R.string.live_title),
                    color = SlaytWhite.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = SlidePipeline.truncate(state.liveOutput, 600),
                    color = SlaytWhite.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }

        // Ölçüm
        SectionCard {
            Text(
                text = stringResource(R.string.metrics_title),
                color = SlaytWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            val m = state.metrics
            MetricRow(stringResource(R.string.metric_load), ms(m.loadMs))
            MetricRow(stringResource(R.string.metric_prompt), ms(m.promptMs))
            MetricRow(stringResource(R.string.metric_first_token), ms(m.firstTokenMs))
            MetricRow(stringResource(R.string.metric_total), ms(m.totalMs))
            MetricRow(
                stringResource(R.string.metric_speed),
                m.tokensPerSec?.let { stringResource(R.string.value_speed, it) }
                    ?: stringResource(R.string.value_none),
            )
            MetricRow(
                stringResource(R.string.metric_tokens),
                m.genTokens?.toString() ?: stringResource(R.string.value_none),
            )
            MetricRow(stringResource(R.string.metric_retries), m.retries.toString())
            MetricRow(stringResource(R.string.metric_fallbacks), m.fallbacks.toString())
            MetricRow(stringResource(R.string.metric_threads), m.threads.toString())
        }

        // Önizleme ve dışa aktarma
        SectionCard {
            if (state.pages.isEmpty()) {
                Text(
                    text = stringResource(R.string.preview_title),
                    color = SlaytWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.preview_empty),
                    color = SlaytWhite.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                )
            } else {
                var pageIndex by rememberSaveable(state.presentationTitle, state.pages.size) { mutableIntStateOf(0) }
                val page = pageIndex.coerceIn(0, state.pages.lastIndex)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.preview_title),
                        color = SlaytWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.preview_counter, page + 1, state.pages.size),
                        color = SlaytWhite.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                SlidePreviewView(state.pages[page], Modifier.fillMaxWidth())
                if (state.pages.size > state.slides.size) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.overflow_info, state.slides.size, state.pages.size),
                        color = SlaytWhite.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    OutlinedButton(
                        onClick = { pageIndex = (page - 1).coerceAtLeast(0) },
                        enabled = page > 0,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(stringResource(R.string.preview_prev))
                    }
                    OutlinedButton(
                        onClick = { pageIndex = (page + 1).coerceAtMost(state.pages.lastIndex) },
                        enabled = page < state.pages.lastIndex,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(stringResource(R.string.preview_next))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val exportEnabled = !state.exporting && !state.running
                    Button(
                        onClick = { pdfLauncher.launch("sunum.pdf") },
                        enabled = exportEnabled,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.export_pdf))
                    }
                    OutlinedButton(
                        onClick = { pptxLauncher.launch("sunum.pptx") },
                        enabled = exportEnabled,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.export_pptx))
                    }
                }
                state.exportMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(text = it, color = SlaytWhite.copy(alpha = 0.75f), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SlidePreviewView(slide: FittedSlide, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .aspectRatio(SlideStyle.WIDTH / SlideStyle.HEIGHT),
    ) {
        val scale = size.width / SlideStyle.WIDTH
        SlideDraw.draw(drawContext.canvas.nativeCanvas, slide, scale)
    }
}

@Composable
private fun ChatTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val chat by vm.chat.collectAsState()
    val hasModel = state.modelUri != null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        if (!hasModel) {
            Text(
                text = stringResource(R.string.model_none),
                color = SlaytWhite.copy(alpha = 0.7f),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chat.messages.isEmpty() && !chat.running) {
                item {
                    Text(
                        text = stringResource(R.string.chat_empty),
                        color = SlaytWhite.copy(alpha = 0.6f),
                        fontSize = 14.sp,
                    )
                }
            }
            items(chat.messages) { message -> ChatBubble(message) }
            if (chat.running) {
                item {
                    ChatBubble(
                        ChatMessage(
                            fromUser = false,
                            text = chat.liveOutput.ifEmpty { stringResource(R.string.chat_waiting) },
                        )
                    )
                }
            }
        }

        chat.errorDetail?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.error_prefix, it),
                color = SlaytError,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = chat.input,
                onValueChange = vm::onChatInputChange,
                enabled = !chat.running,
                placeholder = { Text(stringResource(R.string.chat_input)) },
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { if (chat.running) vm.cancelChat() else vm.sendChat() },
                enabled = chat.running || (chat.input.isNotBlank() && hasModel && !state.running),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (chat.running) SlaytNavy else SlaytBlue,
                    contentColor = SlaytWhite,
                ),
            ) {
                Text(stringResource(if (chat.running) R.string.chat_stop else R.string.chat_send))
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Text(
            text = message.text,
            color = SlaytWhite,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(
                    if (message.fromUser) SlaytBlue else SlaytNavy,
                    RoundedCornerShape(18.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun statusText(state: PresentationUiState): Pair<String, Color>? {
    return when (state.phase) {
        Phase.LOADING_MODEL -> stringResource(R.string.status_loading) to SlaytWhite.copy(alpha = 0.7f)
        Phase.SUMMARIZING -> stringResource(R.string.status_summarizing) to SlaytWhite.copy(alpha = 0.7f)
        Phase.DRAFTING -> stringResource(R.string.status_drafting) to SlaytWhite.copy(alpha = 0.7f)
        Phase.GENERATING_SLIDES ->
            stringResource(R.string.status_slides, state.slideCurrent, state.slideTotal) to SlaytWhite.copy(alpha = 0.7f)
        Phase.CANCELLED -> stringResource(R.string.status_cancelled) to SlaytWhite.copy(alpha = 0.7f)
        Phase.LOAD_FAILED -> stringResource(R.string.status_load_failed) to SlaytError
        Phase.ERROR -> stringResource(R.string.error_prefix, state.errorDetail ?: "") to SlaytError
        else -> null
    }
}

@Composable
private fun ms(value: Long?): String =
    if (value == null) stringResource(R.string.value_none) else stringResource(R.string.value_ms, value)

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            content()
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = SlaytWhite.copy(alpha = 0.7f), fontSize = 14.sp)
        Text(text = value, color = SlaytWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
