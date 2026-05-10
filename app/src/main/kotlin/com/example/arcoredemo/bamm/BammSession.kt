package com.example.arcoredemo.bamm

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Streaming generation session against the BAMM Flask backend. */
class BammSession(
    private val client: BammClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob()),
) : MotionSource {
    val sessionId: String = UUID.randomUUID().toString()
    override val pendingFrame = AtomicReference<JointFrame?>(null)

    override var state: MotionSource.State by mutableStateOf(MotionSource.State.Idle)
        private set

    override var lastError: String? by mutableStateOf<String?>(null)
        private set

    private var pollJob: Job? = null
    private val frameQueue = ArrayDeque<JointFrame>()
    private val queueLock = Any()

    override fun start(text: String) {
        scope.launch { startOrOverride(text, retryDepth = 0) }
        synchronized(queueLock) { frameQueue.clear() }
    }

    override fun updateText(text: String) = start(text)

    private suspend fun startOrOverride(text: String, retryDepth: Int) {
        if (state == MotionSource.State.Streaming) {
            client.updateText(sessionId, text)
                .onSuccess { lastError = null }
                .onFailure { err ->
                    if (retryDepth == 0 && (isAlreadyRunning(err) || isNotActive(err))) {
                        client.reset(sessionId)
                        state = MotionSource.State.Idle
                        startOrOverride(text, retryDepth + 1)
                    } else {
                        state = MotionSource.State.Error
                        lastError = humanize("Update text", err)
                        Log.w(TAG, "updateText failed", err)
                    }
                }
            return
        }

        client.start(sessionId, text)
            .onSuccess {
                state = MotionSource.State.Streaming
                lastError = null
                if (pollJob?.isActive != true) {
                    startPolling()
                    startPlayback()
                }
            }
            .onFailure { err ->
                when {
                    isAlreadyRunning(err) -> {
                        state = MotionSource.State.Streaming
                        lastError = null
                        if (pollJob?.isActive != true) {
                            startPolling()
                            startPlayback()
                        }
                        client.updateText(sessionId, text).onFailure {
                            Log.w(TAG, "post-takeover updateText failed", it)
                        }
                    }
                    retryDepth == 0 && (isConflict(err) || isNotActive(err)) -> {
                        client.reset(sessionId)
                        startOrOverride(text, retryDepth + 1)
                    }
                    else -> {
                        state = MotionSource.State.Error
                        lastError = humanize("Start", err)
                        Log.w(TAG, "start failed", err)
                    }
                }
            }
    }

    override fun reset() {
        scope.launch {
            client.reset(sessionId).onFailure { Log.w(TAG, "reset failed", it) }
        }
        scope.coroutineContext.cancelChildren()
        synchronized(queueLock) { frameQueue.clear() }
        pendingFrame.set(null)
        state = MotionSource.State.Stopped
    }

    override fun shutdown() {
        reset()
        scope.cancel()
    }

    override fun clearError() { lastError = null }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var consecutiveFailures = 0
            while (isActive && state == MotionSource.State.Streaming) {
                var result = client.getFrame(sessionId, count = 8)
                if (result.isFailure) {
                    delay(120)
                    result = client.getFrame(sessionId, count = 8)
                }
                result
                    .onSuccess { frames ->
                        consecutiveFailures = 0
                        if (lastError != null) lastError = null
                        if (frames.isNotEmpty()) {
                            synchronized(queueLock) { frameQueue.addAll(frames) }
                        }
                    }
                    .onFailure {
                        consecutiveFailures++
                        Log.w(TAG, "getFrame failed (#$consecutiveFailures): ${it.message}", it)
                        if (consecutiveFailures >= 6) {
                            lastError = humanize("Server stream", it)
                            state = MotionSource.State.Error
                        }
                    }
                delay(80)
            }
        }
    }

    private fun startPlayback() {
        scope.launch {
            val frameMs = 1000L / 30
            while (isActive && state == MotionSource.State.Streaming) {
                val next = synchronized(queueLock) {
                    if (frameQueue.isNotEmpty()) frameQueue.removeFirst() else null
                }
                if (next != null) pendingFrame.set(next)
                delay(frameMs)
            }
        }
    }

    private companion object {
        const val TAG = "BammSession"

        fun isAlreadyRunning(t: Throwable): Boolean {
            val m = t.message.orEmpty()
            return m.contains("already running", ignoreCase = true) ||
                (m.contains("HTTP 400") && m.contains("Generation", ignoreCase = true))
        }

        fun isConflict(t: Throwable): Boolean {
            val m = t.message.orEmpty()
            return m.contains("HTTP 409") ||
                m.contains("Another session is already generating", ignoreCase = true)
        }

        fun isNotActive(t: Throwable): Boolean {
            val m = t.message.orEmpty()
            return m.contains("HTTP 403") ||
                m.contains("Not the active session", ignoreCase = true)
        }

        fun humanize(action: String, t: Throwable): String {
            val msg = t.message ?: t.javaClass.simpleName
            return when {
                msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("Failed to connect", ignoreCase = true) ->
                    "$action — server not reachable. Run BAMM and `adb reverse tcp:7860 tcp:7860`."
                msg.contains("timeout", ignoreCase = true) ->
                    "$action — server timed out."
                msg.contains("HTTP 5", ignoreCase = true) ->
                    "$action — server error: $msg"
                else -> "$action failed: $msg"
            }
        }
    }
}
