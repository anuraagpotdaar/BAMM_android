package com.example.arcoredemo.bamm

import kotlin.math.cos
import kotlin.math.sin

private val BAMM_HUMANML3D_NAMES: List<String> = listOf(
    "Hips",
    "LeftUpLeg", "RightUpLeg",
    "Spine",
    "LeftLeg", "RightLeg",
    "Spine1",
    "LeftFoot", "RightFoot",
    "Spine2",
    "LeftToe", "RightToe",
    "Neck",
    "LeftShoulder", "RightShoulder",
    "Head",
    "LeftArm", "RightArm",
    "LeftForeArm", "RightForeArm",
    "LeftHand", "RightHand",
)

private val MMM_HUMANML3D_NAMES: List<String> = listOf(
    "Pelvis",
    "Left_hip", "Right_hip",
    "Spine1",
    "Left_knee", "Right_knee",
    "Spine2",
    "Left_ankle", "Right_ankle",
    "Spine3",
    "Left_foot", "Right_foot",
    "Neck",
    "Left_collar", "Right_collar",
    "Head",
    "Left_shoulder", "Right_shoulder",
    "Left_elbow", "Right_elbow",
    "Left_wrist", "Right_wrist",
)

fun bvhToHumanML3DFrames(clip: BvhClip): List<JointFrame> {
    val full = bvhToJointFrames(clip)
    val nameToIndex = HashMap<String, Int>(clip.joints.size * 2)
    clip.joints.forEachIndexed { i, j -> nameToIndex.putIfAbsent(j.name, i) }

    val names = pickHumanML3DNames(nameToIndex.keys)
    val pickIndex = IntArray(22)
    for (k in 0 until 22) {
        val match = nameToIndex[names[k]] ?: throw IllegalArgumentException(
            "BVH missing required joint '${names[k]}' " +
                "(detected style=${if (names === BAMM_HUMANML3D_NAMES) "BAMM" else "MMM"}, " +
                "have: ${clip.joints.map { it.name }})",
        )
        pickIndex[k] = match
    }

    val out = ArrayList<JointFrame>(full.size)
    for (frame in full) {
        val src = frame.xyz
        val dst = FloatArray(66)
        for (k in 0 until 22) {
            val s = pickIndex[k] * 3
            dst[k * 3] = src[s]
            dst[k * 3 + 1] = src[s + 1]
            dst[k * 3 + 2] = src[s + 2]
        }
        pitchToeDown(dst, ankleIdx = 7, toeIdx = 10)
        pitchToeDown(dst, ankleIdx = 8, toeIdx = 11)
        out.add(JointFrame(dst))
    }
    return out
}

private const val FOOT_PITCH_DEG: Float = 35f

private fun pitchToeDown(xyz: FloatArray, ankleIdx: Int, toeIdx: Int) {
    val aBase = ankleIdx * 3
    val tBase = toeIdx * 3
    val dx = xyz[tBase] - xyz[aBase]
    val dy = xyz[tBase + 1] - xyz[aBase + 1]
    val dz = xyz[tBase + 2] - xyz[aBase + 2]
    val r = (FOOT_PITCH_DEG * Math.PI / 180.0).toFloat()
    val c = kotlin.math.cos(r)
    val s = kotlin.math.sin(r)
    val ny = c * dy - s * dz
    val nz = s * dy + c * dz
    xyz[tBase] = xyz[aBase] + dx
    xyz[tBase + 1] = xyz[aBase + 1] + ny
    xyz[tBase + 2] = xyz[aBase + 2] + nz
}

private fun pickHumanML3DNames(names: Set<String>): List<String> {
    if ("Pelvis" in names && "Left_hip" in names) return MMM_HUMANML3D_NAMES
    if ("Hips" in names && "LeftUpLeg" in names) return BAMM_HUMANML3D_NAMES
    return BAMM_HUMANML3D_NAMES
}

