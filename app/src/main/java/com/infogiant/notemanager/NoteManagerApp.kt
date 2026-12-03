package com.infogiant.notemanager

import android.app.Application
import com.infogiant.notemanager.data.local.NoteManagerDatabase
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class NoteManagerApp : Application() {
    val database: NoteManagerDatabase by lazy {
        NoteManagerDatabase.getInstance(this)
    }

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
    }
}
