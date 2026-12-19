package com.slayt.uretici

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChatTab(vm: PresentationViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val chat by vm.chat.collectAsState()
    val hasModel = state.modelUri != null
    val listState = rememberLazyListState()

    LaunchedEffect(chat.messages.size, chat.liveOutput.length) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        if (!hasModel) {
            MetricLabel(stringResource(R.string.model_none))
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chat.messages.isEmpty() && !chat.running) {
                item {
                    Text(
                        text = stringResource(R.string.chat_empty),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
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
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = chat.input,
                onValueChange = vm::onChatInputChange,
                enabled = !chat.running,
                placeholder = { Text(stringResource(R.string.chat_input), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f)) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                    disabledBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedTextColor = MaterialTheme.colorScheme.onBackground,
                    unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                    disabledTextColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                ),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            PillButton(
                text = stringResource(if (chat.running) R.string.chat_stop else R.string.chat_send),
                onClick = { if (chat.running) vm.cancelChat() else vm.sendChat() },
                enabled = chat.running || (chat.input.isNotBlank() && hasModel && !state.running && state.regeneratingIndex == null && state.download == null),
                filled = true,
                active = chat.running,
            )
        }
    }
}
