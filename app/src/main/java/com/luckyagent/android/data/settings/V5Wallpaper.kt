package com.luckyagent.android.data.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import com.luckyagent.android.R

internal enum class V5Wallpaper(val key: String, val label: String, @DrawableRes val drawable: Int) {
    Dusk("dusk", "暮色山景", R.drawable.v5_wall_0),
    Green("green", "青色山景", R.drawable.v5_wall_1);

    fun resourceUri(context: Context): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath(drawable.toString())
        .build()
}
