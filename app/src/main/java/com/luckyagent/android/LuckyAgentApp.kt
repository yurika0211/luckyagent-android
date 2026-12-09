package com.luckyagent.android

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.luckyagent.android.data.AppContainer
import com.luckyagent.android.data.api.SharedHttpClient

class LuckyAgentApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { SharedHttpClient.base }
            .build()
}
