package com.comicreader.app.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Window
import android.view.WindowManager

/**
 * Mantiene la pantalla encendida mientras se lee. Si se pide, deja de hacerlo
 * tras [IDLE_LIMIT_MS] sin tocar la pantalla, para no gastar batería con un
 * cómic olvidado abierto; al tocarla de nuevo, vuelve a mantenerla encendida.
 *
 * La actividad debe avisar de cada toque con [onInteraction]. Usar solo desde
 * el hilo principal.
 */
class ScreenAwake(private val window: Window) {

    private val handler = Handler(Looper.getMainLooper())
    private var keepOn = false
    private var sleepWhenIdle = false
    private var lastInteraction = 0L
    private var holding = false

    private val checkIdle = object : Runnable {
        override fun run() {
            val remaining = lastInteraction + IDLE_LIMIT_MS - SystemClock.uptimeMillis()
            if (remaining > 0) handler.postDelayed(this, remaining) else release()
        }
    }

    /** Empieza a leer, o cambian los ajustes. Con [keepOn] a false manda el teléfono. */
    fun start(keepOn: Boolean, sleepWhenIdle: Boolean) {
        release()
        this.keepOn = keepOn
        this.sleepWhenIdle = sleepWhenIdle
        onInteraction()
    }

    /** Se sale del lector: la pantalla vuelve a apagarse como siempre. */
    fun stop() {
        keepOn = false
        release()
    }

    fun onInteraction() {
        if (!keepOn) return
        lastInteraction = SystemClock.uptimeMillis()
        if (holding) return
        holding = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (sleepWhenIdle) handler.postDelayed(checkIdle, IDLE_LIMIT_MS)
    }

    private fun release() {
        handler.removeCallbacks(checkIdle)
        if (holding) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        holding = false
    }

    companion object {
        const val IDLE_LIMIT_MINUTES = 10
        private const val IDLE_LIMIT_MS = IDLE_LIMIT_MINUTES * 60_000L
    }
}
