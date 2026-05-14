package com.example.arcoredemo

import android.util.Log
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.arcoredemo.bamm.BackendMode
import com.example.arcoredemo.bamm.BackendModel
import com.example.arcoredemo.bamm.BackendUrlStore
import com.example.arcoredemo.bamm.BammClient
import com.example.arcoredemo.bamm.BammSession
import com.example.arcoredemo.bamm.HostedBammClient
import com.example.arcoredemo.bamm.HostedBammSession
import com.example.arcoredemo.bamm.MotionSource
import com.example.arcoredemo.bamm.PingResult
import com.example.arcoredemo.bamm.RigPoseApplier
import com.example.arcoredemo.bamm.TransformStore
import com.google.ar.core.Anchor
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.android.filament.LightManager
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

private const val TAG = "ARScreen"

private enum class RigKind(val assetPath: String, val displayName: String) {
    Smpl("models/smpl.glb", "SMPL"),
    Soldier("models/soldier.glb", "Soldier"),
}

private enum class SceneKind(
    val assetPath: String,
    val displayName: String,
    val defaultScale: Float,
) {
    Runway("models/scene.glb", "Runway", 0.25f),
    Gallery("models/scene_gallery.glb", "Gallery", 0.25f),
}

private val BODY_COLORS = listOf(
    "Default" to Color(0xFFFFFFFF),
    "Red"     to Color(0xFFE74C3C),
    "Blue"    to Color(0xFF3498DB),
    "Green"   to Color(0xFF2ECC71),
    "Gold"    to Color(0xFFF1C40F),
    "Purple"  to Color(0xFF9B59B6),
)

