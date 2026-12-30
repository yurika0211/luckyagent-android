package com.luckyagent.android.data.settings

import android.content.Context
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V5WallpaperInstrumentedTest {
    @Test fun bothPackagedWallpapersDecodeThroughThePhotoImportPath() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testFile = "test-v5-wallpaper.jpg"
        val samples = V5Wallpaper.entries.map { preset ->
            try {
                assertTrue(AppearanceStore.importImage(context, preset.resourceUri(context), testFile, 1600))
                val image = BitmapFactory.decodeFile(AppearanceStore.file(context, testFile).path)
                try {
                    assertEquals(1600, image.height)
                    image.getPixel(image.width / 2, image.height / 3)
                } finally {
                    image.recycle()
                }
            } finally {
                AppearanceStore.clear(context, testFile)
            }
        }
        assertNotEquals(samples[0], samples[1])
    }
}
