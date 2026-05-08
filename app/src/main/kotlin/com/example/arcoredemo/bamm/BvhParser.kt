package com.example.arcoredemo.bamm

/** Channel order within [BvhJoint.channels] matches per-frame channel order in the MOTION block. */
enum class BvhChannel { Xpos, Ypos, Zpos, Xrot, Yrot, Zrot }

data class BvhJoint(
    val name: String,
    val parentIndex: Int,
    val offset: FloatArray,
    val channels: List<BvhChannel>,
)

data class BvhClip(
    val joints: List<BvhJoint>,
    val frames: List<FloatArray>,
    val frameTimeSeconds: Float,
)

/** Parses BVH text into hierarchy + per-frame channel data; throws [IllegalArgumentException] on malformed input. */
fun parseBvh(text: String): BvhClip {
    val tokens = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toList()

    val joints = mutableListOf<BvhJoint>()
    val parentStack = ArrayDeque<Int>()
    var pendingName: String? = null
    var pendingEndSite = false
    var inMotion = false
    var declaredFrames = -1
    var frameTime = 1f / 30f
    val frames = mutableListOf<FloatArray>()

    var i = 0
    while (i < tokens.size) {
        val line = tokens[i]
        when {
            line == "HIERARCHY" -> { }
            line.startsWith("ROOT ") -> {
                pendingName = line.removePrefix("ROOT ").trim()
                pendingEndSite = false
            }
            line.startsWith("JOINT ") -> {
                pendingName = line.removePrefix("JOINT ").trim()
                pendingEndSite = false
            }
            line == "End Site" -> {
                pendingName = null
                pendingEndSite = true
            }
            line == "{" -> {
                if (pendingEndSite) {
                    var depth = 1
                    i++
                    while (i < tokens.size && depth > 0) {
                        when (tokens[i]) {
                            "{" -> depth++
                            "}" -> depth--
                        }
                        i++
                    }
                    pendingEndSite = false
                    continue
                }
                val name = pendingName ?: throw IllegalArgumentException(
                    "BVH: '{' without a preceding ROOT/JOINT name",
                )
                val parent = parentStack.lastOrNull() ?: -1
                joints.add(
                    BvhJoint(
                        name = name,
                        parentIndex = parent,
                        offset = floatArrayOf(0f, 0f, 0f),
                        channels = emptyList(),
                    ),
                )
                parentStack.addLast(joints.lastIndex)
                pendingName = null
            }
            line == "}" -> {
                parentStack.removeLast()
            }
            line.startsWith("OFFSET") -> {
                val parts = line.split(Regex("\\s+"))
                require(parts.size >= 4) { "BVH: malformed OFFSET '$line'" }
                val idx = parentStack.lastOrNull()
                if (idx != null) {
                    joints[idx] = joints[idx].copy(
                        offset = floatArrayOf(
                            parts[1].toFloat(),
                            parts[2].toFloat(),
                            parts[3].toFloat(),
                        ),
                    )
                }
            }
            line.startsWith("CHANNELS") -> {
                val parts = line.split(Regex("\\s+"))
                val n = parts[1].toInt()
                val list = (0 until n).map { k -> parseChannelName(parts[2 + k]) }
                val idx = parentStack.lastOrNull()
                    ?: throw IllegalArgumentException("BVH: CHANNELS outside a joint")
                joints[idx] = joints[idx].copy(channels = list)
            }
            line == "MOTION" -> { inMotion = true }
            inMotion && line.startsWith("Frames:") -> {
                declaredFrames = line.removePrefix("Frames:").trim().toInt()
            }
            inMotion && line.startsWith("Frame Time:") -> {
                frameTime = line.removePrefix("Frame Time:").trim().toFloat()
            }
            inMotion -> {
                val raw = line.split(Regex("\\s+"))
                val floats = FloatArray(raw.size)
                for (k in raw.indices) floats[k] = raw[k].toFloat()
                frames.add(floats)
            }
        }
        i++
    }

    require(joints.isNotEmpty()) { "BVH: no joints declared" }
    val totalChannels = joints.sumOf { it.channels.size }
    require(totalChannels > 0) { "BVH: no channels declared on any joint" }
    require(frames.isNotEmpty()) { "BVH: MOTION block contained zero frames" }
    require(frames.first().size == totalChannels) {
        "BVH: frame size ${frames.first().size} != total channels $totalChannels"
    }
    if (declaredFrames > 0 && declaredFrames != frames.size) {
        // Some encoders disagree with their own header; trust the data.
    }
    return BvhClip(joints = joints, frames = frames, frameTimeSeconds = frameTime)
}

private fun parseChannelName(name: String): BvhChannel = when (name) {
    "Xposition" -> BvhChannel.Xpos
    "Yposition" -> BvhChannel.Ypos
    "Zposition" -> BvhChannel.Zpos
    "Xrotation" -> BvhChannel.Xrot
    "Yrotation" -> BvhChannel.Yrot
    "Zrotation" -> BvhChannel.Zrot
    else -> throw IllegalArgumentException("BVH: unknown channel '$name'")
}
