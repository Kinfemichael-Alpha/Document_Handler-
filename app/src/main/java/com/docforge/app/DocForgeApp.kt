package com.docforge.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class DocForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
    }
}
