package com.akira.island.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.akira.island.core.IslandBus
import com.akira.island.core.LangScope
import com.akira.island.data.SettingsRepo
import com.akira.island.island.ChargingAnimationOverlay
import com.akira.island.island.IslandTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Окно анимации зарядки на весь экран: отдельное окно службы поверх всего,
 * как капсула острова. Показывается по IslandBus.chargingAnim, закрывается
 * касанием, по истечении длительности из настроек или при отключении зарядки.
 */
class ChargingAnimWindow(private val context: Context, private val scope: CoroutineScope) {
    private var view: ComposeView? = null
    private var owner: OverlayLifecycleOwner? = null
    private var collectJob: Job? = null
    private var dismissJob: Job? = null
    private var generation = 0

    fun start() {
        if (collectJob != null) return
        // Сброс устаревшего true (предпросмотр при выключенном острове): иначе анимация
        // сама всплывёт при старте службы. Подключение зарядки придёт позже событием.
        IslandBus.chargingAnim.value = false
        collectJob = scope.launch {
            IslandBus.chargingAnim.collect { show ->
                withContext(Dispatchers.Main) { if (show) show() else hide() }
            }
        }
    }

    fun stop() {
        // Иначе true переживёт остановку службы и анимация всплывёт при следующем старте
        IslandBus.chargingAnim.value = false
        collectJob?.cancel()
        collectJob = null
        dismissJob?.cancel()
        dismissJob = null
        hide()
    }

    private fun show() {
        generation++
        val gen = generation
        dismissJob?.cancel()
        val seconds = SettingsRepo.current.chargingAnimSeconds.coerceIn(1, 60)
        dismissJob = scope.launch {
            delay(seconds * 1000L)
            if (gen == generation) IslandBus.chargingAnim.value = false
        }
        if (view != null) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                IslandTheme {
                    LangScope {
                        ChargingAnimationOverlay { IslandBus.chargingAnim.value = false }
                    }
                }
            }
        }
        val lifecycle = OverlayLifecycleOwner()
        lifecycle.create()
        lifecycle.attach(compose)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "OrbitBarCharging"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val added = runCatching { wm.addView(compose, params) }.isSuccess
        if (added) {
            view = compose
            owner = lifecycle
        } else {
            lifecycle.destroy()
            IslandBus.chargingAnim.value = false
        }
    }

    private fun hide() {
        generation++
        dismissJob?.cancel()
        dismissJob = null
        val v = view ?: return
        view = null
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { wm?.removeView(v) }
        owner?.destroy()
        owner = null
    }
}
