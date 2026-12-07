package com.cw.stocklocator

import android.app.Application
import com.cw.stocklocator.data.prefs.SettingsStore
import com.cw.stocklocator.data.repo.MaterialRepository

/**
 * 应用级单例容器（不引入 DI 框架，保持依赖体积可控）。
 */
class StockApp : Application() {

    lateinit var repository: MaterialRepository
        private set

    lateinit var settings: SettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        repository = MaterialRepository(this)
        settings = SettingsStore(this)
    }
}
