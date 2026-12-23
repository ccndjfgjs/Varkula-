package com.varkula.app.net

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Репозиторий, откуда берутся релизы с APK. */
const val RELEASE_REPO = "ccndjfgjs/Varkula-"

/** Имя APK-файла, который прикладывается к релизу. */
const val RELEASE_APK_NAME = "varkula-release.apk"

/** Релиз с приложением: версия, текст изменений (из CHANGELOG.md) и ссылка на APK. */
data class ReleaseInfo(val version: String, val notes: String, val apkUrl: String)

private val updateHttp = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

/** Последний опубликованный релиз или null, если APK-файла в нём нет. */
suspend fun fetchLatestRelease(context: Context): ReleaseInfo? = withContext(Dispatchers.IO) {
    val l10n = AppLocale.localizedContext(context)
    val req = Request.Builder()
        .url("https://api.github.com/repos/$RELEASE_REPO/releases/latest")
        .header("Accept", "application/vnd.github+json")
        .build()
    updateHttp.newCall(req).execute().use { resp ->
        if (resp.code == 404) return@withContext null
        if (!resp.isSuccessful) throw LlmException(l10n.getString(R.string.update_check_http, resp.code))
        parseRelease(resp.body?.string().orEmpty())
    }
}

/** Разбирает ответ GitHub API о релизе. */
internal fun parseRelease(json: String): ReleaseInfo? {
    val root = Json.parseToJsonElement(json).jsonObject
    val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
    val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val apk = root["assets"]?.jsonArray?.firstOrNull {
        it.jsonObject["name"]?.jsonPrimitive?.contentOrNull == RELEASE_APK_NAME
    }?.jsonObject?.get("browser_download_url")?.jsonPrimitive?.contentOrNull ?: return null
    return ReleaseInfo(version = tag.removePrefix("v"), notes = notes, apkUrl = apk)
}

/** true, если [remote] новее [current]: сравнение по числовым частям (0.2.0 > 0.1.9). */
fun isNewerVersion(remote: String, current: String): Boolean {
    fun parts(v: String) = v.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
    val a = parts(remote)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

/**
 * Скачивает APK в папку обновлений кэша приложения.
 * [onProgress] получает проценты 0..100, если сервер сообщил размер файла.
 */
suspend fun downloadApk(context: Context, release: ReleaseInfo, onProgress: (Int) -> Unit = {}): File =
    withContext(Dispatchers.IO) {
        val l10n = AppLocale.localizedContext(context)
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, RELEASE_APK_NAME)
        target.delete()
        val req = Request.Builder().url(release.apkUrl).build()
        updateHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw LlmException(l10n.getString(R.string.update_download_http, resp.code))
            val body = resp.body ?: throw LlmException(l10n.getString(R.string.update_download_empty))
            val total = body.contentLength()
            var done = 0L
            var lastPercent = -1
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        }
        target
    }

/**
 * true, если скачанный APK подписан тем же ключом, что установленное приложение.
 * Иначе Android молча отказывает в установке поверх. До Android 9 проверку не делаем.
 */
fun signaturesMatchInstalled(context: Context, apk: File): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
    val pm = context.packageManager
    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        .signingInfo?.apkContentsSigners ?: return true
    val archive = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        ?: return false
    val fresh = archive.signingInfo?.apkContentsSigners ?: return false
    return fresh.any { f -> installed.any { it == f } }
}

/** Открывает системный установщик для скачанного APK. Нужно разрешение «Установка неизвестных приложений». */
fun installIntent(context: Context, apk: File): Intent {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Экран настроек, где разрешается установка приложений из этого приложения. */
fun unknownSourcesIntent(context: Context): Intent =
    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
