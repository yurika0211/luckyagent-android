package com.luckyagent.android

import android.app.Application
import com.luckyagent.android.data.AppContainer

class LuckyAgentApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.FLUTTER_TASK_DETAIL) {
            val trial = getSharedPreferences("m1_flutter", MODE_PRIVATE)
            if (trial.getBoolean("in_progress", false)) {
                trial.edit().putBoolean("enabled", false).remove("in_progress").apply()
            }
        }
        container = AppContainer(this)
    }
}
