package com.metrolist.android.custom

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class TelegramBotInfo(
    val id: Long,
    val username: String,
    val firstName: String,
)

data class TelegramDetectedChat(
    val chatId: String,
    val title: String,
)

data class TelegramUploadResult(
    val messageId: Long,
    val pinned: Boolean,
    val sizeBytes: Int,
    val fileName: String,
)

data class TelegramDownloadResult(
    val rawJson: String,
    val fileName: String,
    val caption: String?,
)

/**
 * Автономный клиент резервного копирования через личного Telegram-бота пользователя.
 * Без собственного бэкенда: загружает GZIP-снапшот через `sendDocument` + закрепляет через `pinChatMessage`,
 * а на новом устройстве восстанавливает последний закреплённый файл через `getChat` → `getFile`.
 */
object TelegramBackupClient {
    private const val API_ROOT = "https://api.telegram.org"

    fun decodeBackupBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        return if (isGzip) {
            GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else {
            bytes.toString(Charsets.UTF_8)
        }
    }

    suspend fun verifyBot(botToken: String): Result<TelegramBotInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = sanitizeToken(botToken)
                require(clean.isNotBlank()) { "Укажи Bot Token из @BotFather" }
                val resp = CustomHttp.get("$API_ROOT/bot$clean/getMe", timeoutMs = 10_000)
                val root = parseTelegramResponse(resp.body, resp.code)
                val result = root.getJSONObject("result")
                TelegramBotInfo(
                    id = result.optLong("id", 0L),
                    username = result.optString("username").trim(),
                    firstName = result.optString("first_name").trim(),
                )
            }
        }

    suspend fun detectChatId(botToken: String): Result<TelegramDetectedChat> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = sanitizeToken(botToken)
                require(clean.isNotBlank()) { "Сначала вставь Bot Token из @BotFather" }
                val allowed = CustomHttp.urlEncode("""["message","channel_post","edited_channel_post"]""")
                val resp =
                    CustomHttp.get(
                        url = "$API_ROOT/bot$clean/getUpdates?limit=25&allowed_updates=$allowed",
                        timeoutMs = 12_000,
                    )
                val root = parseTelegramResponse(resp.body, resp.code)
                val updates = root.optJSONArray("result")
                var detected: TelegramDetectedChat? = null
                if (updates != null) {
                    for (i in updates.length() - 1 downTo 0) {
                        val upd = updates.optJSONObject(i) ?: continue
                        val msg =
                            upd.optJSONObject("message")
                                ?: upd.optJSONObject("channel_post")
                                ?: upd.optJSONObject("edited_channel_post")
                                ?: continue
                        val chat = msg.optJSONObject("chat") ?: continue
                        val id = chat.optLong("id", 0L)
                        if (id == 0L) continue
                        val title =
                            chat.optString("title").trim()
                                .ifBlank {
                                    listOf(
                                        chat.optString("first_name").trim(),
                                        chat.optString("last_name").trim(),
                                    ).filter { it.isNotBlank() }.joinToString(" ")
                                }.ifBlank {
                                    chat.optString("username").trim().takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
                                }.ifBlank { id.toString() }
                        detected = TelegramDetectedChat(chatId = id.toString(), title = title)
                        break
                    }
                }
                detected
                    ?: error("Чат не найден. Отправь боту /start в личку или напиши любое сообщение в приватный канал с этим ботом.")
            }
        }

    suspend fun uploadBackup(
        botToken: String,
        chatId: String,
        jsonPayload: String,
        likesCount: Int,
        scrobblesCount: Int,
        appVersion: String,
        includesTokens: Boolean,
    ): Result<TelegramUploadResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanToken = sanitizeToken(botToken)
                val cleanChatId = chatId.trim()
                require(cleanToken.isNotBlank()) { "Укажи Bot Token" }
                require(cleanChatId.isNotBlank()) { "Укажи Chat ID или нажми «Определить чат»" }

                val now = System.currentTimeMillis()
                val fileStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(now))
                val humanDate = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(now))
                val fileName = "metrolist_backup_$fileStamp.json.gz"
                val gzBytes = gzipBytes(jsonPayload.toByteArray(Charsets.UTF_8))

                val caption =
                    buildString {
                        append("Metrolist++ v$appVersion • $humanDate\n")
                        append("Лайков: $likesCount • Скробблов: $scrobblesCount")
                        if (!includesTokens) {
                            append(" • без токенов")
                        }
                    }

                val sendResp =
                    postMultipartDocument(
                        url = "$API_ROOT/bot$cleanToken/sendDocument",
                        fields =
                            mapOf(
                                "chat_id" to cleanChatId,
                                "caption" to caption,
                                "disable_notification" to "true",
                            ),
                        fileFieldName = "document",
                        fileName = fileName,
                        contentType = "application/gzip",
                        fileBytes = gzBytes,
                    )
                val sendRoot = parseTelegramResponse(sendResp.body, sendResp.code)
                val messageId = sendRoot.optJSONObject("result")?.optLong("message_id", 0L) ?: 0L

                val pinned =
                    if (messageId > 0L) {
                        try {
                            val pinBody =
                                JSONObject()
                                    .put("chat_id", cleanChatId)
                                    .put("message_id", messageId)
                                    .put("disable_notification", true)
                                    .toString()
                            val pinResp =
                                CustomHttp.postJson(
                                    url = "$API_ROOT/bot$cleanToken/pinChatMessage",
                                    jsonBody = pinBody,
                                    timeoutMs = 10_000,
                                )
                            pinResp.isSuccess && JSONObject(pinResp.body).optBoolean("ok", false)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            false
                        }
                    } else {
                        false
                    }

                TelegramUploadResult(
                    messageId = messageId,
                    pinned = pinned,
                    sizeBytes = gzBytes.size,
                    fileName = fileName,
                )
            }
        }

    suspend fun downloadLatestBackup(
        botToken: String,
        chatId: String,
    ): Result<TelegramDownloadResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanToken = sanitizeToken(botToken)
                val cleanChatId = chatId.trim()
                require(cleanToken.isNotBlank()) { "Укажи Bot Token" }
                require(cleanChatId.isNotBlank()) { "Укажи Chat ID или нажми «Определить чат»" }

                val chatResp =
                    CustomHttp.get(
                        url = "$API_ROOT/bot$cleanToken/getChat?chat_id=${CustomHttp.urlEncode(cleanChatId)}",
                        timeoutMs = 12_000,
                    )
                val chatRoot = parseTelegramResponse(chatResp.body, chatResp.code)
                val pinnedMsg =
                    chatRoot.optJSONObject("result")?.optJSONObject("pinned_message")
                        ?: error("В чате нет закреплённого бэкапа. Сначала отправь бэкап или закрепи нужный файл вручную.")
                val document =
                    pinnedMsg.optJSONObject("document")
                        ?: error("Закреплённое сообщение не содержит файла бэкапа.")
                val fileId =
                    document.optString("file_id").trim().takeIf { it.isNotBlank() }
                        ?: error("Не удалось получить file_id бэкапа.")
                val fileName = document.optString("file_name").trim().ifBlank { "metrolist_backup.json.gz" }
                val caption = pinnedMsg.optString("caption").trim().takeIf { it.isNotBlank() }

                val fileInfoResp =
                    CustomHttp.get(
                        url = "$API_ROOT/bot$cleanToken/getFile?file_id=${CustomHttp.urlEncode(fileId)}",
                        timeoutMs = 12_000,
                    )
                val fileInfoRoot = parseTelegramResponse(fileInfoResp.body, fileInfoResp.code)
                val filePath =
                    fileInfoRoot.optJSONObject("result")?.optString("file_path")?.trim().orEmpty()
                require(filePath.isNotBlank()) { "Telegram не вернул путь к файлу бэкапа" }

                val rawBytes = downloadBinary("$API_ROOT/file/bot$cleanToken/$filePath")
                val decodedJson = decodeBackupBytes(rawBytes)
                require(decodedJson.trimStart().startsWith("{")) { "Файл в Telegram не является JSON-бэкапом Metrolist++" }

                TelegramDownloadResult(
                    rawJson = decodedJson,
                    fileName = fileName,
                    caption = caption,
                )
            }
        }

    private fun sanitizeToken(raw: String): String =
        raw.trim().removePrefix("bot").trim()

    private fun gzipBytes(input: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            gz.write(input)
        }
        return baos.toByteArray()
    }

    private fun parseTelegramResponse(
        body: String,
        httpCode: Int,
    ): JSONObject {
        val obj =
            runCatching { JSONObject(body) }.getOrElse {
                error("Ответ Telegram HTTP $httpCode")
            }
        if (!obj.optBoolean("ok", false)) {
            val desc = obj.optString("description").trim().ifBlank { "Ошибка Telegram HTTP $httpCode" }
            error(desc)
        }
        return obj
    }

    private fun downloadBinary(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15_000
            conn.readTimeout = 25_000
            conn.instanceFollowRedirects = true
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Не удалось скачать файл из Telegram (HTTP $code)")
            }
            BufferedInputStream(conn.inputStream).use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun postMultipartDocument(
        url: String,
        fields: Map<String, String>,
        fileFieldName: String,
        fileName: String,
        contentType: String,
        fileBytes: ByteArray,
    ): HttpResult {
        val boundary = "----MetrolistTgBackup${UUID.randomUUID().toString().replace("-", "")}"
        val crlf = "\r\n"
        val bodyStream = ByteArrayOutputStream()
        DataOutputStream(bodyStream).use { out ->
            fields.forEach { (key, value) ->
                out.writeBytes("--$boundary$crlf")
                out.writeBytes("Content-Disposition: form-data; name=\"$key\"$crlf$crlf")
                out.write(value.toByteArray(Charsets.UTF_8))
                out.writeBytes(crlf)
            }
            out.writeBytes("--$boundary$crlf")
            out.writeBytes(
                "Content-Disposition: form-data; name=\"$fileFieldName\"; filename=\"$fileName\"$crlf",
            )
            out.writeBytes("Content-Type: $contentType$crlf$crlf")
            out.write(fileBytes)
            out.writeBytes(crlf)
            out.writeBytes("--$boundary--$crlf")
            out.flush()
        }
        val payload = bodyStream.toByteArray()
        val conn = (URL(url).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(payload.size)
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResult(code = code, body = text)
        } finally {
            conn.disconnect()
        }
    }
}
