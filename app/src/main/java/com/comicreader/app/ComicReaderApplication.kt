package com.comicreader.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.comicreader.app.data.sync.ProgressSync
import dagger.hilt.android.HiltAndroidApp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import javax.inject.Inject

@HiltAndroidApp
class ComicReaderApplication : Application() {

    @Inject lateinit var progressSync: ProgressSync
    
    override fun onCreate() {
        super.onCreate()
        
        // Inicializar PDFBox para lectura de PDFs
        PDFBoxResourceLoader.init(applicationContext)

        // Progreso entre dispositivos: al abrir la app se trae lo leído en
        // otros, y al salir se sube lo leído en este
        progressSync.start()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = progressSync.requestSync()
            override fun onStop(owner: LifecycleOwner) = progressSync.requestSync()
        })
    }
}
