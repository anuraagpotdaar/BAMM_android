package com.example.arcoredemo.bamm

import java.util.concurrent.atomic.AtomicReference

/** Common surface over BAMM backends; concrete sessions populate [pendingFrame]. */
interface MotionSource {
    val pendingFrame: AtomicReference<JointFrame?>
    val state: State
    val lastError: String?

    fun start(text: String)
    fun updateText(text: String)
    fun reset()
    fun shutdown()
    fun clearError()

    enum class State { Idle, Streaming, Stopped, Error }
}
