package com.louay.storepos.data.cloud

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Minimal Telegram Bot API client (v1.3-dev.5) over HttpURLConnection —
 * zero new dependencies. Every call uses the OWNER's own bot token
 * (architecture د: one personal bot per shop), so this client only ever
 * talks to api.telegram.org with credentials the owner himself created.
 */
class TelegramClient(private val token: String) {

    class TelegramException(message: String) : Exception(message)

    data class BotInfo(val username: String, val firstName: String)

    data class SentDocument(val messageId: Long, val fileId: String, val fileSize: Long)

    data class IncomingDocument(
        val updateId: Long,
        val chatId: Long,
        val fromName: String,
        val fileId: String,
        val fileName: String
    )

    private fun apiUrl(method: String): String = "https://api.telegram.org/bot$token/$method"

    private fun checkOk(root: JSONObject): JSONObject {
        if (!root.optBoolean("ok", false)) {
            throw TelegramException(root.optString("description", "خطأ من تيليجرام"))
        }
        return root.optJSONObject("result") ?: JSONObject()
    }

    private suspend fun postJson(method: String, body: JSONObject, timeoutMs: Int = 30_000): JSONObject =
        withContext(Dispatchers.IO) {
            val conn = (URL(apiUrl(method)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val text = readResponse(conn)
                checkOk(JSONObject(text))
            } finally {
                conn.disconnect()
            }
        }

    private fun readResponse(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
    }

    /** Validates the token and returns the bot's identity (wizard step 2). */
    suspend fun getMe(): BotInfo {
        val result = postJson("getMe", JSONObject())
        return BotInfo(
            username = result.optString("username"),
            firstName = result.optString("first_name")
        )
    }

    /**
     * One getUpdates poll. Returns the raw updates that carry a message
     * (binding + the restore forward-flow both consume these) and the
     * next offset to persist. Long-polls up to [timeoutSec] seconds.
     */
    suspend fun getUpdates(offset: Long, timeoutSec: Int): List<JSONObject> = withContext(Dispatchers.IO) {
        val params = "offset=$offset&timeout=$timeoutSec&allowed_updates=%5B%22message%22%5D"
        val conn = (URL(apiUrl("getUpdates") + "?" + params).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = (timeoutSec + 10) * 1000
        }
        try {
            val root = JSONObject(readResponse(conn))
            if (!root.optBoolean("ok", false)) {
                throw TelegramException(root.optString("description", "خطأ من تيليجرام"))
            }
            val arr = root.optJSONArray("result")
            val out = ArrayList<JSONObject>()
            if (arr != null) {
                for (i in 0 until arr.length()) out.add(arr.optJSONObject(i) ?: JSONObject())
            }
            out
        } finally {
            conn.disconnect()
        }
    }

    /** Finds the first private-chat message at/after [offset]; returns (chatId, ownerName, nextOffset). */
    fun findPrivateChat(updates: List<JSONObject>): Triple<Long, String, Long>? {
        var nextOffset = 0L
        var found: Triple<Long, String, Long>? = null
        for (update in updates) {
            val updateId = update.optLong("update_id", 0L)
            if (updateId >= nextOffset) nextOffset = updateId + 1
            val message = update.optJSONObject("message") ?: continue
            val chat = message.optJSONObject("chat") ?: continue
            if (chat.optString("type") != "private") continue
            if (found == null) {
                val from = message.optJSONObject("from")
                val name = from?.optString("first_name").orEmpty()
                found = Triple(chat.optLong("id", 0L), name, nextOffset)
            }
        }
        return found?.copy(third = nextOffset)
    }

    /** Finds an incoming `.spcb` document message; returns it with the next offset. */
    fun findDocument(updates: List<JSONObject>): Pair<IncomingDocument, Long>? {
        var nextOffset = 0L
        var found: IncomingDocument? = null
        for (update in updates) {
            val updateId = update.optLong("update_id", 0L)
            if (updateId >= nextOffset) nextOffset = updateId + 1
            val message = update.optJSONObject("message") ?: continue
            val document = message.optJSONObject("document") ?: continue
            val fileName = document.optString("file_name")
            if (!fileName.endsWith(".spcb")) continue
            val chat = message.optJSONObject("chat") ?: continue
            val from = message.optJSONObject("from")
            if (found == null) {
                found = IncomingDocument(
                    updateId = updateId,
                    chatId = chat.optLong("id", 0L),
                    fromName = from?.optString("first_name").orEmpty(),
                    fileId = document.optString("file_id"),
                    fileName = fileName
                )
            }
        }
        return found?.let { it to nextOffset }
    }

    /** Uploads [bytes] as a document to [chatId] (multipart/form-data). */
    suspend fun sendDocument(chatId: Long, bytes: ByteArray, fileName: String, caption: String): SentDocument =
        withContext(Dispatchers.IO) {
            val boundary = "StorePOS-" + System.currentTimeMillis().toString(16)
            val conn = (URL(apiUrl("sendDocument")).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            try {
                conn.outputStream.use { out ->
                    fun field(name: String, value: String) {
                        out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                        out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray(Charsets.UTF_8))
                        out.write(value.toByteArray(Charsets.UTF_8))
                        out.write("\r\n".toByteArray(Charsets.UTF_8))
                    }
                    field("chat_id", chatId.toString())
                    field("caption", caption)
                    out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                    out.write(
                        ("Content-Disposition: form-data; name=\"document\"; filename=\"" +
                            URLEncoder.encode(fileName, "UTF-8") + "\"\r\n").toByteArray(Charsets.UTF_8)
                    )
                    out.write("Content-Type: application/octet-stream\r\n\r\n".toByteArray(Charsets.UTF_8))
                    out.write(bytes)
                    out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                }
                val result = checkOk(JSONObject(readResponse(conn)))
                val document = result.optJSONObject("document")
                SentDocument(
                    messageId = result.optLong("message_id", 0L),
                    fileId = document?.optString("file_id").orEmpty(),
                    fileSize = document?.optLong("file_size", bytes.size.toLong()) ?: bytes.size.toLong()
                )
            } finally {
                conn.disconnect()
            }
        }

    suspend fun deleteMessage(chatId: Long, messageId: Long) {
        postJson(
            "deleteMessage",
            JSONObject().put("chat_id", chatId).put("message_id", messageId)
        )
    }

    /** Resolves a file_id to its server path (Bot API getFile). */
    suspend fun getFilePath(fileId: String): String {
        val result = postJson("getFile", JSONObject().put("file_id", fileId))
        return result.optString("file_path")
    }

    /** Downloads a file by its server path. */
    suspend fun downloadFile(filePath: String): ByteArray = withContext(Dispatchers.IO) {
        val conn = (URL("https://api.telegram.org/file/bot$token/$filePath").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        try {
            conn.inputStream.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
