package com.jb.contador

import android.app.Application

class ContadorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CounterStore.init(this)
    }
}
