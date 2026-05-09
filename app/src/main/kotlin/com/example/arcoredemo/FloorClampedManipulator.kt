package com.example.arcoredemo

import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator
import io.github.sceneview.math.Transform
import kotlin.math.sqrt

/** Clamps the orbit camera inside the stage bounds. */
class FloorClampedManipulator(
    private val delegate: CameraManipulator,
    private val minEyeY: Float,
    private val maxEyeY: Float = Float.MAX_VALUE,
    private val minOrbitRadius: Float = 0f,
    private val maxOrbitRadius: Float = Float.MAX_VALUE,
    private val orbitTarget: Float3 = Float3(),
    private val minEyeX: Float = -Float.MAX_VALUE,
    private val maxEyeX: Float = Float.MAX_VALUE,
    private val minEyeZ: Float = -Float.MAX_VALUE,
    private val maxEyeZ: Float = Float.MAX_VALUE,
) : CameraManipulator {
    private var lastSafe: Transform = delegate.getTransform()

    override fun setViewport(width: Int, height: Int) = delegate.setViewport(width, height)
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = delegate.grabBegin(x, y, strafe)
    override fun grabUpdate(x: Int, y: Int) = delegate.grabUpdate(x, y)
    override fun grabEnd() = delegate.grabEnd()
    override fun scrollBegin(x: Int, y: Int, separation: Float) =
        delegate.scrollBegin(x, y, separation)
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) =
        delegate.scrollUpdate(x, y, prevSeparation, currSeparation)
    override fun scrollEnd() = delegate.scrollEnd()
    override fun update(deltaTime: Float) = delegate.update(deltaTime)

    override fun getTransform(): Transform {
        val t = delegate.getTransform()
        val eye = t.translation
        val dx = eye.x - orbitTarget.x
        val dy = eye.y - orbitTarget.y
        val dz = eye.z - orbitTarget.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        val ok = eye.y in minEyeY..maxEyeY &&
            eye.x in minEyeX..maxEyeX &&
            eye.z in minEyeZ..maxEyeZ &&
            dist in minOrbitRadius..maxOrbitRadius
        return if (ok) {
            lastSafe = t
            t
        } else {
            lastSafe
        }
    }
}
