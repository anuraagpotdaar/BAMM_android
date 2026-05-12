package com.example.arcoredemo.bamm

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

/** Client for the BAMM_API Modal service; calls /generate-motion with /generate as MMM fallback. */
class HostedBammClient(
    private val baseUrl: String,
    private val http: OkHttpClient = defaultHttp(),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun pingDetailed(): PingResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$baseUrl/").get().build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) PingResult.Ok
                else PingResult.Failed("HTTP ${resp.code} from $baseUrl")
            }
        } catch (e: Exception) {
            PingResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Long timeout absorbs cold-start (10-30s); warm calls return in ~3s. */
    suspend fun generateMotion(
        prompts: List<String>,
        temperature: Float = 1.0f,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val joined = prompts.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("|")
            if (joined.isEmpty()) error("No prompt text supplied")

            val payload = JsonObject(
                mapOf(
                    "text_prompt" to JsonPrimitive(joined),
                    "temperature" to JsonPrimitive(temperature),
                ),
            )
            val body = json.encodeToString(JsonElement.serializer(), payload)
                .toRequestBody("application/json".toMediaType())

            val (resp, text) = post("/generate-motion", body)
                .let { (r, t) ->
                    if (r.code == 404) {
                        r.close()
                        post("/generate", body)
                    } else r to t
                }

            resp.use {
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code} from /generate-motion or /generate: ${text.take(200)}")
                }
                decodeBvh(text)
                    ?: error("Backend did not return a BVH (got ${text.take(80)}…)")
            }
        }
    }

    private fun post(path: String, body: okhttp3.RequestBody): Pair<Response, String> {
        val req = Request.Builder().url("$baseUrl$path").post(body).build()
        val resp = http.newCall(req).execute()
        // body.string() closes the stream, so read it now alongside the open Response.
        val text = resp.body?.string().orEmpty()
        return resp to text
    }

    /** Accepts either direct BVH text (starts with HIERARCHY) or JSON with `bvh_base64`. */
    private fun decodeBvh(body: String): String? {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("HIERARCHY")) return trimmed
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = json.parseToJsonElement(trimmed).jsonObject
            obj["bvh_base64"]?.jsonPrimitive?.contentOrNull?.let { b64 ->
                String(Base64.decode(b64, Base64.DEFAULT))
            }
        }.getOrNull()
    }

    private companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
