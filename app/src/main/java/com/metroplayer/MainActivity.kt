package com.metroplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.metroplayer.ui.MetroRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val app = application as MetroApp

        setContent {
            val ctx = LocalContext.current
            val audioPerm = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

            fun has(p: String) =
                ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

            var granted by remember { mutableStateOf(has(audioPerm)) }

            val launcher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { granted = has(audioPerm) }

            val request: () -> Unit = {
                val missing = mutableListOf<String>()
                if (!has(audioPerm)) missing.add(audioPerm)
                if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) {
                    missing.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
            }

            LaunchedEffect(Unit) { request() }

            MetroRoot(app, granted, request)
        }
    }

    private var volToast: android.widget.Toast? = null

    /** Во время трансляции на Google Cast кнопки громкости телефона меняют громкость телевизора. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP || code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            val app = application as MetroApp
            if (app.cast.active?.isCast == true) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                    val pct = app.cast.adjustVolume(if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) 0.05f else -0.05f)
                    if (pct != null) {
                        volToast?.cancel()
                        volToast = android.widget.Toast.makeText(this, tr("громкость ТВ: %s%", pct), android.widget.Toast.LENGTH_SHORT)
                            .also { it.show() }
                        return true
                    }
                } else {
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        // скачали/удалили треки, пока приложение было свёрнуто — список обновится сам
        (application as MetroApp).refreshLibrary()
    }
}