fun bvhToJointFrames(clip: BvhClip): List<JointFrame> {
    val n = clip.joints.size
    val out = ArrayList<JointFrame>(clip.frames.size)

    val worldRot = Array(n) { FloatArray(9) }
    val worldPos = Array(n) { FloatArray(3) }
    val localRot = FloatArray(9)
    val tmpRot = FloatArray(9)
    val localPos = FloatArray(3)

    val channelStarts = IntArray(n)
    var running = 0
    for (i in 0 until n) {
        channelStarts[i] = running
        running += clip.joints[i].channels.size
    }

    for (frame in clip.frames) {
        for (i in 0 until n) {
            val joint = clip.joints[i]
            val cs = channelStarts[i]

            localPos[0] = joint.offset[0]
            localPos[1] = joint.offset[1]
            localPos[2] = joint.offset[2]
            identity(localRot)

            for ((k, ch) in joint.channels.withIndex()) {
                val v = frame[cs + k]
                when (ch) {
                    BvhChannel.Xpos -> localPos[0] += v
                    BvhChannel.Ypos -> localPos[1] += v
                    BvhChannel.Zpos -> localPos[2] += v
                    BvhChannel.Xrot -> {
                        rotX(tmpRot, degToRad(v))
                        mul3x3(localRot, tmpRot, localRot)
                    }
                    BvhChannel.Yrot -> {
                        rotY(tmpRot, degToRad(v))
                        mul3x3(localRot, tmpRot, localRot)
                    }
                    BvhChannel.Zrot -> {
                        rotZ(tmpRot, degToRad(v))
                        mul3x3(localRot, tmpRot, localRot)
                    }
                }
            }

            if (joint.parentIndex < 0) {
                System.arraycopy(localRot, 0, worldRot[i], 0, 9)
                worldPos[i][0] = localPos[0]
                worldPos[i][1] = localPos[1]
                worldPos[i][2] = localPos[2]
            } else {
                val pr = worldRot[joint.parentIndex]
                val pp = worldPos[joint.parentIndex]
                mul3x3(pr, localRot, worldRot[i])
                val tx = pr[0] * localPos[0] + pr[1] * localPos[1] + pr[2] * localPos[2]
                val ty = pr[3] * localPos[0] + pr[4] * localPos[1] + pr[5] * localPos[2]
                val tz = pr[6] * localPos[0] + pr[7] * localPos[1] + pr[8] * localPos[2]
                worldPos[i][0] = pp[0] + tx
                worldPos[i][1] = pp[1] + ty
                worldPos[i][2] = pp[2] + tz
            }
        }

        val xyz = FloatArray(n * 3)
        for (i in 0 until n) {
            xyz[i * 3] = worldPos[i][0]
            xyz[i * 3 + 1] = worldPos[i][1]
            xyz[i * 3 + 2] = worldPos[i][2]
        }
        out.add(JointFrame(xyz))
    }
    return out
}

private fun degToRad(d: Float): Float = (d * Math.PI / 180.0).toFloat()

// 3x3 matrices are row-major.

private fun identity(m: FloatArray) {
    m[0] = 1f; m[1] = 0f; m[2] = 0f
    m[3] = 0f; m[4] = 1f; m[5] = 0f
    m[6] = 0f; m[7] = 0f; m[8] = 1f
}

private fun rotX(m: FloatArray, r: Float) {
    val c = cos(r); val s = sin(r)
    m[0] = 1f; m[1] = 0f; m[2] = 0f
    m[3] = 0f; m[4] = c;  m[5] = -s
    m[6] = 0f; m[7] = s;  m[8] = c
}

private fun rotY(m: FloatArray, r: Float) {
    val c = cos(r); val s = sin(r)
    m[0] = c;  m[1] = 0f; m[2] = s
    m[3] = 0f; m[4] = 1f; m[5] = 0f
    m[6] = -s; m[7] = 0f; m[8] = c
}

private fun rotZ(m: FloatArray, r: Float) {
    val c = cos(r); val s = sin(r)
    m[0] = c; m[1] = -s; m[2] = 0f
    m[3] = s; m[4] = c;  m[5] = 0f
    m[6] = 0f; m[7] = 0f; m[8] = 1f
}

/** `out = a * b`; aliasing `out` with `a` or `b` is safe. */
private fun mul3x3(a: FloatArray, b: FloatArray, out: FloatArray) {
    val a0 = a[0]; val a1 = a[1]; val a2 = a[2]
    val a3 = a[3]; val a4 = a[4]; val a5 = a[5]
    val a6 = a[6]; val a7 = a[7]; val a8 = a[8]
    val b0 = b[0]; val b1 = b[1]; val b2 = b[2]
    val b3 = b[3]; val b4 = b[4]; val b5 = b[5]
    val b6 = b[6]; val b7 = b[7]; val b8 = b[8]
    out[0] = a0 * b0 + a1 * b3 + a2 * b6
    out[1] = a0 * b1 + a1 * b4 + a2 * b7
    out[2] = a0 * b2 + a1 * b5 + a2 * b8
    out[3] = a3 * b0 + a4 * b3 + a5 * b6
    out[4] = a3 * b1 + a4 * b4 + a5 * b7
    out[5] = a3 * b2 + a4 * b5 + a5 * b8
    out[6] = a6 * b0 + a7 * b3 + a8 * b6
    out[7] = a6 * b1 + a7 * b4 + a8 * b7
    out[8] = a6 * b2 + a7 * b5 + a8 * b8
}
