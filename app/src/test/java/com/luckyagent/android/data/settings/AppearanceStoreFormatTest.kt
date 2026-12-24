package com.luckyagent.android.data.settings

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppearanceStoreFormatTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun avatarFormatUsesPngForAlphaAndJpegForBackgrounds() {
        assertEquals(Bitmap.CompressFormat.PNG, avatarCompressFormatForFileName("avatar.png"))
        assertEquals(Bitmap.CompressFormat.PNG, avatarCompressFormatForFileName("AVATAR.PNG "))
        assertEquals(100, avatarCompressQualityForFileName("avatar.png"))
        assertEquals(Bitmap.CompressFormat.JPEG, avatarCompressFormatForFileName("chat-background.jpg"))
        assertEquals(85, avatarCompressQualityForFileName("chat-background.jpg"))
    }

    @Test
    fun resolveAvatarFilePrefersExactOrPngAndFallsBackToLegacyJpg() {
        val dir = tempFolder.newFolder("appearance")
        assertNull(resolveAvatarFile(dir, ""))
        assertNull(resolveAvatarFile(dir, AppearanceStore.AVATAR_FILE))

        val legacyJpg = File(dir, AppearanceStore.LEGACY_AVATAR_FILE).apply { writeText("jpg") }
        assertEquals(legacyJpg, resolveAvatarFile(dir, AppearanceStore.AVATAR_FILE))
        assertEquals(legacyJpg, resolveAvatarFile(dir, AppearanceStore.LEGACY_AVATAR_FILE))

        val png = File(dir, AppearanceStore.AVATAR_FILE).apply { writeText("png") }
        assertEquals(png, resolveAvatarFile(dir, AppearanceStore.AVATAR_FILE))
        assertEquals(legacyJpg, resolveAvatarFile(dir, AppearanceStore.LEGACY_AVATAR_FILE))
    }

    @Test
    fun detectsExifOrientationsAndAdvancesRevisionMonotonically() {
        assertFalse(exifOrientationNeedsTransform(ExifInterface.ORIENTATION_UNDEFINED))
        assertFalse(exifOrientationNeedsTransform(ExifInterface.ORIENTATION_NORMAL))
        listOf(
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
            ExifInterface.ORIENTATION_ROTATE_180,
            ExifInterface.ORIENTATION_FLIP_VERTICAL,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270,
        ).forEach { orientation ->
            assertTrue("orientation=$orientation", exifOrientationNeedsTransform(orientation))
        }
        assertFalse(exifOrientationNeedsTransform(9))

        assertEquals(1001L, nextAppearanceVersion(currentVersion = 1000L, nowMs = 500L))
        assertEquals(2500L, nextAppearanceVersion(currentVersion = 1000L, nowMs = 2500L))
    }
}
