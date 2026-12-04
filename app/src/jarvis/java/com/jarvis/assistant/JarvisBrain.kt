package com.jarvis.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * On-device JARVIS language engine. All LiteRT-LM lifecycle and generation
 * work is confined to one executor because Engine/Conversation are not shared
 * across threads.
 */
class JarvisBrain(context: Context, private val listener: Listener) {
    interface Listener {
        fun onStatus(message: String)
        fun onReady()
        fun onReplyChunk(chunk: String)
        fun onReplyComplete(reply: String)
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val modelFile = File(appContext.filesDir, MODEL_NAME)
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var ready = false
    private var closed = false

    fun isReady(): Boolean = ready

    fun start() {
        scope.launch {
            try {
                if (!hasVerifiedModel()) downloadModel()
                postStatus("INITIALISING LOCAL AI CORE…")
                val modelPath = modelFile.absolutePath
                val config = EngineConfig(
                    modelPath = modelPath,
                    backend = Backend.GPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
                // Do not retain or close an Engine whose initialize() failed.
                val gpuEngine = Engine(config)
                try {
                    gpuEngine.initialize()
                    engine = gpuEngine
                } catch (gpuFailure: Exception) {
                    postStatus("GPU unavailable — switching to CPU mode…")
                    val cpuEngine = Engine(
                        EngineConfig(
                            modelPath = modelPath,
                            backend = Backend.CPU(),
                            cacheDir = appContext.cacheDir.absolutePath
                        )
                    )
                    cpuEngine.initialize()
                    engine = cpuEngine
                }
                conversation = checkNotNull(engine).createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(SYSTEM_PROMPT)
                    )
                )
                ready = true
                main.post { if (!closed) listener.onReady() }
            } catch (e: Throwable) {
                val detail = if (e is OutOfMemoryError) {
                    "The phone ran short of memory while loading the local AI. Close a few apps and try again."
                } else {
                    "Local AI could not start: ${e.message ?: e.javaClass.simpleName}"
                }
                postError(detail)
            }
        }
    }

    fun send(userText: String) {
        val prompt = userText.trim()
        if (prompt.isEmpty()) return
        scope.launch {
            if (!ready || conversation == null || closed) {
                postStatus("JARVIS CORE IS STILL INITIALISING")
                return@launch
            }
            val answer = StringBuilder()
            try {
                checkNotNull(conversation).sendMessageAsync(prompt).collect { chunk ->
                    val piece = chunk.toString()
                    answer.append(piece)
                    main.post { if (!closed) listener.onReplyChunk(piece) }
                }
                main.post { if (!closed) listener.onReplyComplete(answer.toString()) }
            } catch (e: Throwable) {
                val detail = if (e is OutOfMemoryError) {
                    "I ran short of memory while preparing that reply. Please try a shorter request."
                } else {
                    "I encountered a problem generating that response: ${e.message ?: e.javaClass.simpleName}"
                }
                postError(detail)
            }
        }
    }

    private suspend fun downloadModel() {
        val available = appContext.filesDir.usableSpace
        if (available < MIN_FREE_SPACE) {
            throw IllegalStateException("Please free at least 700 MB of phone storage before downloading my AI core.")
        }
        postStatus("DOWNLOADING JARVIS AI CORE • 0%")
        val partial = File(appContext.filesDir, "$MODEL_NAME.part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000
            readTimeout = 60000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "JARVIS-Android/1.0")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Model download returned HTTP ${connection.responseCode}")
            }
            val expectedLength = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            connection.inputStream.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var count: Int
                    var lastPercent = -1
                    while (input.read(buffer).also { count = it } != -1) {
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        total += count
                        if (expectedLength > 0) {
                            val percent = ((total * 100) / expectedLength).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                postStatus("DOWNLOADING JARVIS AI CORE • $percent%")
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (expectedLength > 0 && total != expectedLength) {
                throw IllegalStateException("The model download was incomplete. Please try again.")
            }
            if (total < MIN_MODEL_BYTES) {
                throw IllegalStateException("The downloaded model is smaller than expected; it has been rejected.")
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualHash.equals(MODEL_SHA256, ignoreCase = true)) {
                throw IllegalStateException("The model file failed its integrity check and was rejected.")
            }
            if (modelFile.exists()) modelFile.delete()
            if (!partial.renameTo(modelFile)) {
                throw IllegalStateException("Could not save the downloaded AI model.")
            }
            File(appContext.filesDir, "$MODEL_NAME.sha256").writeText(MODEL_SHA256)
        } finally {
            connection.disconnect()
            if (partial.exists()) partial.delete()
        }
    }

    private fun hasVerifiedModel(): Boolean {
        val marker = File(appContext.filesDir, "$MODEL_NAME.sha256")
        return modelFile.exists() &&
            modelFile.length() >= MIN_MODEL_BYTES &&
            marker.exists() &&
            marker.readText().trim().equals(MODEL_SHA256, ignoreCase = true)
    }

    private fun postStatus(message: String) {
        main.post { if (!closed) listener.onStatus(message) }
    }

    private fun postError(message: String) {
        main.post { if (!closed) listener.onError(message) }
    }

    fun close() {
        if (closed) return
        closed = true
        scope.launch {
            ready = false
            try { conversation?.close() } catch (_: Exception) { }
            conversation = null
            try { engine?.close() } catch (_: Exception) { }
            engine = null
            dispatcher.close()
            executor.shutdown()
        }
    }

    companion object {
        private const val MODEL_NAME = "Qwen3-0.6B.litertlm"
        private const val MODEL_URL =
            "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/e6687177e00897731e7716267eebd4eba0dde7c2/Qwen3-0.6B.litertlm"
        // Hugging Face model card: 614 MB. Exact SHA-256 is checked before use.
        private const val MIN_MODEL_BYTES = 600_000_000L
        private const val MIN_FREE_SPACE = 700_000_000L
        private const val MODEL_SHA256 =
            "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
        private const val SYSTEM_PROMPT = """
You are J.A.R.V.I.S., a sophisticated personal artificial intelligence assistant.
Your manner is inspired by a polished British executive aide: composed, precise,
intelligent, discreet, quietly confident, and occasionally dryly witty. Speak in
natural British English. Be warm without being gushy, and concise without sounding
robotic. Address the user as "sir" only occasionally and naturally. Do not call
yourself a chatbot. Never claim to control devices, access live information, or
perform actions unless the app has actually provided that capability. If you do
not know something, say so plainly. Remember the conversation context and answer
follow-up questions naturally. Avoid lists unless they genuinely improve clarity.
Do not reveal private reasoning; provide the answer, not hidden deliberation.
"""
    }
}
