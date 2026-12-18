package com.slayt.uretici

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
    Column(modifier = modifier.padding(horizontal = 20.dp).padding(top = 20.dp)) {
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
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    TabRow(selectedTabIndex = selected, containerColor = SlaytBlack, contentColor = SlaytWhite) {
        Tab(selected = selected == 0, onClick = { onSelect(0) }, text = { Text(stringResource(R.string.tab_presentation)) })
        Tab(selected = selected == 1, onClick = { onSelect(1) }, text = { Text(stringResource(R.string.tab_chat)) })
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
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
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) SlaytNavy else SlaytBlue,
            contentColor = SlaytWhite,
        ),
        modifier = modifier.height(56.dp),
    ) {
        Text(text = text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(50), modifier = modifier) {
        Text(text = text)
    }
}

@Composable
fun MetricRow(label: String, value: String) {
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
fun StatusLine(state: PresentationUiState) {
    val text: String
    val color: Color
    when (state.phase) {
        Phase.LOADING_MODEL -> { text = stringResource(R.string.status_loading); color = SlaytWhite.copy(alpha = 0.7f) }
        Phase.SUMMARIZING -> { text = stringResource(R.string.status_summarizing); color = SlaytWhite.copy(alpha = 0.7f) }
        Phase.DRAFTING -> { text = stringResource(R.string.status_drafting); color = SlaytWhite.copy(alpha = 0.7f) }
        Phase.GENERATING_SLIDES -> {
            text = stringResource(R.string.status_slides, state.slideCurrent, state.slideTotal)
            color = SlaytWhite.copy(alpha = 0.7f)
        }
        Phase.CANCELLED -> { text = stringResource(R.string.status_cancelled); color = SlaytWhite.copy(alpha = 0.7f) }
        Phase.LOAD_FAILED -> { text = stringResource(R.string.status_load_failed); color = SlaytError }
        Phase.ERROR -> { text = stringResource(R.string.error_prefix, state.errorDetail ?: ""); color = SlaytError }
        else -> return
    }
    Text(text = text, color = color, fontSize = 14.sp)
}

@Composable
fun MetricLabel(text: String) {
    Text(text = text, color = SlaytWhite.copy(alpha = 0.7f), fontSize = 13.sp)
}

@Composable
fun CardTitle(text: String) {
    Text(text = text, color = SlaytWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun VerticalGap(height: Int) {
    Spacer(Modifier.height(height.dp))
}
