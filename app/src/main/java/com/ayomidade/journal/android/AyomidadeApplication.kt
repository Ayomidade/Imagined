package com.ayomidade.journal.android

import android.app.Application

class AyomidadeApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
