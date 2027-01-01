package com.ras4ek.books

import android.app.Application
import android.content.Context
import com.ras4ek.books.data.BookRepository
import com.ras4ek.books.data.Store
import com.ras4ek.books.tts.TtsController

class RastekApp : Application() {
    lateinit var store: Store
        private set
    lateinit var repository: BookRepository
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        repository = BookRepository(this, store)
        TtsController.init(this, store)
    }
}

val Context.rastekApp: RastekApp
    get() = applicationContext as RastekApp
