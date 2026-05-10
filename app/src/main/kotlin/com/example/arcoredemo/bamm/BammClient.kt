package com.example.arcoredemo.bamm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Client for the local BAMM Flask backend. */
class BammClient(
    private val baseUrl: String,
    private val http: OkHttpClient = defaultHttp(),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun ping(): Boolean = pingDetailed() is PingResult.Ok

    suspend fun pingDetailed(): PingResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$baseUrl/api/status?session_id=ping").get().build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) PingResult.Ok
                else PingResult.Failed("HTTP ${resp.code} from $baseUrl")
            }
        } catch (e: Exception) {
            PingResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun start(sessionId: String, text: String, force: Boolean = true): Result<Unit> =
        post("/api/start", buildJsonObject {
            "session_id" to sessionId
            "text" to text
            "force" to force
        }).map { }

    suspend fun updateText(sessionId: String, text: String): Result<Unit> =
        post("/api/update_text", buildJsonObject {
            "session_id" to sessionId
            "text" to text
        }).map { }

    suspend fun reset(sessionId: String): Result<Unit> =
        post("/api/reset", buildJsonObject { "session_id" to sessionId }).map { }

    /** Returns empty list while the server is warming up. */
    suspend fun getFrame(sessionId: String, count: Int = 8): Result<List<JointFrame>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "$baseUrl/api/get_frame?session_id=$sessionId&count=$count"
                val req = Request.Builder().url(url).get().build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: $body")
                    val obj = json.parseToJsonElement(body).jsonObject
                    val status = obj["status"]?.jsonPrimitive?.contentOrNull
                    if (status != "success") return@runCatching emptyList<JointFrame>()
                    val frames = obj["frames"]?.jsonArray ?: return@runCatching emptyList()
                    frames.map { frame ->
                        val joints = frame.jsonArray
                        require(joints.size == 22) { "expected 22 joints, got ${joints.size}" }
                        val flat = FloatArray(66)
                        for (i in 0 until 22) {
                            val xyz = joints[i].jsonArray
                            flat[i * 3] = xyz[0].jsonPrimitive.content.toFloat()
                            flat[i * 3 + 1] = xyz[1].jsonPrimitive.content.toFloat()
                            flat[i * 3 + 2] = xyz[2].jsonPrimitive.content.toFloat()
                        }
                        JointFrame(flat)
                    }
                }
            }
        }

    private suspend fun post(path: String, payload: JsonObject): Result<JsonObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = json.encodeToString(JsonElement.serializer(), payload)
                    .toRequestBody("application/json".toMediaType())
                val req = Request.Builder().url("$baseUrl$path").post(body).build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: $text")
                    json.parseToJsonElement(text).jsonObject
                }
            }
        }

    private companion object {
        // Generous timeouts absorb adb-reverse bridge stalls.
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/** 22-joint HumanML3D frame packed as flat XYZ floats (length 66). */
@JvmInline
value class JointFrame(val xyz: FloatArray)

sealed class PingResult {
    object Ok : PingResult()
    data class Failed(val reason: String) : PingResult()
}

@Serializable
private data class StringField(val value: String)

private fun buildJsonObject(block: JsonObjectBuilder.() -> Unit): JsonObject {
    val b = JsonObjectBuilder()
    b.block()
    return JsonObject(b.entries)
}

private class JsonObjectBuilder {
    val entries = mutableMapOf<String, JsonElement>()
    infix fun String.to(value: String) { entries[this] = JsonPrimitive(value) }
    infix fun String.to(value: Boolean) { entries[this] = JsonPrimitive(value) }
    infix fun String.to(value: Number) { entries[this] = JsonPrimitive(value) }
}
