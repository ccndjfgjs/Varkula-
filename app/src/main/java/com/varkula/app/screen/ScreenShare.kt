package com.varkula.app.screen

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Демонстрация экрана: пользователь выбирает окно или экран в системном диалоге,
 * а приложение прикладывает последний кадр к сообщению.
 */
object ScreenShare {
    val active = MutableStateFlow(false)

    /** Открывает системный диалог выбора окна; задаётся экраном, который умеет запускать Activity. */
    var launchRequest: ((Intent) -> Unit)? = null

    @Volatile
    internal var latest: Bitmap? = null

    fun start(context: Context): Boolean {
        val launch = launchRequest ?: return false
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        launch(mpm.createScreenCaptureIntent())
        return true
    }

    /** Вызывается, когда пользователь подтвердил демонстрацию в системном диалоге. */
    fun onConsent(context: Context, resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java)
            .putExtra(ScreenCaptureService.EXTRA_CODE, resultCode)
            .putExtra(ScreenCaptureService.EXTRA_DATA, data)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, ScreenCaptureService::class.java))
    }

    /** Сохраняет последний кадр в JPEG; null, если кадр ещё не пришёл. */
    fun captureTo(dest: File): File? {
        val bmp = latest ?: return null
        dest.parentFile?.mkdirs()
        dest.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return dest
    }
}
