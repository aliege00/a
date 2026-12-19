package com.slayt.uretici

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cihaz özeti, model seçimi, indirme, rozetler ve çalışma modu. */
@Composable
fun ModelSection(
    state: PresentationUiState,
    vm: PresentationViewModel,
    chatRunning: Boolean,
    onPick: () -> Unit,
    onDownload: (String) -> Unit,
) {
    HardwareCard(state)
    ModelCard(
        state = state,
        vm = vm,
        busy = state.running || state.regeneratingIndex != null || chatRunning || state.download != null,
        onPick = onPick,
        onDownload = onDownload,
    )
}

@Composable
private fun HardwareCard(state: PresentationUiState) {
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.hardware_title))
        VerticalGap(8)
        val d = state.device
        if (d == null) {
            Text(stringResource(R.string.hardware_none), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), fontSize = 14.sp)
            return@SectionCard
        }
        var expanded by rememberSaveable { mutableStateOf(false) }
        MetricRow(stringResource(R.string.hardware_device), d.deviceName)
        MetricRow(stringResource(R.string.hardware_ram), stringResource(R.string.value_gb, d.ramGb))
        if (expanded) {
            MetricRow(stringResource(R.string.hardware_cores), d.cores.toString())
            MetricRow(stringResource(R.string.hardware_abi), d.abi)
            MetricRow(stringResource(R.string.hardware_android), d.androidVersion)
            MetricRow(stringResource(R.string.hardware_storage), formatBytes(d.freeStorageBytes))
        }
        VerticalGap(8)
        ModelCatalog.byId(d.recommendedModelId)?.let { rec ->
            Text(
                text = stringResource(R.string.recommendation, rec.name),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
            )
            VerticalGap(6)
        }
        PillButton(
            text = stringResource(
                if (expanded) R.string.hardware_hide_details else R.string.hardware_show_details,
            ),
            onClick = { expanded = !expanded },
        )
    }
}

