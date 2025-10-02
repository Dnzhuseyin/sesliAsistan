package com.example.sesliasistan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.sesliasistan.ui.theme.SesliAsistanTheme
import com.google.ai.client.generativeai.GenerativeModel
import kotlinx.coroutines.launch
import java.util.*

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private var speechRecognizer: SpeechRecognizer? = null
    private val uiState = mutableStateOf(UiState())

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                setupSpeechRecognizer()
            } else {
                uiState.value = uiState.value.copy(conversation = "Mikrofon izni gerekli.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            SesliAsistanTheme {
                AssistantScreen(
                    uiState = uiState.value,
                    onStartListening = { startListening() },
                    onStopListening = { stopListening() }
                )
            }
        }

        requestAudioPermission()
    }

    private fun requestAudioPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            setupSpeechRecognizer()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun setupSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        uiState.value = uiState.value.copy(isListening = true, conversation = "Listening...")
                    }

                    override fun onResults(results: Bundle?) {
                        val spokenText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.get(0)
                        if (!spokenText.isNullOrEmpty()) {
                            uiState.value = uiState.value.copy(spokenText = "You: $spokenText")
                            getAiResponse(spokenText)
                        }
                        uiState.value = uiState.value.copy(isListening = false)
                    }

                    override fun onError(error: Int) {
                        Log.e("SpeechRecognizer", "Error: $error")
                        val errorMessage = when(error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "I didn't understand, please try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything."
                            else -> "An error occurred."
                        }
                        uiState.value = uiState.value.copy(isListening = false, conversation = errorMessage)
                        speak(errorMessage)
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        } else {
            uiState.value = uiState.value.copy(conversation = "Speech recognition service not found.")
        }
    }

    private fun startListening() {
        if (speechRecognizer != null) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now")
            }
            speechRecognizer?.startListening(intent)
        } else {
             uiState.value = uiState.value.copy(conversation = "You must grant microphone permission first.")
        }
    }

    private fun stopListening() {
        speechRecognizer?.stopListening()
        uiState.value = uiState.value.copy(isListening = false)
    }

    private fun getAiResponse(prompt: String) {
        uiState.value = uiState.value.copy(conversation = "Thinking...")

        val generativeModel = GenerativeModel(
            modelName = "gemini-pro",
            apiKey = BuildConfig.GEMINI_API_KEY
        )

        lifecycleScope.launch {
            try {
                val fullPrompt = "Keep your answers short and clear in English. User says: $prompt"
                val response = generativeModel.generateContent(fullPrompt)
                val aiText = response.text ?: "Sorry, I couldn't find an answer."
                uiState.value = uiState.value.copy(conversation = aiText)
                speak(aiText)
            } catch (e: Exception) {
                Log.e("GeminiAI", "Error: ${e.message}")
                val errorMessage = "Check your internet connection or try again later."
                uiState.value = uiState.value.copy(conversation = errorMessage)
                speak(errorMessage)
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("TTS", "The specified language is not supported!")
            }
        } else {
            Log.e("TTS", "TTS Initialization Failed!")
        }
    }

    private fun speak(text: String) {
        if (::tts.isInitialized) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts.stop()
        tts.shutdown()
        speechRecognizer?.destroy()
    }
}

data class UiState(
    val conversation: String = "Tap the button and speak in English.",
    val spokenText: String = "",
    val isListening: Boolean = false
)

@Composable
fun AssistantScreen(uiState: UiState, onStartListening: () -> Unit, onStopListening: () -> Unit) {
    val gradientBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF1A237E), // Dark Indigo
            Color(0xFF5C6BC0)  // Light Indigo
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush = gradientBrush)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Spoken Text Area (User's input)
            Text(
                text = uiState.spokenText,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 80.dp, start = 20.dp, end = 20.dp)
            )

            // Conversation Area (Assistant's output)
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.padding(30.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.2f))
                ) {
                    Text(
                        text = uiState.conversation,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            // Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 50.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.isListening) {
                    // Stop Button
                    IconButton(
                        onClick = onStopListening,
                        modifier = Modifier.size(80.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop Listening", tint = Color.White, modifier = Modifier.fillMaxSize())
                    }
                } else {
                    // Start Button
                    IconButton(
                        onClick = onStartListening,
                        modifier = Modifier.size(80.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = "Start Listening", tint = Color.White, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}