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
        registerComponentCallbacks(object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                // Drop caches under memory pressure.
                System.gc()
            }
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}
            override fun onLowMemory() { System.gc() }
        })
    }
}
