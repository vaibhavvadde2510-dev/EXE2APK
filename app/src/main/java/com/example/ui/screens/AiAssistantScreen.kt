package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale
import com.example.model.ChatMessage
import com.example.model.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StudioCard
import com.example.ui.theme.JetBrainsMono

private val STARTER_PROMPTS = listOf(
    "Best Winlator settings for a 64-bit DirectX 11 app?",
    "How do I map a C# WinForms app to Jetpack Compose?",
    "Secure WebView checklist before enabling JavaScript",
    "Fix Gradle JDK 17 error in GitHub Actions workflow"
)

@Composable
fun AiAssistantScreen(
    messages: List<ChatMessage>,
    chatUiState: UiState<String>,
    appLanguage: String = "en",
    onSendMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onNotify: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val isBusy = chatUiState is UiState.Loading || chatUiState is UiState.Streaming

    val speechLocale = remember(appLanguage) {
        when (appLanguage) {
            "es" -> Locale.forLanguageTag("es-ES")
            "hi" -> Locale.forLanguageTag("hi-IN")
            else -> Locale.US
        }
    }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
        val mainExecutor = ContextCompat.getMainExecutor(context)
        instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                mainExecutor.execute {
                    if (speakingMessageId == utteranceId) speakingMessageId = null
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainExecutor.execute {
                    if (speakingMessageId == utteranceId) speakingMessageId = null
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                mainExecutor.execute {
                    if (speakingMessageId == utteranceId) speakingMessageId = null
                }
            }
        })
        instance
    }

    LaunchedEffect(ttsReady, speechLocale) {
        if (ttsReady) {
            runCatching { tts.language = speechLocale }
        }
    }

    DisposableEffect(tts) {
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                draft = if (draft.isBlank()) spoken else "$draft $spoken".take(1500)
            }
        }
    }

    fun launchVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your migration question")
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { onNotify("Voice recognition service is unavailable on this device.") }
    }

    fun toggleSpeak(messageId: String, text: String) {
        if (speakingMessageId == messageId) {
            runCatching { tts.stop() }
            speakingMessageId = null
        } else if (ttsReady) {
            runCatching {
                tts.stop()
                tts.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, messageId)
                speakingMessageId = messageId
            }.onFailure {
                onNotify("Text-to-speech playback failed on this device.")
            }
        } else {
            onNotify("Text-to-speech engine is still initializing.")
        }
    }

    LaunchedEffect(messages.size, chatUiState) {
        val total = messages.size + (if (isBusy) 1 else 0)
        if (total > 0) listState.animateScrollToItem(total)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ScreenHeader(
                    eyebrow = "AI Assistant • Firebase AI Logic",
                    title = "Gemini Migration Support",
                    subtitle = "Ask about PE compatibility, Winlator tuning, Compose architecture, WebView security, or CI builds."
                )
            }
            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = onClearChat,
                    modifier = Modifier.testTag("clear_chat_button")
                ) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear chat")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            if (messages.isEmpty() && !isBusy) {
                item {
                    StudioCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column {
                                Text("How can I help migrate your app?", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Powered by Gemini via App Check (no API key stored on device).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item {
                    Text(
                        "Quick prompts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        STARTER_PROMPTS.forEach { prompt ->
                            AssistChip(
                                onClick = { onSendMessage(prompt) },
                                label = { Text(prompt, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    isUser = msg.isUser,
                    text = msg.text,
                    isSpeaking = speakingMessageId == msg.id,
                    onToggleSpeak = if (msg.isUser) null else {
                        { toggleSpeak(msg.id, msg.text) }
                    }
                )
            }

            when (chatUiState) {
                is UiState.Loading -> item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Thinking with Gemini...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                is UiState.Streaming -> item {
                    ChatBubble(isUser = false, text = chatUiState.text)
                }
                is UiState.Error -> item {
                    HonestNoticeBanner(
                        title = "Gemini Error",
                        body = chatUiState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                }
                else -> Unit
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(1500) },
                placeholder = { Text("Ask Gemini about migrating your app...") },
                modifier = Modifier.weight(1f).testTag("ai_chat_input"),
                maxLines = 4,
                shape = RoundedCornerShape(14.dp)
            )
            FilledTonalIconButton(
                onClick = { launchVoiceInput() },
                enabled = !isBusy,
                modifier = Modifier.size(52.dp).testTag("ai_chat_voice_button")
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice input")
            }
            FilledIconButton(
                onClick = {
                    val trimmed = draft.trim()
                    if (trimmed.isNotBlank()) {
                        onSendMessage(trimmed)
                        draft = ""
                    }
                },
                enabled = !isBusy && draft.isNotBlank(),
                modifier = Modifier.size(52.dp).testTag("ai_chat_send_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send message")
            }
        }
    }
}

@Composable
private fun ChatBubble(
    isUser: Boolean,
    text: String,
    isSpeaking: Boolean = false,
    onToggleSpeak: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp),
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = if (!isUser && text.contains("```")) JetBrainsMono else MaterialTheme.typography.bodyMedium.fontFamily
                    ),
                    color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
                if (onToggleSpeak != null && text.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onToggleSpeak,
                            modifier = Modifier.testTag("tts_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isSpeaking) "Stop speaking" else "Read reply aloud",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
