package com.example.arcoredemo.bamm

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

/** One-shot generate then loop frames against the hosted BAMM_API service. */
class HostedBammSession(
    private val client: HostedBammClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob()),
) : MotionSource {

    override val pendingFrame = AtomicReference<JointFrame?>(null)

    override var state: MotionSource.State by mutableStateOf(MotionSource.State.Idle)
        private set

    override var lastError: String? by mutableStateOf<String?>(null)
        private set

    @Volatile private var clip: List<JointFrame>? = null
    @Volatile private var clipFrameDelayMs: Long = 1000L / 30L
    private val clipIndex = AtomicInteger(0)

    private var generateJob: Job? = null
    private var playbackJob: Job? = null

    override fun start(text: String) {
        val prev = generateJob
        generateJob = scope.launch {
            prev?.cancelAndJoin()
            try {
                val result = client.generateMotion(listOf(text.trim()))
                result.fold(
                    onSuccess = { bvh ->
                        val parsed = runCatching { parseBvh(bvh) }
                            .getOrElse { e ->
                                onGenerateFailure("Parse BVH", e)
                                return@fold
                            }
                        val frames = runCatching { bvhToHumanML3DFrames(parsed) }
                            .getOrElse { e ->
                                onGenerateFailure("FK", e)
                                return@fold
                            }
                        if (frames.isEmpty()) {
                            onGenerateFailure("FK", IllegalStateException("0 frames after FK"))
                            return@fold
                        }
                        if (frames.first().xyz.size != 66) {
                            onGenerateFailure(
                                "FK",
                                IllegalStateException(
                                    "expected 66 floats per frame, got ${frames.first().xyz.size}",
                                ),
                            )
                            return@fold
                        }
                        clip = frames
                        clipFrameDelayMs = max(16L, (parsed.frameTimeSeconds * 1000f).toLong())
                        clipIndex.set(0)
                        lastError = null
                        state = MotionSource.State.Streaming
                        ensurePlaybackRunning()
                    },
                    onFailure = { e -> onGenerateFailure("Generate", e) },
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                onGenerateFailure("Generate", e)
            }
        }
    }

    override fun updateText(text: String) = start(text)

    override fun reset() {
        generateJob?.cancel()
        playbackJob?.cancel()
        clip = null
        clipIndex.set(0)
        pendingFrame.set(null)
        state = MotionSource.State.Stopped
    }

    override fun shutdown() {
        reset()
        scope.cancel()
    }

    override fun clearError() { lastError = null }

    private fun onGenerateFailure(action: String, err: Throwable) {
        Log.w(TAG, "$action failed", err)
        // Keep any existing clip playing; only error out when we never had one.
        if (clip == null) {
            state = MotionSource.State.Error
        }
        lastError = humanize(action, err)
    }

    private fun ensurePlaybackRunning() {
        if (playbackJob?.isActive == true) return
        playbackJob = scope.launch {
            while (isActive) {
                val current = clip
                if (current != null && current.isNotEmpty()) {
                    val idx = clipIndex.getAndIncrement() % current.size
                    pendingFrame.set(current[idx])
                }
                delay(clipFrameDelayMs)
            }
        }
    }

    private companion object {
        const val TAG = "HostedBammSession"

        fun humanize(action: String, t: Throwable): String {
            val msg = t.message ?: t.javaClass.simpleName
            return when {
                msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("Failed to connect", ignoreCase = true) ->
                    "$action — hosted service not reachable. Check the Modal URL."
                msg.contains("timeout", ignoreCase = true) ->
                    "$action — hosted service timed out (cold start can take ~30s)."
                msg.contains("HTTP 5", ignoreCase = true) ->
                    "$action — server error: $msg"
                else -> "$action failed: $msg"
            }
        }
    }
}
