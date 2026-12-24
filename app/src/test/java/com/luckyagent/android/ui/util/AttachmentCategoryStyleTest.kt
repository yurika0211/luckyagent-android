package com.luckyagent.android.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentCategoryStyleTest {
    @Test
    fun mapsFilesAndMimeTypesThroughVisualKindToCategoryTonesAndLabels() {
        val cases = listOf(
            Triple("report.pdf", null, AttachmentCategoryTone.Pdf to "PDF"),
            Triple("Main.kt", null, AttachmentCategoryTone.Code to "代码"),
            Triple("index.htm", null, AttachmentCategoryTone.Code to "代码"),
            Triple("sheet.xlsx", null, AttachmentCategoryTone.Spreadsheet to "表格"),
            Triple("pack.zip", null, AttachmentCategoryTone.Archive to "压缩包"),
            Triple("notes.md", null, AttachmentCategoryTone.Document to "文档"),
            Triple("photo.png", null, AttachmentCategoryTone.Image to "图片"),
            Triple("voice.mp3", null, AttachmentCategoryTone.Audio to "音频"),
            Triple("clip.mp4", null, AttachmentCategoryTone.Video to "视频"),
            Triple("blob.bin", "application/octet-stream", AttachmentCategoryTone.Generic to "文件"),
        )
        for ((name, mime, expected) in cases) {
            val kind = fileVisualKind(name, mime)
            assertEquals("tone for $name", expected.first, attachmentCategoryTone(kind))
            assertEquals("label for $name", expected.second, attachmentCategoryLabel(kind))
        }

        val htmlKind = fileVisualKind("page.htm", "text/html")
        assertEquals(AttachmentCategoryTone.Html, attachmentCategoryTone(htmlKind, isHtml = true))
        assertEquals("HTML", attachmentCategoryLabel(htmlKind, isHtml = true))
    }
}