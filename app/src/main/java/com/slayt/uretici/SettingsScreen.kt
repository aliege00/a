package com.slayt.uretici

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ayarlar: temalar, özel tema, yazı tipi ve internet erişimi. */
@Composable
fun SettingsTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val settings by AppSettingsStore.settings.collectAsState()
    val state by vm.state.collectAsState()
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::selectCustomFont)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ThemeCard(settings)
        CustomThemeCard(settings)
        FontCard(
            settings = settings,
            message = state.fontMessage,
            onMode = { AppSettingsStore.setFontMode(it) },
            onPickFont = { fontPicker.launch(arrayOf("*/*")) },
        )
        InternetSettingsCard(settings)
        AgentsCard(settings, state.agentMetrics, state.reports, vm::currentReportText)
    }
}

@Composable
private fun AgentsCard(
    settings: AppSettings,
    metrics: Map<AgentId, AgentMetric>,
    reports: List<RunReport>,
    currentReport: () -> String,
) {
    SectionCard {
        CardTitle(stringResource(R.string.agents_title))
        VerticalGap(4)
        Text(
            text = stringResource(R.string.agents_info),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        VerticalGap(10)
        MetricLabel(stringResource(R.string.agents_profile))
        VerticalGap(6)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AgentProfile.entries.forEach { profile ->
                val active = settings.agents == (profile.agents - AgentId.ANIMATION) &&
                    settings.animationEnabled == profile.animation
                PillButton(
                    text = stringResource(profile.labelRes),
                    onClick = { AppSettingsStore.setProfile(profile) },
                    selected = active,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        VerticalGap(10)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.agent_plan_rules_title),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = stringResource(R.string.agent_plan_rules_desc),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = settings.planWithRules,
                onCheckedChange = { AppSettingsStore.setPlanWithRules(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    uncheckedTrackColor = MaterialTheme.colorScheme.background,
                    uncheckedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f),
                ),
            )
        }
        VerticalGap(10)
        AgentId.entries.forEach { id ->
            VerticalGap(8)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id.titleRes),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (id.core) stringResource(R.string.agent_core) else stringResource(agentDesc(id)),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = settings.agentOn(id),
                    enabled = !id.core,
                    onCheckedChange = { AppSettingsStore.setAgentEnabled(id, it) },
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
        VerticalGap(12)
        val clipboard = LocalClipboardManager.current
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MetricLabel(stringResource(R.string.agent_metrics_title))
            Spacer(Modifier.weight(1f))
            PillButton(
                text = stringResource(R.string.report_copy),
                onClick = { clipboard.setText(AnnotatedString(currentReport())) },
                enabled = metrics.isNotEmpty(),
            )
        }
        VerticalGap(6)
        if (metrics.isEmpty()) {
            Text(
                text = stringResource(R.string.agent_metrics_empty),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        } else {
            AgentId.entries.forEach { id ->
                val m = metrics[id] ?: return@forEach
                Text(
                    text = stringResource(
                        R.string.agent_metric_row,
                        stringResource(id.titleRes),
                        m.calls,
                        m.ms / 1000.0,
                        m.tokens,
                        m.peakRamMb,
                        m.ok,
                        m.fail,
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
                when (id) {
                    AgentId.ORCHESTRATOR -> Text(
                        text = stringResource(R.string.agent_metric_plan, m.lastMs / 1000.0),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                    )
                    AgentId.WRITER -> Text(
                        text = stringResource(
                            R.string.agent_metric_writer_last,
                            m.lastMs / 1000.0,
                            if (m.calls > 0) m.ms / 1000.0 / m.calls else 0.0,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                    )
                    else -> {}
                }
                VerticalGap(2)
            }
        }
        VerticalGap(12)
        var expanded by remember { mutableStateOf(-1) }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MetricLabel(stringResource(R.string.report_history_title))
            Spacer(Modifier.weight(1f))
            PillButton(
                text = stringResource(R.string.report_copy_all),
                onClick = { clipboard.setText(AnnotatedString(reports.joinToString("\n\n") { it.text })) },
                enabled = reports.isNotEmpty(),
            )
        }
        VerticalGap(6)
        if (reports.isEmpty()) {
            Text(
                text = stringResource(R.string.report_history_empty),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        } else {
            reports.forEachIndexed { index, report ->
                val stamp = remember(report.timestamp) {
                    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(report.timestamp))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { expanded = if (expanded == index) -1 else index }
                        .padding(vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.report_history_row, stamp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    AnimatedVisibility(
                        visible = expanded == index,
                        enter = expandVertically(androidx.compose.animation.core.tween(220)) + fadeIn(androidx.compose.animation.core.tween(220)),
                        exit = shrinkVertically(androidx.compose.animation.core.tween(220)) + fadeOut(androidx.compose.animation.core.tween(180)),
                    ) {
                        Text(
                            text = report.text,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun agentDesc(id: AgentId): Int = when (id) {
    AgentId.ORCHESTRATOR -> R.string.agent_orchestrator_desc
    AgentId.RESEARCH -> R.string.agent_research_desc
    AgentId.WRITER -> R.string.agent_writer_desc
    AgentId.DESIGN -> R.string.agent_design_desc
    AgentId.TYPOGRAPHY -> R.string.agent_typography_desc
    AgentId.ANIMATION -> R.string.agent_animation_desc
}

@Composable
private fun ThemePreview(theme: AppTheme, modifier: Modifier = Modifier) {
    val onBg = contrastOn(theme.background)
    val onPrimary = contrastOn(theme.primary)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(theme.background)
            .border(1.dp, onBg.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(theme.surface)
                    .padding(8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.theme_preview_card),
                    color = contrastOn(theme.surface),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(30.dp)
                    .clip(PillShape)
                    .background(theme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.theme_preview_button),
                    color = onPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ThemeCard(settings: AppSettings) {
    SectionCard {
        CardTitle(stringResource(R.string.theme_title))
        VerticalGap(4)
        Text(
            text = stringResource(R.string.theme_info),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        VerticalGap(10)
        ThemePreview(themeFor(settings))
        VerticalGap(10)
        AppThemes.chunked(2).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) VerticalGap(8)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { theme ->
                    PillButton(
                        text = theme.name,
                        onClick = { AppSettingsStore.setTheme(theme.id) },
                        selected = settings.themeId == theme.id,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CustomThemeCard(settings: AppSettings) {
    var primary by rememberSaveable(settings.customPrimary) { mutableLongStateOf(settings.customPrimary) }
    var background by rememberSaveable(settings.customBackground) { mutableLongStateOf(settings.customBackground) }
    var surface by rememberSaveable(settings.customSurface) { mutableLongStateOf(settings.customSurface) }
    val preview = AppTheme(
        id = AppSettingsStore.CUSTOM_THEME_ID,
        name = stringResource(R.string.theme_custom),
        primary = Color(primary),
        background = Color(background),
        surface = Color(surface),
        error = if (Color(background).luminance() > 0.5f) Color(0xFFC62828) else Color(0xFFFF6B6B),
    )

    SectionCard {
        CardTitle(stringResource(R.string.custom_theme_title))
        VerticalGap(4)
        Text(
            text = stringResource(R.string.custom_theme_info),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        VerticalGap(10)
        ThemePreview(preview)
        VerticalGap(10)
        SwatchRow(stringResource(R.string.custom_theme_primary), AccentPalette, primary) { primary = it }
        VerticalGap(8)
        SwatchRow(stringResource(R.string.custom_theme_background), BackgroundPalette, background) { background = it }
        VerticalGap(8)
        SwatchRow(stringResource(R.string.custom_theme_surface), SurfacePalette, surface) { surface = it }
        VerticalGap(12)
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                text = stringResource(R.string.custom_theme_save),
                onClick = { AppSettingsStore.setCustomTheme(primary, background, surface) },
                filled = true,
            )
            if (settings.themeId == AppSettingsStore.CUSTOM_THEME_ID) {
                Spacer(Modifier.width(10.dp))
                PillBadge(text = stringResource(R.string.model_selected))
            }
        }
    }
}

@Composable
private fun SwatchRow(label: String, palette: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    Column {
        MetricLabel(label)
        VerticalGap(6)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            palette.forEach { value ->
                val active = value == selected
                val size by animateDpAsState(
                    targetValue = if (active) 38.dp else 30.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "swatchSize",
                )
                val ring by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f),
                    label = "swatchRing",
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(size)
                            .clip(CircleShape)
                            .background(Color(value))
                            .border(
                                width = if (active) 2.5.dp else 1.dp,
                                color = ring,
                                shape = CircleShape,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FontCard(
    settings: AppSettings,
    message: String?,
    onMode: (FontMode) -> Unit,
    onPickFont: () -> Unit,
) {
    SectionCard {
        CardTitle(stringResource(R.string.font_title))
        VerticalGap(4)
        Text(
            text = stringResource(R.string.font_info),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        VerticalGap(10)
        val options = listOf(
            FontMode.SAMSUNG to R.string.font_samsung,
            FontMode.DEVICE to R.string.font_device,
            FontMode.CUSTOM to R.string.font_custom,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (mode, label) ->
                        PillButton(
                            text = stringResource(label),
                            onClick = {
                                if (mode == FontMode.CUSTOM) onPickFont() else onMode(mode)
                            },
                            selected = settings.fontMode == mode && !(mode == FontMode.CUSTOM && settings.customFontPath == null),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        val customName = settings.customFontName
        if (settings.fontMode == FontMode.CUSTOM && customName != null) {
            VerticalGap(8)
            Text(
                text = stringResource(R.string.font_selected, customName),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        message?.let {
            VerticalGap(6)
            Text(text = it, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun InternetSettingsCard(settings: AppSettings) {
    var askPermission by remember { mutableStateOf(false) }
    if (askPermission) {
        AlertDialog(
            onDismissRequest = { askPermission = false },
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
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
