package com.docforge.app

import android.app.Application
import com.docforge.app.ui.AppErrors
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class DocForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        // Log unexpected crashes before the system handler runs (see AppErrors).
        AppErrors.installCrashGuard()
    }
}
