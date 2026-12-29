package dev.antigravity.neuroshield.app.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.neuroshield.app.theme.AccentNpu
import dev.antigravity.neuroshield.app.theme.BackgroundCarbon
import dev.antigravity.neuroshield.app.theme.OutlineBorder
import dev.antigravity.neuroshield.app.theme.StatusTampered
import dev.antigravity.neuroshield.app.theme.SurfaceDark
import dev.antigravity.neuroshield.app.theme.SurfaceElevated
import dev.antigravity.neuroshield.app.theme.TextMuted
import dev.antigravity.neuroshield.app.theme.TextPrimary
import dev.antigravity.neuroshield.app.theme.TextSecondary
import java.util.Locale

private fun vnd(amount: Long) = "%,d VND".format(Locale.US, amount)

/**
 * The finance assistant. [cloudConfigured] tells whether a Gemini API key was built in, which decides the
 * hint shown before the first message.
 */
@Composable
fun AssistantScreen(viewModel: AssistantViewModel, cloudConfigured: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.size - 1)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundCarbon)
            .navigationBarsPadding()
            .imePadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .border(BorderStroke(1.dp, OutlineBorder))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text("SAMPLE ACCOUNT, SYNTHETIC DATA", color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            Text(
                text = vnd(state.balanceVnd),
                color = TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.messages.isEmpty()) {
                item { EmptyState(cloudConfigured) }
            }
            items(state.messages) { message -> MessageRow(message) }
            if (state.isSending) {
                item { Text("Working...", color = TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask about your transactions", color = TextMuted, fontSize = 13.sp) },
                maxLines = 3,
                shape = RoundedCornerShape(2.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentNpu,
                    unfocusedBorderColor = OutlineBorder,
                    cursorColor = AccentNpu
                )
            )
            Button(
                onClick = { viewModel.send(draft); draft = "" },
                enabled = draft.isNotBlank() && !state.isSending,
                colors = ButtonDefaults.buttonColors(containerColor = AccentNpu, disabledContainerColor = AccentNpu.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
            ) {
                Text("SEND", color = BackgroundCarbon, fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }

    state.pendingTransfer?.let { transfer ->
        AlertDialog(
            onDismissRequest = { viewModel.answerConfirmation(false) },
            containerColor = SurfaceElevated,
            shape = RoundedCornerShape(2.dp),
            title = { Text("Confirm transfer", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("To: ${transfer.recipient}", color = TextPrimary, fontSize = 14.sp)
                    Text(vnd(transfer.amountVnd), color = TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("The assistant asked for this. Nothing moves unless you confirm.", color = TextSecondary, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.answerConfirmation(true) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("TRANSFER", color = AccentNpu, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.answerConfirmation(false) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun EmptyState(cloudConfigured: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        Text("Ask about the sample transactions, or ask for a transfer.", color = TextPrimary, fontSize = 14.sp)
        for (example in listOf("How much did I spend in November 2026?", "Show my food transactions", "Transfer 200000 to Lan")) {
            Text(example, color = TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
        Text(
            text = if (cloudConfigured) {
                "Answers come from Gemini Nano on this device when it is available, otherwise from the Gemini API. Each answer names the model that produced it."
            } else {
                "No Gemini API key is built in, so only Gemini Nano on this device can answer. For the cloud model, add gemini.api.key to local.properties and rebuild."
            },
            color = TextMuted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun MessageRow(message: ChatMessage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (message.fromUser) SurfaceElevated else SurfaceDark)
            .border(BorderStroke(1.dp, if (message.isError) StatusTampered else OutlineBorder))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(if (message.fromUser) "YOU" else "ASSISTANT", color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
        Text(message.text, color = if (message.isError) StatusTampered else TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
        for (detail in message.details) {
            Text(detail, color = TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}
