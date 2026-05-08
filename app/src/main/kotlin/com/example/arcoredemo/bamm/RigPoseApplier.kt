package com.example.arcoredemo.bamm

import android.util.Log
import com.google.android.filament.gltfio.FilamentInstance
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.model.engine
import kotlin.math.abs
import kotlin.math.sqrt

/** Drives a rigged humanoid [FilamentInstance] from 22-joint HumanML3D frames using aim-at-child rotation. */
class RigPoseApplier private constructor(
    private val modelInstance: FilamentInstance,
    private val bones: Array<BoneBind?>,
    private val updateSpecs: List<UpdateSpec>,
    private val yawSpec: YawSpec?,
    private val rootBind: RootBind,
    private val bindHipsOffset: Float3,
    /** World rotation of joint 0's scene-graph parent; threaded through bind math so skin inverseBindMatrices stay valid. */
    private val parentWorldRot: Quaternion,
    /** Metres to lift the model so feet sit on the floor; 0 for shipped rigs. */
    val hipsLift: Float,
    val isReady: Boolean,
) {
    private val engine get() = modelInstance.engine
    private val tm get() = engine.transformManager

    /** Frame must be 66 floats (22 joints x XYZ). */
    fun apply(frame: JointFrame) {
        if (!isReady) return
        val xyz = frame.xyz
        if (xyz.size != 66) return

        val currentWorldQuat = arrayOfNulls<Quaternion>(22)

        val j0 = Float3(xyz[0], xyz[1], xyz[2])
        val rootT = Float3(
            j0.x - bindHipsOffset.x,
            j0.y - bindHipsOffset.y,
            j0.z - bindHipsOffset.z,
        )
        val rootMat = composeTRS(rootT, rootBind.bindRotation, rootBind.bindScale)
        tm.setTransform(rootBind.instance, rootMat)

        val parentWorldRotInv = inverse(parentWorldRot)
        val yaw = yawSpec
        val pelvis = bones[0]
        if (yaw != null && pelvis != null) {
            val jl = readJoint(xyz, yaw.leftJoint)
            val jr = readJoint(xyz, yaw.rightJoint)
            val live = Float3(jr.x - jl.x, 0f, jr.z - jl.z)
            val lenSq = live.x * live.x + live.y * live.y + live.z * live.z
            val newWorld = if (lenSq < 1e-8f) {
                pelvis.bindWorldQuat
            } else {
                val s = 1f / sqrt(lenSq)
                val liveDir = Float3(live.x * s, live.y * s, live.z * s)
                val yawDelta = quatFromUnitVectors(yaw.bindRightXZ, liveDir)
                yawDelta * pelvis.bindWorldQuat
            }
            val newLocal = parentWorldRotInv * newWorld
            val mat = composeTRS(pelvis.bindLocalTranslation, newLocal, pelvis.bindLocalScale)
            tm.setTransform(pelvis.instance, mat)
            currentWorldQuat[0] = newWorld
        } else if (pelvis != null) {
            currentWorldQuat[0] = pelvis.bindWorldQuat
        }

        // Parents must be updated before children.
        for (spec in updateSpecs) {
            val jOwn = readJoint(xyz, spec.own)
            val jTgt = readJoint(xyz, spec.target)
            val rx = jTgt.x - jOwn.x
            val ry = jTgt.y - jOwn.y
            val rz = jTgt.z - jOwn.z
            val lenSq = rx * rx + ry * ry + rz * rz
            if (lenSq < 1e-8f) {
                if (currentWorldQuat[spec.own] == null) {
                    currentWorldQuat[spec.own] = spec.bone.bindWorldQuat
                }
                continue
            }
            val s = 1f / sqrt(lenSq)
            val dirWorld = Float3(rx * s, ry * s, rz * s)
            val parentJoint = SKELETON_PARENT[spec.own]
            val parentWorld = (if (parentJoint >= 0) currentWorldQuat[parentJoint] else null)
                ?: bones[parentJoint.coerceAtLeast(0)]?.bindWorldQuat
                ?: identity()
            val parentInv = inverse(parentWorld)
            val dirInParent = rotate(parentInv, dirWorld)
            val delta = quatFromUnitVectors(spec.bindDirInParent, dirInParent)
            val newLocal = delta * spec.bindLocalQuat
            val mat = composeTRS(spec.bone.bindLocalTranslation, newLocal, spec.bone.bindLocalScale)
            tm.setTransform(spec.bone.instance, mat)
            currentWorldQuat[spec.own] = parentWorld * newLocal
        }
    }

    private data class BoneBind(
        val entity: Int,
        val instance: Int,
        val bindLocalTranslation: Float3,
        val bindLocalRotation: Quaternion,
        val bindLocalScale: Float3,
        val bindWorldQuat: Quaternion,
    )

    private data class RootBind(
        val entity: Int,
        val instance: Int,
        val bindTranslation: Float3,
        val bindRotation: Quaternion,
        val bindScale: Float3,
    )

    private data class UpdateSpec(
        val own: Int,
        val target: Int,
        val bone: BoneBind,
        val bindDirInParent: Float3,
        val bindLocalQuat: Quaternion,
    )

    private data class YawSpec(
        val bone: BoneBind,
        val leftJoint: Int,
        val rightJoint: Int,
        val bindRightXZ: Float3,
    )

    companion object {
        private const val TAG = "RigPoseApplier"

        fun forSmpl(modelInstance: FilamentInstance): RigPoseApplier =
            create(
                modelInstance,
                aliases = SMPL_ALIASES,
                rigName = "SMPL",
                hipsLift = 0.0f,
                parentWorldT = Float3(),
                parentWorldR = identity(),
                parentWorldS = Float3(1f, 1f, 1f),
            )

        /** Mixamo's Character node carries -90 X (Z-up to Y-up) and 0.01 scale (cm to m); threaded through bind math instead of baked. */
        fun forMixamo(modelInstance: FilamentInstance): RigPoseApplier {
            val tm = modelInstance.engine.transformManager
            val asset = modelInstance.asset
            var characterEntity = 0
            for (e in modelInstance.entities) {
                if (asset.getName(e) == "Character") { characterEntity = e; break }
            }
            val (parentT, parentR, parentS) = if (characterEntity != 0) {
                val mat = FloatArray(16)
                tm.getWorldTransform(tm.getInstance(characterEntity), mat)
                decompose(mat)
            } else {
                Triple(Float3(), identity(), Float3(1f, 1f, 1f))
            }
            Log.i(TAG, "Mixamo Character world rot=$parentR scale=$parentS trans=$parentT")
            return create(
                modelInstance,
                aliases = MIXAMO_ALIASES,
                rigName = "Mixamo",
                hipsLift = 0.0f,
                parentWorldT = parentT,
                parentWorldR = parentR,
                parentWorldS = parentS,
            )
        }

        private fun create(
            modelInstance: FilamentInstance,
            aliases: Array<Pair<Int, List<String>>>,
            rigName: String,
            hipsLift: Float,
            parentWorldT: Float3,
            parentWorldR: Quaternion,
            parentWorldS: Float3,
        ): RigPoseApplier {
            val asset = modelInstance.asset
            val tm = modelInstance.engine.transformManager

            val entitiesByName = mutableMapOf<String, Int>()
            for (entity in modelInstance.entities) {
                val name = asset.getName(entity) ?: continue
                entitiesByName[normalizeName(name)] = entity
            }
            val rootEntity = entitiesByName[normalizeName("root")]
                ?: entitiesByName[normalizeName("Character")]
                ?: entitiesByName[normalizeName("Pelvis")]
                ?: modelInstance.root
            val rootInstance = tm.getInstance(rootEntity)
            val tmpMat = FloatArray(16)

            val bones = arrayOfNulls<BoneBind>(22)
            for ((idx, aliasList) in aliases) {
                for (alias in aliasList) {
                    val key = normalizeName(alias)
                    val ent = entitiesByName[key] ?: entitiesByName[stripPrefix(key)] ?: continue
                    bones[idx] = BoneBind(
                        entity = ent,
                        instance = tm.getInstance(ent),
                        bindLocalTranslation = Float3(),
                        bindLocalRotation = identity(),
                        bindLocalScale = Float3(1f, 1f, 1f),
                        bindWorldQuat = identity(),
                    )
                    break
                }
            }
            val matched = (0 until 22).count { bones[it] != null }
            Log.i(TAG, "matched $matched/22 $rigName bones")

            tm.getTransform(rootInstance, tmpMat)
            val (rootT, rootR, rootS) = decompose(tmpMat)
            val rootBind = RootBind(rootEntity, rootInstance, rootT, rootR, rootS)

            if (matched < 18) {
                Log.w(TAG, "too few $rigName bones ($matched/22) — pose updates disabled")
                return RigPoseApplier(
                    modelInstance = modelInstance,
                    bones = bones,
                    updateSpecs = emptyList(),
                    yawSpec = null,
                    rootBind = rootBind,
                    bindHipsOffset = Float3(),
                    parentWorldRot = parentWorldR,
                    hipsLift = hipsLift,
                    isReady = false,
                )
            }

            for (i in 0 until 22) {
                val b = bones[i] ?: continue
                tm.getTransform(b.instance, tmpMat)
                val (t, r, s) = decompose(tmpMat)
                bones[i] = b.copy(
                    bindLocalTranslation = t,
                    bindLocalRotation = r,
                    bindLocalScale = s,
                )
            }

            val bindWorldQuats = arrayOfNulls<Quaternion>(22)
            bindWorldQuats[0] = parentWorldR * (bones[0]?.bindLocalRotation ?: identity())
            for (i in 1 until 22) {
                val parent = SKELETON_PARENT[i]
                val parentWorld = bindWorldQuats[parent]
                    ?: bones[parent]?.bindLocalRotation
                    ?: identity()
                bindWorldQuats[i] = parentWorld * (bones[i]?.bindLocalRotation ?: identity())
            }
            for (i in 0 until 22) {
                val b = bones[i] ?: continue
                bones[i] = b.copy(bindWorldQuat = bindWorldQuats[i] ?: identity())
            }

            val bindHipsOffset = worldPosAtBind(0, bones, parentWorldR, parentWorldS)

            val updateSpecs = mutableListOf<UpdateSpec>()
            for ((own, target) in UPDATE_ORDER) {
                val ownBone = bones[own] ?: continue
                val targetBone = bones[target] ?: continue
                val ownWorld = worldPosAtBind(own, bones, parentWorldR, parentWorldS)
                val targetWorld = worldPosAtBind(target, bones, parentWorldR, parentWorldS)
                val dx = targetWorld.x - ownWorld.x
                val dy = targetWorld.y - ownWorld.y
                val dz = targetWorld.z - ownWorld.z
                val lenSq = dx * dx + dy * dy + dz * dz
                if (lenSq < 1e-10f) continue
                val parentWorldQuat = if (own == 0) parentWorldR
                    else bones[SKELETON_PARENT[own]]?.bindWorldQuat ?: identity()
                val parentInv = inverse(parentWorldQuat)
                val dirWorld = Float3(dx, dy, dz)
                val dirInParent = normalizeOrZero(rotate(parentInv, dirWorld))
                updateSpecs += UpdateSpec(
                    own = own,
                    target = target,
                    bone = ownBone,
                    bindDirInParent = dirInParent,
                    bindLocalQuat = ownBone.bindLocalRotation,
                )
            }

            val yawSpec: YawSpec? = run {
                val pelvis = bones[0] ?: return@run null
                val l = bones[1] ?: return@run null
                val r = bones[2] ?: return@run null
                val lWorld = worldPosAtBind(1, bones, parentWorldR, parentWorldS)
                val rWorld = worldPosAtBind(2, bones, parentWorldR, parentWorldS)
                val dx = rWorld.x - lWorld.x
                val dz = rWorld.z - lWorld.z
                val lenSq = dx * dx + dz * dz
                if (lenSq < 1e-10f) null
                else YawSpec(
                    bone = pelvis,
                    leftJoint = 1,
                    rightJoint = 2,
                    bindRightXZ = normalizeOrZero(Float3(dx, 0f, dz)),
                )
            }

            return RigPoseApplier(
                modelInstance = modelInstance,
                bones = bones,
                updateSpecs = updateSpecs,
                yawSpec = yawSpec,
                rootBind = rootBind,
                bindHipsOffset = bindHipsOffset,
                parentWorldRot = parentWorldR,
                hipsLift = hipsLift,
                isReady = true,
            )
        }

        private val SKELETON_PARENT = intArrayOf(
            -1, 0, 0, 0,
            1, 2, 3,
            4, 5, 6,
            7, 8, 9,
            9, 9, 12,
            13, 14,
            16, 17,
            18, 19,
        )

        private val UPDATE_ORDER = arrayOf(
            3 to 6, 6 to 9, 9 to 12, 12 to 15,
            13 to 16, 16 to 18, 18 to 20,
            14 to 17, 17 to 19, 19 to 21,
            1 to 4, 4 to 7, 7 to 10,
            2 to 5, 5 to 8, 8 to 11,
        )

        private val SMPL_ALIASES: Array<Pair<Int, List<String>>> = arrayOf(
            0 to listOf("Pelvis"),
            1 to listOf("L_Hip", "left_hip"),
            2 to listOf("R_Hip", "right_hip"),
            3 to listOf("Spine1"),
            4 to listOf("L_Knee", "left_knee"),
            5 to listOf("R_Knee", "right_knee"),
            6 to listOf("Spine2"),
            7 to listOf("L_Ankle", "left_ankle"),
            8 to listOf("R_Ankle", "right_ankle"),
            9 to listOf("Spine3"),
            10 to listOf("L_Foot", "left_foot"),
            11 to listOf("R_Foot", "right_foot"),
            12 to listOf("Neck"),
            13 to listOf("L_Collar", "left_collar"),
            14 to listOf("R_Collar", "right_collar"),
            15 to listOf("Head"),
            16 to listOf("L_Shoulder", "left_shoulder"),
            17 to listOf("R_Shoulder", "right_shoulder"),
            18 to listOf("L_Elbow", "left_elbow"),
            19 to listOf("R_Elbow", "right_elbow"),
            20 to listOf("L_Wrist", "left_wrist"),
            21 to listOf("R_Wrist", "right_wrist"),
        )

        private val MIXAMO_ALIASES: Array<Pair<Int, List<String>>> = arrayOf(
            0 to listOf("mixamorig:Hips"),
            1 to listOf("mixamorig:LeftUpLeg"),
            2 to listOf("mixamorig:RightUpLeg"),
            3 to listOf("mixamorig:Spine"),
            4 to listOf("mixamorig:LeftLeg"),
            5 to listOf("mixamorig:RightLeg"),
            6 to listOf("mixamorig:Spine1"),
            7 to listOf("mixamorig:LeftFoot"),
            8 to listOf("mixamorig:RightFoot"),
            9 to listOf("mixamorig:Spine2"),
            10 to listOf("mixamorig:LeftToeBase"),
            11 to listOf("mixamorig:RightToeBase"),
            12 to listOf("mixamorig:Neck"),
            13 to listOf("mixamorig:LeftShoulder"),
            14 to listOf("mixamorig:RightShoulder"),
            15 to listOf("mixamorig:Head"),
            16 to listOf("mixamorig:LeftArm"),
            17 to listOf("mixamorig:RightArm"),
            18 to listOf("mixamorig:LeftForeArm"),
            19 to listOf("mixamorig:RightForeArm"),
            20 to listOf("mixamorig:LeftHand"),
            21 to listOf("mixamorig:RightHand"),
        )

        private fun normalizeName(s: String): String =
            s.lowercase().replace(Regex("[:._/\\\\\\[\\]\\s-]"), "")

        private fun stripPrefix(s: String): String {
            for (p in arrayOf("mavg", "mixamorig", "bone", "smpl", "b")) {
                if (s.startsWith(p) && s.length > p.length) return s.substring(p.length)
            }
            return s
        }

        private fun identity() = Quaternion(0f, 0f, 0f, 1f)

        /** Bind-pose world position of joint [idx]; translation seeded at zero since callers handle offsets. */
        private fun worldPosAtBind(
            idx: Int,
            bones: Array<BoneBind?>,
            parentR: Quaternion = identity(),
            parentS: Float3 = Float3(1f, 1f, 1f),
        ): Float3 {
            val chain = mutableListOf<Int>()
            var cur = idx
            while (cur != -1) {
                chain.add(0, cur)
                cur = if (cur == 0) -1 else SKELETON_PARENT[cur]
            }
            var px = 0f; var py = 0f; var pz = 0f
            var qx = parentR.x; var qy = parentR.y; var qz = parentR.z; var qw = parentR.w
            var sx = parentS.x; var sy = parentS.y; var sz = parentS.z
            for (joint in chain) {
                val b = bones[joint] ?: return Float3(px, py, pz)
                val scaled = Float3(
                    b.bindLocalTranslation.x * sx,
                    b.bindLocalTranslation.y * sy,
                    b.bindLocalTranslation.z * sz,
                )
                val r = rotate(Quaternion(qx, qy, qz, qw), scaled)
                px += r.x; py += r.y; pz += r.z
                val nq = Quaternion(qx, qy, qz, qw) * b.bindLocalRotation
                qx = nq.x; qy = nq.y; qz = nq.z; qw = nq.w
                sx *= b.bindLocalScale.x; sy *= b.bindLocalScale.y; sz *= b.bindLocalScale.z
            }
            return Float3(px, py, pz)
        }

        private fun normalizeOrZero(v: Float3): Float3 {
            val ls = v.x * v.x + v.y * v.y + v.z * v.z
            if (ls < 1e-12f) return Float3()
            val s = 1f / sqrt(ls)
            return Float3(v.x * s, v.y * s, v.z * s)
        }

        private fun inverse(q: Quaternion): Quaternion =
            Quaternion(-q.x, -q.y, -q.z, q.w)

        private fun rotate(q: Quaternion, v: Float3): Float3 {
            val qx = q.x; val qy = q.y; val qz = q.z; val qw = q.w
            val tx = 2f * (qy * v.z - qz * v.y)
            val ty = 2f * (qz * v.x - qx * v.z)
            val tz = 2f * (qx * v.y - qy * v.x)
            return Float3(
                v.x + qw * tx + (qy * tz - qz * ty),
                v.y + qw * ty + (qz * tx - qx * tz),
                v.z + qw * tz + (qx * ty - qy * tx),
            )
        }

        private fun quatFromUnitVectors(from: Float3, to: Float3): Quaternion {
            var r = from.x * to.x + from.y * to.y + from.z * to.z + 1f
            val qx: Float; val qy: Float; val qz: Float; val qw: Float
            if (r < 1e-6f) {
                r = 0f
                if (abs(from.x) > abs(from.z)) {
                    qx = -from.y; qy = from.x; qz = 0f; qw = r
                } else {
                    qx = 0f; qy = -from.z; qz = from.y; qw = r
                }
            } else {
                qx = from.y * to.z - from.z * to.y
                qy = from.z * to.x - from.x * to.z
                qz = from.x * to.y - from.y * to.x
                qw = r
            }
            val n = sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
            return if (n < 1e-12f) identity()
            else Quaternion(qx / n, qy / n, qz / n, qw / n)
        }

        private fun composeTRS(t: Float3, q: Quaternion, s: Float3): FloatArray {
            val xx = q.x * q.x; val yy = q.y * q.y; val zz = q.z * q.z
            val xy = q.x * q.y; val xz = q.x * q.z; val yz = q.y * q.z
            val wx = q.w * q.x; val wy = q.w * q.y; val wz = q.w * q.z
            val sx = s.x; val sy = s.y; val sz = s.z
            return floatArrayOf(
                sx * (1f - 2f * (yy + zz)),  sx * (2f * (xy + wz)),       sx * (2f * (xz - wy)),       0f,
                sy * (2f * (xy - wz)),       sy * (1f - 2f * (xx + zz)),  sy * (2f * (yz + wx)),       0f,
                sz * (2f * (xz + wy)),       sz * (2f * (yz - wx)),       sz * (1f - 2f * (xx + yy)),  0f,
                t.x, t.y, t.z, 1f,
            )
        }

        private fun decompose(m: FloatArray): Triple<Float3, Quaternion, Float3> {
            val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
            val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6])
            val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10])
            val rsx = if (sx == 0f) 0f else 1f / sx
            val rsy = if (sy == 0f) 0f else 1f / sy
            val rsz = if (sz == 0f) 0f else 1f / sz
            val r00 = m[0] * rsx; val r01 = m[4] * rsy; val r02 = m[8] * rsz
            val r10 = m[1] * rsx; val r11 = m[5] * rsy; val r12 = m[9] * rsz
            val r20 = m[2] * rsx; val r21 = m[6] * rsy; val r22 = m[10] * rsz
            val tr = r00 + r11 + r22
            val q = if (tr > 0f) {
                val s2 = sqrt(tr + 1f) * 2f
                Quaternion((r21 - r12) / s2, (r02 - r20) / s2, (r10 - r01) / s2, 0.25f * s2)
            } else if (r00 > r11 && r00 > r22) {
                val s2 = sqrt(1f + r00 - r11 - r22) * 2f
                Quaternion(0.25f * s2, (r01 + r10) / s2, (r02 + r20) / s2, (r21 - r12) / s2)
            } else if (r11 > r22) {
                val s2 = sqrt(1f + r11 - r00 - r22) * 2f
                Quaternion((r01 + r10) / s2, 0.25f * s2, (r12 + r21) / s2, (r02 - r20) / s2)
            } else {
                val s2 = sqrt(1f + r22 - r00 - r11) * 2f
                Quaternion((r02 + r20) / s2, (r12 + r21) / s2, 0.25f * s2, (r10 - r01) / s2)
            }
            return Triple(Float3(m[12], m[13], m[14]), q, Float3(sx, sy, sz))
        }

        private fun readJoint(xyz: FloatArray, idx: Int): Float3 =
            Float3(xyz[idx * 3], xyz[idx * 3 + 1], xyz[idx * 3 + 2])
    }
}
