package com.drdisagree.teledrive.core.aria2

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Typed Kotlin JSON-RPC 2.0 client communicating strictly with 127.0.0.1:<port>/jsonrpc
 * authenticated by per-session random --rpc-secret.
 */
class Aria2JsonRpcClient(
    private val port: Int,
    private val rpcSecret: String,
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    private val idCounter = AtomicLong(1L)
    private val endpoint = "http://127.0.0.1:$port/jsonrpc"

    suspend fun getVersion(): JsonObject = call("aria2.getVersion").jsonObject

    suspend fun addUri(
        uris: List<String>,
        options: Map<String, String> = emptyMap()
    ): String {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(buildJsonArray { uris.forEach { add(JsonPrimitive(it)) } })
            if (options.isNotEmpty()) {
                add(buildJsonObject { options.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
            }
        }
        return callWithParams("aria2.addUri", params).jsonPrimitive.content
    }

    suspend fun addTorrent(
        torrentBase64: String,
        options: Map<String, String> = emptyMap()
    ): String {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(torrentBase64))
            add(JsonArray(emptyList()))
            if (options.isNotEmpty()) {
                add(buildJsonObject { options.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
            }
        }
        return callWithParams("aria2.addTorrent", params).jsonPrimitive.content
    }

    suspend fun tellStatus(gid: String): JsonObject {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(gid))
        }
        return callWithParams("aria2.tellStatus", params).jsonObject
    }

    suspend fun tellActive(): JsonArray = call("aria2.tellActive") as JsonArray

    suspend fun tellWaiting(offset: Int = 0, num: Int = 50): JsonArray {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(offset))
            add(JsonPrimitive(num))
        }
        return callWithParams("aria2.tellWaiting", params) as JsonArray
    }

    suspend fun tellStopped(offset: Int = 0, num: Int = 50): JsonArray {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(offset))
            add(JsonPrimitive(num))
        }
        return callWithParams("aria2.tellStopped", params) as JsonArray
    }

    suspend fun pause(gid: String): String = callSingleGid("aria2.pause", gid)

    suspend fun unpause(gid: String): String = callSingleGid("aria2.unpause", gid)

    suspend fun remove(gid: String): String = callSingleGid("aria2.remove", gid)

    suspend fun changeOption(gid: String, options: Map<String, String>): String {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(gid))
            add(buildJsonObject { options.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
        }
        return callWithParams("aria2.changeOption", params).jsonPrimitive.content
    }

    private suspend fun callSingleGid(method: String, gid: String): String {
        val params = buildJsonArray {
            add(JsonPrimitive("token:$rpcSecret"))
            add(JsonPrimitive(gid))
        }
        return callWithParams(method, params).jsonPrimitive.content
    }

    private suspend fun call(method: String): JsonElement {
        val params = buildJsonArray { add(JsonPrimitive("token:$rpcSecret")) }
        return callWithParams(method, params)
    }

    private suspend fun callWithParams(method: String, params: JsonArray): JsonElement =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("jsonrpc", JsonPrimitive("2.0"))
                put("id", JsonPrimitive(idCounter.getAndIncrement().toString()))
                put("method", JsonPrimitive(method))
                put("params", params)
            }.toString()

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.encodeToByteArray()) }
                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                obj["error"]?.let { err ->
                    throw IllegalStateException("Aria2 RPC error ($method): $err")
                }
                obj["result"] ?: throw IllegalStateException("Aria2 RPC missing result ($method)")
            } finally {
                conn.disconnect()
            }
        }
}
