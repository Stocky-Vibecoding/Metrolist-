package com.metrolist.android.custom

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoBackupFileInfo(
    val fileName: String,
    val timestampMs: Long,
    val sizeBytes: Long,
)

/**
 * Тихий автоматический .json-бэкап профиля вкуса, ключей, ЧС и ручных источников
 * раз в 5 дней в приватную папку `filesDir/autobackups` с ротацией (3 последних файла).
 */
object CustomAutoBackupManager {
    private const val TAG = "CustomAutoBackup"
    private const val DIR_NAME = "autobackups"
    private const val PREFS_NAME = "metrolist_autobackup_meta"
    private const val KEY_LAST_BACKUP_MS = "last_autobackup_ms"
    private const val INTERVAL_MS = 5L * 24L * 3600L * 1_000L
    private const val MAX_FILES_TO_KEEP = 3

    suspend fun maybeRunAutoBackup(
        context: Context,
        configStore: CustomConfigStore,
        extraLikedIds: Set<String> = emptySet(),
        force: Boolean = false,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val appCtx = context.applicationContext
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L)
                if (!force && lastMs > 0L && (now - lastMs) < INTERVAL_MS) {
                    return@withContext false
                }

                val cfg = configStore.current
                val hasMeaningfulData =
                    cfg.yandexToken.isNotBlank() ||
                        cfg.vkToken.isNotBlank() ||
                        cfg.geminiApiKey.isNotBlank() ||
                        cfg.likedTracksBackup.isNotEmpty() ||
                        cfg.localArtistStats.isNotEmpty() ||
                        extraLikedIds.isNotEmpty()
                if (!force && !hasMeaningfulData) {
                    return@withContext false
                }

                val dir = File(appCtx.filesDir, DIR_NAME).apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
                val targetFile = File(dir, "autobackup_$stamp.json")
                val tmpFile = File(dir, "autobackup_$stamp.tmp")

                val payload = configStore.exportToJson(extraLikedIds = extraLikedIds)
                tmpFile.writeText(payload, Charsets.UTF_8)
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }

                rotateOldBackups(dir)
                prefs.edit().putLong(KEY_LAST_BACKUP_MS, now).apply()
                Log.d(TAG, "Auto-backup saved: ${targetFile.name} (${targetFile.length() / 1024} KB)")
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-backup skipped: ${e.message}")
                false
            }
        }

    fun listBackups(context: Context): List<AutoBackupFileInfo> {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) return emptyList()
        return dir
            .listFiles()
            ?.filter { it.isFile && it.name.startsWith("autobackup_") && it.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                AutoBackupFileInfo(
                    fileName = f.name,
                    timestampMs = f.lastModified(),
                    sizeBytes = f.length(),
                )
            }.orEmpty()
    }

    fun readLatestBackup(context: Context): String? {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        val latest =
            dir
                .listFiles()
                ?.filter { it.isFile && it.name.startsWith("autobackup_") && it.name.endsWith(".json") }
                ?.maxByOrNull { it.lastModified() }
                ?: return null
        return runCatching { latest.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun rotateOldBackups(dir: File) {
        val files =
            dir
                .listFiles()
                ?.filter { it.isFile && it.name.startsWith("autobackup_") && it.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        files.drop(MAX_FILES_TO_KEEP).forEach { it.delete() }
    }
}