@Composable
private fun ModelCard(
    state: PresentationUiState,
    vm: PresentationViewModel,
    busy: Boolean,
    onPick: () -> Unit,
    onDownload: (String) -> Unit,
) {
    SectionCard(modifier = Modifier.animateContentSize()) {
        CardTitle(stringResource(R.string.model_title))
        VerticalGap(8)
        val name = state.modelName
        if (name == null) {
            Text(
                text = stringResource(R.string.model_none),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        } else {
            Text(text = name, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
            val size = state.modelSizeBytes
            val profile = state.device
            if (size != null && profile != null) {
                val fit = profile.fit(size)
                VerticalGap(4)
                Text(
                    text = "${formatBytes(size)} · ${fitText(fit)}",
                    color = fitColor(fit),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
            VerticalGap(4)
            Text(
                text = stringResource(R.string.backend_label, state.backendName),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
        }
        VerticalGap(12)
        PillButton(
            text = stringResource(R.string.choose_model),
            onClick = onPick,
            enabled = !busy,
        )
        state.modelMessage?.let { msg ->
            VerticalGap(8)
            Text(text = msg, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, lineHeight = 18.sp)
        }

        VerticalGap(16)
        MetricLabel(stringResource(R.string.mode_title))
        VerticalGap(6)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RunMode.entries.forEach { mode ->
                PillButton(
                    text = stringResource(modeLabel(mode)),
                    onClick = { vm.setMode(mode) },
                    enabled = !busy,
                    selected = state.mode == mode,
                )
            }
        }
        VerticalGap(6)
        val modeInfo = stringResource(
            when (state.mode) {
                RunMode.AUTO -> R.string.mode_auto_info
                RunMode.CPU -> R.string.mode_cpu_info
                RunMode.GPU -> R.string.mode_gpu_info
            }
        )
        Text(text = modeInfo, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), fontSize = 12.sp, lineHeight = 17.sp)
        state.modeNotice?.let { notice ->
            VerticalGap(4)
            Text(text = notice, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 17.sp)
        }

        VerticalGap(16)
        MetricLabel(stringResource(R.string.catalog_title))
        VerticalGap(6)
        ModelCatalog.models.forEachIndexed { index, model ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            CatalogRow(model, state, vm, enabled = !busy, onDownload = onDownload)
        }
    }
}

@Composable
private fun CatalogRow(
    model: CatalogModel,
    state: PresentationUiState,
    vm: PresentationViewModel,
    enabled: Boolean,
    onDownload: (String) -> Unit,
) {
    val profile = state.device
    val downloading = state.download?.takeIf { it.modelId == model.id }
    val downloaded = model.id in state.downloadedIds
    val selected = downloaded && state.modelName == model.fileName
    val shape = RoundedCornerShape(18.dp)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = if (downloaded) 0.45f else 0.08f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.30f),
                    )
                ),
                shape,
            )
            .border(1.dp, borderColor, shape)
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = model.name,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f),
            )
            if (profile != null && model.id == profile.recommendedModelId) {
                Spacer(Modifier.width(8.dp))
                PillBadge(text = stringResource(R.string.badge_recommended))
            }
        }
        VerticalGap(4)
        Text(
            text = stringResource(R.string.catalog_meta, formatBytes(model.sizeBytes), model.license),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
        )
        VerticalGap(2)
        Text(
            text = stringResource(model.noteRes),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        if (profile != null) {
            val fit = profile.fit(model.sizeBytes)
            VerticalGap(2)
            Text(text = fitText(fit), color = fitColor(fit), fontSize = 12.sp, lineHeight = 17.sp)
        }
        VerticalGap(8)
        if (downloading != null) {
            val total = model.sizeBytes.coerceAtLeast(1)
            val fraction = (downloading.doneBytes.toFloat() / total).coerceIn(0f, 1f)
            if (downloading.phase == DownloadPhase.DOWNLOADING) {
                Text(
                    text = stringResource(
                        R.string.download_progress,
                        (fraction * 100).toInt(),
                        formatBytes(downloading.doneBytes),
                        formatBytes(total),
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                )
                VerticalGap(6)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f),
                )
            } else {
                Text(
                    text = stringResource(R.string.download_verifying),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                )
                VerticalGap(6)
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f),
                )
            }
            VerticalGap(8)
            PillButton(text = stringResource(R.string.download_cancel), onClick = vm::cancelDownload)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (downloaded) {
                    if (selected) {
                        PillBadge(text = stringResource(R.string.model_selected))
                    } else {
                        PillButton(
                            text = stringResource(R.string.model_select),
                            onClick = { vm.selectCatalogModel(model.id) },
                            enabled = enabled && state.download == null,
                        )
                    }
                    PillButton(
                        text = stringResource(R.string.model_delete),
                        onClick = { vm.deleteModel(model.id) },
                        enabled = enabled && state.download == null,
                    )
                } else {
                    PillButton(
                        text = stringResource(R.string.download),
                        onClick = { onDownload(model.id) },
                        enabled = enabled && state.download == null,
                    )
                }
            }
        }
    }
}

private fun modeLabel(mode: RunMode): Int = when (mode) {
    RunMode.AUTO -> R.string.mode_auto
    RunMode.CPU -> R.string.mode_cpu
    RunMode.GPU -> R.string.mode_gpu
}

@Composable
private fun fitText(fit: ModelFit): String = stringResource(
    when (fit) {
        ModelFit.COMPATIBLE -> R.string.badge_compatible
        ModelFit.BORDERLINE -> R.string.badge_borderline
        ModelFit.TOO_LARGE -> R.string.badge_too_large
    }
)

@Composable
private fun fitColor(fit: ModelFit): Color = when (fit) {
    ModelFit.COMPATIBLE -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
    ModelFit.BORDERLINE -> MaterialTheme.colorScheme.primary
    ModelFit.TOO_LARGE -> MaterialTheme.colorScheme.error
}
