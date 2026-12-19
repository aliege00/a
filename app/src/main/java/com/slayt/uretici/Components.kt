package com.slayt.uretici

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ScreenHeader(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 2.dp)) {
        Text(
            text = stringResource(R.string.app_name),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.screen_subtitle),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            fontSize = 13.sp,
        )
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(R.string.tab_presentation, R.string.tab_chat, R.string.tab_live, R.string.tab_settings)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 4.dp)
            .background(MaterialTheme.colorScheme.surface, PillShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(PillShape)
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent, PillShape)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(label),
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.07f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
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
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary,
            contentColor = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
        ),
        modifier = modifier.height(54.dp),
    ) {
        Text(text = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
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
    val solid = filled || selected
    val container = when {
        selected -> MaterialTheme.colorScheme.primary
        filled -> if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val content = when {
        selected || (filled && !active) -> MaterialTheme.colorScheme.onPrimary
        filled && active -> MaterialTheme.colorScheme.onSurface
        enabled -> MaterialTheme.colorScheme.onBackground
        else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !selected,
        shape = PillShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container,
            disabledContentColor = content,
        ),
        border = if (solid) null else BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 0.25f else 0.12f)),
        modifier = modifier,
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = if (solid) FontWeight.SemiBold else FontWeight.Medium)
    }
}

/** Küçük pill etiket (ör. "Önerilen", "Seçili"). */
@Composable
fun PillBadge(text: String, modifier: Modifier = Modifier, highlighted: Boolean = true) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .background(if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, PillShape)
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
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f), fontSize = 11.sp, lineHeight = 14.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
        )
    }
}

@Composable
fun SlidePreviewView(slide: FittedSlide, modifier: Modifier = Modifier) {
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
fun ChatBubble(message: ChatMessage, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Text(
            text = message.text,
            color = if (message.fromUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(
                    if (message.fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(18.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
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
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = text, color = color, fontSize = 13.sp, lineHeight = 18.sp)
        if (active) {
            Spacer(Modifier.height(8.dp))
            val determinate = state.phase == Phase.GENERATING_SLIDES && state.slideTotal > 0
            if (determinate) {
                LinearProgressIndicator(
                    progress = { (state.slideCurrent.toFloat() / state.slideTotal).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                )
            }
        }
    }
}

@Composable
fun MetricLabel(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun CardTitle(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
}

@Composable
fun VerticalGap(height: Int) {
    Spacer(Modifier.height(height.dp))
}
