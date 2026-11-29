package com.metrolist.android.custom

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoBackupInfo(
    val fileName: String,
    val timestampMs: Long,
    val sizeBytes: Long,
)

/**
 * Тихий автобэкап полного `.json`-профиля (ключи, лайки, вкус, источники, ЧС, цензура)
 * раз в 5 дней в приватную папку с ротацией последних 3 файлов.
 */
object CustomAutoBackupManager {
    private const val TAG = "CustomAutoBackup"
    private const val DIR_NAME = "autobackups"
    private const val FILE_PREFIX = "metrolist_auto_"
    private const val FILE_SUFFIX = ".json"
    private const val PREFS_NAME = "stocky_autobackup_prefs"
    private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
    private const val AUTO_BACKUP_INTERVAL_MS = 5L * 24L * 60L * 60L * 1_000L
    private const val MAX_ROTATED_FILES = 3

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun runIfDue(
        appContext: Context,
        configStore: CustomConfigStore,
        extraLikedIds: Set<String> = emptySet(),
    ) {
        val ctx = appContext.applicationContext
        ioScope.launch {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong(KEY_LAST_BACKUP_MS, 0L)
            if (now - last < AUTO_BACKUP_INTERVAL_MS && listBackups(ctx).isNotEmpty()) {
                return@launch
            }
            val cfg = configStore.current
            val hasMeaningfulData =
                cfg.yandexToken.isNotBlank() ||
                    cfg.vkToken.isNotBlank() ||
                    cfg.geminiApiKey.isNotBlank() ||
                    cfg.likedTracksBackup.isNotEmpty() ||
                    cfg.localArtistStats.isNotEmpty() ||
                    extraLikedIds.isNotEmpty()
            if (!hasMeaningfulData) return@launch

            createBackupNow(ctx, configStore, extraLikedIds)
        }
    }

    fun createBackupNow(
        appContext: Context,
        configStore: CustomConfigStore,
        extraLikedIds: Set<String> = emptySet(),
    ): AutoBackupInfo? {
        val ctx = appContext.applicationContext
        return runCatching {
            val dir = File(ctx.filesDir, DIR_NAME).apply { mkdirs() }
            val now = System.currentTimeMillis()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
            val target = File(dir, "$FILE_PREFIX$stamp$FILE_SUFFIX")
            val tmp = File(dir, "$FILE_PREFIX$stamp.tmp")
            val payload = configStore.exportToJson(extraLikedIds = extraLikedIds)
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_BACKUP_MS, now)
                .apply()
            rotateBackups(dir)
            Log.d(TAG, "Auto-backup created: ${target.name} (${target.length()} bytes)")
            AutoBackupInfo(
                fileName = target.name,
                timestampMs = now,
                sizeBytes = target.length(),
            )
        }.onFailure { err ->
            Log.w(TAG, "Auto-backup failed: ${err.message}")
        }.getOrNull()
    }

    fun listBackups(appContext: Context): List<AutoBackupInfo> {
        val dir = File(appContext.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) return emptyList()
        return dir
            .listFiles()
            ?.filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) && it.length() > 16L }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                AutoBackupInfo(
                    fileName = it.name,
                    timestampMs = it.lastModified(),
                    sizeBytes = it.length(),
                )
            }.orEmpty()
    }

    fun readLatestBackup(appContext: Context): String? {
        val dir = File(appContext.applicationContext.filesDir, DIR_NAME)
        val latest =
            dir
                .listFiles()
                ?.filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) && it.length() > 16L }
                ?.maxByOrNull { it.lastModified() }
                ?: return null
        return runCatching { latest.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun rotateBackups(dir: File) {
        val files =
            dir
                .listFiles()
                ?.filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        files.drop(MAX_ROTATED_FILES).forEach { it.delete() }
    }
}
