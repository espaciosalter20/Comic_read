package com.comicreader.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

@HiltAndroidApp
class ComicReaderApplication : Application() {
    
    override fun onCreate() {
        super.onCreate()
        
        // Inicializar PDFBox para lectura de PDFs
        PDFBoxResourceLoader.init(applicationContext)
    }
}