private val MOTION_PRESETS = listOf(
    "walk forward" to "Walk",
    "run forward" to "Run",
    "jump" to "Jump",
    "dance" to "Dance",
    "sit down" to "Sit",
    "stand up" to "Stand",
    "wave hand" to "Wave",
    "kick" to "Kick",
    "punch" to "Punch",
    "crouch" to "Crouch",
    "turn around" to "Turn",
    "clap hands" to "Clap",
    "bow" to "Bow",
    "walk in a circle" to "Circle",
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ARScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val shadowMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0f, 0f, 0f, 0.35f))
    }

    var rigKind by remember { mutableStateOf(RigKind.Smpl) }
    var sceneKind by remember { mutableStateOf(SceneKind.Runway) }
    var arMode by remember { mutableStateOf(true) }
    var hasPickedMode by remember { mutableStateOf(false) }
    var serverReachable by remember { mutableStateOf<Boolean?>(null) }
    var serverPingError by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showStageSheet by remember { mutableStateOf(false) }
    var showAvatarSheet by remember { mutableStateOf(false) }

    val activeModel = rememberModelInstance(modelLoader, rigKind.assetPath)

    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var localOffset by remember { mutableStateOf(Position(0f, 0f, 0f)) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var motionText by remember { mutableStateOf("walk forward") }
    var poseApplier by remember { mutableStateOf<RigPoseApplier?>(null) }
    var modelScale by remember { mutableStateOf(1.0f) }
    var colorIndex by remember { mutableStateOf(0) }
    var bodyYaw by remember { mutableStateOf(0f) }
    var bodyPitch by remember { mutableStateOf(0f) }

    var stageRotX by remember { mutableStateOf(0f) }
    var stageRotY by remember { mutableStateOf(0f) }
    var stageRotZ by remember { mutableStateOf(0f) }
    var stageScale by remember { mutableStateOf(0.25f) }
    var stagePosX by remember { mutableStateOf(0f) }
    var stagePosY by remember { mutableStateOf(0f) }
    var stagePosZ by remember { mutableStateOf(0f) }
    var showStageEditor by remember { mutableStateOf(false) }

    var avatarRotX by remember { mutableStateOf(0f) }
    var avatarRotY by remember { mutableStateOf(0f) }
    var avatarRotZ by remember { mutableStateOf(0f) }
    var avatarUserScale by remember { mutableStateOf(1.0f) }
    var avatarPosX by remember { mutableStateOf(0f) }
    var avatarPosY by remember { mutableStateOf(0f) }
    var avatarPosZ by remember { mutableStateOf(0f) }
    var showAvatarEditor by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var backendModel by remember { mutableStateOf(BackendUrlStore.getCurrentModel(context)) }
    var backendMode by remember { mutableStateOf(BackendUrlStore.getCurrentMode(context)) }
    var backendUrl by remember(backendModel, backendMode) {
        mutableStateOf(BackendUrlStore.getCurrent(context, backendModel, backendMode))
    }
    var showUrlDialog by remember { mutableStateOf(false) }

    val transformStore = remember(context) { TransformStore(context) }
    fun avatarKey(rig: RigKind, suffix: String) =
        "avatar_${rig.name.lowercase()}_$suffix"
    fun stageKey(scene: SceneKind, suffix: String) =
        "stage_${scene.name.lowercase()}_$suffix"

    LaunchedEffect(rigKind) {
        val saved = transformStore.load()
        avatarRotX = saved[avatarKey(rigKind, "rot_x")] ?: 0f
        avatarRotY = saved[avatarKey(rigKind, "rot_y")] ?: 0f
        avatarRotZ = saved[avatarKey(rigKind, "rot_z")] ?: 0f
        avatarUserScale = saved[avatarKey(rigKind, "scale")] ?: 1f
        avatarPosX = saved[avatarKey(rigKind, "pos_x")] ?: 0f
        avatarPosY = saved[avatarKey(rigKind, "pos_y")] ?: 0f
        avatarPosZ = saved[avatarKey(rigKind, "pos_z")] ?: 0f
        modelScale = saved[avatarKey(rigKind, "model_scale")] ?: 1f
    }
    LaunchedEffect(sceneKind) {
        val saved = transformStore.load()
        stageRotX = saved[stageKey(sceneKind, "rot_x")] ?: 0f
        stageRotY = saved[stageKey(sceneKind, "rot_y")] ?: 0f
        stageRotZ = saved[stageKey(sceneKind, "rot_z")] ?: 0f
        stageScale = saved[stageKey(sceneKind, "scale")] ?: sceneKind.defaultScale
        stagePosX = saved[stageKey(sceneKind, "pos_x")] ?: 0f
        stagePosY = saved[stageKey(sceneKind, "pos_y")] ?: 0f
        stagePosZ = saved[stageKey(sceneKind, "pos_z")] ?: 0f
    }
    fun saveStageTransformFor(scene: SceneKind) {
        transformStore.save(
            mapOf(
                stageKey(scene, "rot_x") to stageRotX,
                stageKey(scene, "rot_y") to stageRotY,
                stageKey(scene, "rot_z") to stageRotZ,
                stageKey(scene, "scale") to stageScale,
                stageKey(scene, "pos_x") to stagePosX,
                stageKey(scene, "pos_y") to stagePosY,
                stageKey(scene, "pos_z") to stagePosZ,
            ),
        )
    }
    fun saveAvatarTransformFor(rig: RigKind) {
        transformStore.save(
            mapOf(
                avatarKey(rig, "rot_x") to avatarRotX,
                avatarKey(rig, "rot_y") to avatarRotY,
                avatarKey(rig, "rot_z") to avatarRotZ,
                avatarKey(rig, "scale") to avatarUserScale,
                avatarKey(rig, "pos_x") to avatarPosX,
                avatarKey(rig, "pos_y") to avatarPosY,
                avatarKey(rig, "pos_z") to avatarPosZ,
                avatarKey(rig, "model_scale") to modelScale,
            ),
        )
    }
    fun saveStageTransform() = saveStageTransformFor(sceneKind)
    fun saveAvatarTransform() = saveAvatarTransformFor(rigKind)
    fun cycleRig() {
        saveAvatarTransformFor(rigKind)
        rigKind = when (rigKind) {
            RigKind.Smpl -> RigKind.Soldier
            RigKind.Soldier -> RigKind.Smpl
        }
    }
    fun cycleScene() {
        saveStageTransformFor(sceneKind)
        sceneKind = when (sceneKind) {
            SceneKind.Runway -> SceneKind.Gallery
            SceneKind.Gallery -> SceneKind.Runway
        }
    }

    LaunchedEffect(backendUrl, backendMode, backendModel, hasPickedMode) {
        if (hasPickedMode) return@LaunchedEffect
        if (backendUrl.isBlank()) {
            serverReachable = false
            serverPingError = "No URL set"
            return@LaunchedEffect
        }
        val ping: suspend () -> PingResult = when (backendMode) {
            BackendMode.LOCAL -> {
                val c = BammClient(backendUrl); { c.pingDetailed() }
            }
            BackendMode.HOSTED -> {
                val c = HostedBammClient(backendUrl); { c.pingDetailed() }
            }
        }
        while (!hasPickedMode) {
            val result = ping()
            serverReachable = result is PingResult.Ok
            serverPingError = (result as? PingResult.Failed)?.reason
            kotlinx.coroutines.delay(2_500)
        }
    }

    val sceneModel = rememberModelInstance(modelLoader, sceneKind.assetPath)

    // Scene GLB walls have outward-facing normals, so flip culling off to render the room from inside.
    LaunchedEffect(sceneModel) {
        val instance = sceneModel ?: return@LaunchedEffect
        instance.materialInstances.forEach { mi ->
            runCatching { mi.isDoubleSided = true }
        }
    }

    val session: MotionSource = remember(backendUrl, backendMode) {
        when (backendMode) {
            BackendMode.LOCAL -> BammSession(BammClient(backendUrl))
            BackendMode.HOSTED -> HostedBammSession(HostedBammClient(backendUrl))
        }
    }
    DisposableEffect(session) { onDispose { session.shutdown() } }

    LaunchedEffect(activeModel, rigKind) {
        val instance = activeModel
        poseApplier = if (instance == null) null else when (rigKind) {
            RigKind.Smpl    -> RigPoseApplier.forSmpl(instance)
            RigKind.Soldier -> RigPoseApplier.forMixamo(instance)
        }
    }


    LaunchedEffect(activeModel, colorIndex) {
        val instance = activeModel ?: return@LaunchedEffect
        val argb = BODY_COLORS[colorIndex].second.toArgb()
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        instance.materialInstances.forEach { mi ->
            runCatching { mi.setParameter("baseColorFactor", r, g, b, 1f) }
        }
    }

    fun findHit(event: MotionEvent): HitResult? {
        val frame = latestFrame ?: return null
        if (frame.camera.trackingState != TrackingState.TRACKING) return null
        val hits = frame.hitTest(event)
        // Prefer the lowest upward-facing horizontal plane within 4 m so we ground on floor not tabletop.
        hits.filter { r ->
            val t = r.trackable
            t is Plane &&
                t.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                t.isPoseInPolygon(r.hitPose) &&
                r.distance <= 4.0f
        }.minByOrNull { it.hitPose.ty() }?.let { return it }
        hits.firstOrNull { r ->
            val t = r.trackable
            t is Plane && t.isPoseInPolygon(r.hitPose) && r.distance <= 4.0f
        }?.let { return it }
        return hits.firstOrNull { r ->
            val t = r.trackable
            (t is com.google.ar.core.Point ||
                t is com.google.ar.core.InstantPlacementPoint) && r.distance <= 4.0f
        }
    }

    fun localOffsetFrom(hit: HitResult, currentAnchor: Anchor): Position {
        val local = currentAnchor.pose.inverse().compose(hit.hitPose)
        return Position(x = local.tx(), y = local.ty(), z = local.tz())
    }

    fun resetAll() {
        session.reset()
        anchor?.detach()
        anchor = null
        localOffset = Position(0f, 0f, 0f)
        bodyYaw = 0f
        bodyPitch = 0f
    }

    fun fireMotion(text: String) {
        if (text.isBlank()) return
        session.start(text.trim())
    }

    val hipsLift = poseApplier?.hipsLift ?: 0f

    if (!hasPickedMode) {
        WelcomeScreen(
            serverReachable = serverReachable,
            serverPingError = serverPingError,
            backendModel = backendModel,
            backendMode = backendMode,
            onPickAr = { arMode = true; hasPickedMode = true },
            onPick3D = { arMode = false; hasPickedMode = true },
            onChangeUrl = { showUrlDialog = true },
        )
        if (showUrlDialog) {
            BackendUrlDialog(
                initialModel = backendModel,
                initialMode = backendMode,
                initialUrl = backendUrl,
                onDismiss = { showUrlDialog = false },
                onSave = { newModel, newMode, newUrl ->
                    BackendUrlStore.setCurrentModel(context, newModel)
                    BackendUrlStore.setCurrentMode(context, newMode)
                    BackendUrlStore.setCurrent(context, newModel, newMode, newUrl)
                    backendModel = newModel
                    backendMode = newMode
                    backendUrl = newUrl
                    showUrlDialog = false
                },
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (arMode) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                planeRenderer = false,
                sessionCameraConfig = { session ->
                    val filter = CameraConfigFilter(session)
                        .setFacingDirection(CameraConfig.FacingDirection.BACK)
                    session.getSupportedCameraConfigs(filter)
                        .maxByOrNull { it.imageSize.width * it.imageSize.height }
                        ?: session.cameraConfig
                },
                sessionConfiguration = { session, config ->
                    config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
                    config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                    config.focusMode = Config.FocusMode.AUTO
                    config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
                    if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                        config.depthMode = Config.DepthMode.AUTOMATIC
                    }
                },
                onSessionUpdated = { _, frame ->
                    latestFrame = frame
                    drainPose(session, poseApplier)
                },
                onTrackingFailureChanged = { trackingFailureReason = it },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { event, _ ->
                        val hit = findHit(event) ?: return@rememberOnGestureListener
                        val current = anchor
                        if (current == null) {
                            val t = hit.trackable
                            val planeType = (t as? Plane)?.type
                            Log.i(
                                TAG,
                                "anchor placed: trackable=${t::class.simpleName} " +
                                    "planeType=$planeType ty=${hit.hitPose.ty()} " +
                                    "dist=${hit.distance} hipsLift=${poseApplier?.hipsLift} " +
                                    "modelScale=$modelScale userScale=$avatarUserScale " +
                                    "avatarPosY=$avatarPosY",
                            )
                            anchor = hit.createAnchor()
                            localOffset = Position(0f, 0f, 0f)
                        } else {
                            localOffset = localOffsetFrom(hit, current)
                        }
                    },
                    onScroll = { _, event, _, _ ->
                        val current = anchor ?: return@rememberOnGestureListener
                        val hit = findHit(event) ?: return@rememberOnGestureListener
                        localOffset = localOffsetFrom(hit, current)
                    },
                ),
            ) {
                anchor?.let { current ->
                    AnchorNode(anchor = current) {
                        activeModel?.let { instance ->
                            val effScale = modelScale * avatarUserScale
                            CylinderNode(
                                radius = 0.35f * effScale,
                                height = 0.004f,
                                sideCount = 32,
                                materialInstance = shadowMaterial,
                                position = Position(
                                    x = localOffset.x + avatarPosX,
                                    y = localOffset.y + 0.002f,
                                    z = localOffset.z + avatarPosZ,
                                ),
                            )
                            ModelNode(
                                modelInstance = instance,
                                autoAnimate = false,
                                scaleToUnits = null,
                                centerOrigin = null,
                                position = Position(
                                    x = localOffset.x + avatarPosX,
                                    y = localOffset.y + hipsLift * effScale + avatarPosY,
                                    z = localOffset.z + avatarPosZ,
                                ),
                                rotation = Rotation(
                                    x = bodyPitch + avatarRotX,
                                    y = bodyYaw + avatarRotY,
                                    z = avatarRotZ,
                                ),
                                scale = Scale(effScale),
                            )
                        }
                    }
                }
            }
        } else {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                cameraManipulator = rememberCameraManipulator {
                    // Cage matched to the stage GLB at scale 0.25 — bump if you change stageScale.
                    val target = Position(x = 0f, y = 0.9f, z = 0f)
                    FloorClampedManipulator(
                        delegate = io.github.sceneview.gesture.CameraGestureDetector
                            .DefaultCameraManipulator(
                                orbitHomePosition = Position(x = 0f, y = 1.5f, z = 3.0f),
                                targetPosition = target,
                            ),
                        minEyeY = 0.5f,
                        maxEyeY = 4.0f,
                        minOrbitRadius = 1.0f,
                        maxOrbitRadius = 3.5f,
                        orbitTarget = target,
                        minEyeX = -3.5f, maxEyeX = 3.5f,
                        minEyeZ = -3.5f, maxEyeZ = 3.5f,
                    )
                },
                onFrame = { _ ->
                    drainPose(session, poseApplier)
                },
            ) {
                LightNode(
                    type = LightManager.Type.SUN,
                    intensity = 70_000f,
                    direction = Direction(0.1f, -1f, 0.1f),
                    apply = { castShadows(true) },
                )
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    intensity = 25_000f,
                    direction = Direction(-0.4f, -0.3f, 0.6f),
                )
                sceneModel?.let { instance ->
                    ModelNode(
                        modelInstance = instance,
                        autoAnimate = false,
                        scaleToUnits = null,
                        centerOrigin = null,
                        position = Position(x = stagePosX, y = stagePosY, z = stagePosZ),
                        rotation = Rotation(x = stageRotX, y = stageRotY, z = stageRotZ),
                        scale = Scale(stageScale),
                    )
                }
                activeModel?.let { instance ->
                    val effScale = modelScale * avatarUserScale
                    ModelNode(
                        modelInstance = instance,
                        autoAnimate = false,
                        scaleToUnits = null,
                        centerOrigin = null,
                        position = Position(
                            x = avatarPosX,
                            y = hipsLift * effScale + avatarPosY,
                            z = avatarPosZ,
                        ),
                        rotation = Rotation(
                            x = bodyPitch + avatarRotX,
                            y = bodyYaw + avatarRotY,
                            z = avatarRotZ,
                        ),
                        scale = Scale(effScale),
                    )
                }
            }
        }

        session.lastError?.let { err ->
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .background(Color(0xFFD32F2F), shape = RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = err,
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "×",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
                        .clickable { session.clearError() }
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }
        }

        val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current
            .orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val controlColors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )
        val currentColor = BODY_COLORS[colorIndex].second
        val argb = currentColor.toArgb()
        val lum = (
            0.2126f * ((argb shr 16) and 0xFF) +
            0.7152f * ((argb shr 8) and 0xFF) +
            0.0722f * (argb and 0xFF)
        ) / 255f
        val topEndButtons: @Composable () -> Unit = {
            FilledTonalButton(
                onClick = { showSettings = true },
                colors = controlColors,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 14.dp, vertical = 8.dp,
                ),
            ) { Text("⚙", style = MaterialTheme.typography.titleLarge) }
            FilledTonalButton(
                onClick = { cycleRig() },
                colors = controlColors,
            ) { Text(rigKind.displayName) }
            FilledTonalButton(
                onClick = { colorIndex = (colorIndex + 1) % BODY_COLORS.size },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = currentColor,
                    contentColor = if (lum > 0.5f) Color.Black else Color.White,
                ),
            ) { Text(BODY_COLORS[colorIndex].first) }
        }
        if (isLandscape) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { topEndButtons() }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End,
            ) { topEndButtons() }
        }

        if (showUrlDialog) {
            BackendUrlDialog(
                initialModel = backendModel,
                initialMode = backendMode,
                initialUrl = backendUrl,
                onDismiss = { showUrlDialog = false },
                onSave = { newModel, newMode, newUrl ->
                    BackendUrlStore.setCurrentModel(context, newModel)
                    BackendUrlStore.setCurrentMode(context, newMode)
                    BackendUrlStore.setCurrent(context, newModel, newMode, newUrl)
                    backendModel = newModel
                    backendMode = newMode
                    backendUrl = newUrl
                    showUrlDialog = false
                },
            )
        }

        val settingsSheet = androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        )
        val stageSheet = androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        )
        val avatarSheet = androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        )
        if (showSettings) {
            SettingsSheet(
                sheetState = settingsSheet,
                onDismiss = { showSettings = false },
                arMode = arMode,
                onSetArMode = { newAr ->
                    arMode = newAr
                    if (!newAr) {
                        anchor?.detach()
                        anchor = null
                        localOffset = Position(0f, 0f, 0f)
                    } else {
                        bodyPitch = 0f
                    }
                },
                rigDisplayName = rigKind.displayName,
                onCycleRig = { cycleRig() },
                sceneDisplayName = sceneKind.displayName,
                onCycleScene = { cycleScene() },
                backendModel = backendModel,
                backendMode = backendMode,
                onChangeUrl = { showUrlDialog = true },
                onOpenStageEditor = {
                    showSettings = false
                    showStageSheet = true
                },
                onOpenAvatarEditor = {
                    showSettings = false
                    showAvatarSheet = true
                },
                onReset = {
                    resetAll()
                    showSettings = false
                },
            )
        }
        if (showStageSheet) {
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { showStageSheet = false },
                sheetState = stageSheet,
            ) {
                StageTransformEditor(
                    title = "Stage transform",
                    rotX = stageRotX, onRotX = { stageRotX = it },
                    rotY = stageRotY, onRotY = { stageRotY = it },
                    rotZ = stageRotZ, onRotZ = { stageRotZ = it },
                    scale = stageScale, onScale = { stageScale = it },
                    posX = stagePosX, onPosX = { stagePosX = it },
                    posY = stagePosY, onPosY = { stagePosY = it },
                    posZ = stagePosZ, onPosZ = { stagePosZ = it },
                    onSave = { saveStageTransform() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        if (showAvatarSheet) {
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { showAvatarSheet = false },
                sheetState = avatarSheet,
            ) {
                StageTransformEditor(
                    title = "Avatar transform",
                    rotX = avatarRotX, onRotX = { avatarRotX = it },
                    rotY = avatarRotY, onRotY = { avatarRotY = it },
                    rotZ = avatarRotZ, onRotZ = { avatarRotZ = it },
                    scale = avatarUserScale, onScale = { avatarUserScale = it },
                    posX = avatarPosX, onPosX = { avatarPosX = it },
                    posY = avatarPosY, onPosY = { avatarPosY = it },
                    posZ = avatarPosZ, onPosZ = { avatarPosZ = it },
                    onSave = { saveAvatarTransform() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        var scaleFabExpanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = if (isLandscape) 90.dp else 200.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (scaleFabExpanded) {
                FilledTonalButton(
                    onClick = {
                        modelScale = (modelScale - 0.05f).coerceAtLeast(0.05f)
                        transformStore.save(mapOf(avatarKey(rigKind, "model_scale") to modelScale))
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp, vertical = 8.dp,
                    ),
                ) { Text("−", style = MaterialTheme.typography.titleMedium) }
                FilledTonalButton(
                    onClick = {
                        modelScale = (modelScale + 0.05f).coerceAtMost(3.0f)
                        transformStore.save(mapOf(avatarKey(rigKind, "model_scale") to modelScale))
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp, vertical = 8.dp,
                    ),
                ) { Text("+", style = MaterialTheme.typography.titleMedium) }
            }
            androidx.compose.material3.FloatingActionButton(
                onClick = { scaleFabExpanded = !scaleFabExpanded },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Text(
                    "${(modelScale * 100).toInt()}%",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusOverlay(
                isPlaced = anchor != null || !arMode,
                arMode = arMode,
                trackingFailureReason = trackingFailureReason,
                sessionState = session.state.name,
            )
            val chipsListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val chips: @Composable (Modifier) -> Unit = { chipsModifier ->
                LazyRow(
                    state = chipsListState,
                    flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(
                        lazyListState = chipsListState,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = chipsModifier,
                ) {
                    items(MOTION_PRESETS.size) { i ->
                        val (motion, label) = MOTION_PRESETS[i]
                        AssistChip(
                            onClick = {
                                motionText = motion
                                fireMotion(motion)
                            },
                            label = { Text(label) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            ),
                        )
                    }
                }
            }
            val inputRow: @Composable (Modifier) -> Unit = { inputModifier ->
                Row(
                    modifier = inputModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = motionText,
                        onValueChange = { motionText = it },
                        placeholder = { Text("Type a motion or pick a chip") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { fireMotion(motionText) }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { fireMotion(motionText) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 18.dp, vertical = 12.dp,
                        ),
                    ) { Text("▲", style = MaterialTheme.typography.titleMedium) }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    chips(Modifier.weight(1f))
                    inputRow(Modifier.weight(1f))
                }
            } else {
                chips(Modifier.fillMaxWidth())
                inputRow(Modifier.fillMaxWidth())
            }
        }

    }
}

private fun drainPose(session: MotionSource, applier: RigPoseApplier?): Boolean {
    if (applier == null) return false
    val next = session.pendingFrame.getAndSet(null) ?: return false
    applier.apply(next)
    return true
}

@Composable
private fun StatusOverlay(
    isPlaced: Boolean,
    arMode: Boolean,
    trackingFailureReason: TrackingFailureReason?,
    sessionState: String,
) {
    val text = when {
        arMode && trackingFailureReason != null && trackingFailureReason != TrackingFailureReason.NONE ->
            when (trackingFailureReason) {
                TrackingFailureReason.BAD_STATE -> "AR session error"
                TrackingFailureReason.INSUFFICIENT_LIGHT -> "Not enough light"
                TrackingFailureReason.EXCESSIVE_MOTION -> "Moving too fast"
                TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at a textured surface"
                TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera unavailable"
                else -> "Tracking lost"
            }
        arMode && !isPlaced -> "Tap the floor to place the body"
        sessionState == "Streaming" -> "Streaming"
        else -> ""
    }

    if (text.isEmpty()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                shape = RoundedCornerShape(24.dp),
            )
            .padding(horizontal = 24.dp, vertical = 10.dp),
    )
}
