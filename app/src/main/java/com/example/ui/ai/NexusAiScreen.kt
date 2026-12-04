package com.example.ui.ai

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.GeoPlace
import com.example.data.model.RouteOption
import com.example.ui.AiChatMessage
import com.example.ui.NexusViewModel
import com.example.ui.components.GlassPanel
import com.example.ui.components.TelemetryPill
import com.example.util.TileMath
import java.util.Locale

private val QUICK_PROMPTS = listOf(
    "Find hospitals near me",
    "What is the weather and elevation here?",
    "Discover top restaurants nearby",
    "¿Qué parques hay cerca de aquí?",
)

@Composable
fun NexusAiScreen(
    viewModel: NexusViewModel,
    onOpenPlaceOnMap: (GeoPlace) -> Unit,
    onNavigateToPlace: (GeoPlace) -> Unit,
) {
    val messages by viewModel.aiMessages.collectAsStateWithLifecycle()
    val isThinking by viewModel.isAiThinking.collectAsStateWithLifecycle()
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val context = LocalContext.current

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        instance
    }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                input = spoken
                viewModel.sendAiMessage(spoken)
                input = ""
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("NEXUS AI Engine", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Grounded Geographic Intelligence",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TelemetryPill(
                label = if (settings.offlineModeOnly) "OFFLINE" else "GEMINI TOOLS",
                isOnline = !settings.offlineModeOnly,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QUICK_PROMPTS.forEach { prompt ->
                AssistChip(
                    onClick = { viewModel.sendAiMessage(prompt) },
                    label = { Text(prompt) },
                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                AiMessageBubble(
                    message = msg,
                    ttsReady = ttsReady,
                    onSpeak = { text -> tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, msg.id) },
                    onOpenPlace = onOpenPlaceOnMap,
                    onNavigatePlace = onNavigateToPlace,
                )
            }
            if (isThinking) {
                item {
                    GlassPanel(cornerRadius = 16.dp) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Querying geographic databases & reasoning...")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask NEXUS AI...")
                        }
                        runCatching { voiceLauncher.launch(intent) }
                    },
                    modifier = Modifier.testTag("ai_voice_button"),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Voice command", tint = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Ask about routes, places, weather...") },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (input.isNotBlank()) {
                            viewModel.sendAiMessage(input)
                            input = ""
                        }
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input"),
                )
                Spacer(modifier = Modifier.width(6.dp))
                FilledIconButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            viewModel.sendAiMessage(input)
                            input = ""
                        }
                    },
                    enabled = input.isNotBlank() && !isThinking,
                    modifier = Modifier.testTag("ai_send_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                }
            }
        }
    }
}

@Composable
private fun AiMessageBubble(
    message: AiChatMessage,
    ttsReady: Boolean,
    onSpeak: (String) -> Unit,
    onOpenPlace: (GeoPlace) -> Unit,
    onNavigatePlace: (GeoPlace) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
    ) {
        GlassPanel(
            cornerRadius = 16.dp,
            modifier = Modifier.fillMaxWidth(if (message.isUser) 0.84f else 0.96f),
        ) {
            Column(
                modifier = Modifier
                    .background(
                        if (message.isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surface
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (message.isUser) "YOU" else "NEXUS AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!message.isUser && !message.isError && ttsReady) {
                        IconButton(
                            onClick = { onSpeak(message.text) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Read aloud", modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (message.toolsInvoked.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        message.toolsInvoked.forEach { tool ->
                            TelemetryPill(label = "TOOL: $tool", isOnline = true)
                        }
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (message.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )

                if (message.places.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        message.places.forEach { place ->
                            GlassPanel(cornerRadius = 12.dp, modifier = Modifier.width(210.dp)) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(place.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(place.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { onOpenPlace(place) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Map")
                                        }
                                        Button(onClick = { onNavigatePlace(place) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Go")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (message.routes.isNotEmpty()) {
                    message.routes.forEach { r ->
                        RouteSummaryChip(r)
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteSummaryChip(route: RouteOption) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("${route.travelMode.label}: ${route.summary}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            "${TileMath.formatDuration(route.durationSeconds)} • ${String.format("%.1f km", route.distanceMeters / 1000.0)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
