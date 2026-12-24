package com.luckyagent.android.ui.util

/** Display kind for a non-media file. Download routing still uses document. */
enum class FileVisualKind {
    Pdf,
    Archive,
    Code,
    Spreadsheet,
    Document,
    Image,
    Audio,
    Video,
    Unknown,
}

private val archiveExtensions = setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "xz", "rar")
private val codeExtensions = setOf(
    "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "go", "rs", "c", "h", "cc", "cpp", "hpp",
    "cs", "rb", "php", "swift", "sh", "bash", "zsh", "sql", "json", "yaml", "yml", "toml", "xml",
    "html", "htm", "css", "scss",
)
private val spreadsheetExtensions = setOf("xls", "xlsx", "csv", "ods", "tsv")
private val documentExtensions = setOf("doc", "docx", "txt", "md", "markdown", "rtf", "odt", "pdf")
private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "avif", "heic", "ico")
private val audioExtensions = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus", "amr")
private val videoExtensions = setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp")

fun fileExtension(fileName: String?): String {
    val name = fileName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
    val dot = name.lastIndexOf('.')
    if (dot <= 0 || dot == name.lastIndex - 1) return ""
    return name.substring(dot + 1).lowercase()
}

fun fileVisualKind(fileName: String?, mimeType: String? = null): FileVisualKind {
    val mime = mimeType.orEmpty().lowercase().substringBefore(';').trim()
    val extension = fileExtension(fileName)
    return when {
        extension == "pdf" || mime == "application/pdf" -> FileVisualKind.Pdf
        extension in imageExtensions || mime.startsWith("image/") -> FileVisualKind.Image
        extension in audioExtensions || mime.startsWith("audio/") -> FileVisualKind.Audio
        extension in videoExtensions || mime.startsWith("video/") -> FileVisualKind.Video
        extension in archiveExtensions || mime.contains("zip") || mime.contains("compressed") ||
            mime.contains("x-tar") || mime.contains("gzip") || mime.contains("x-7z") -> FileVisualKind.Archive
        extension in spreadsheetExtensions || mime.contains("spreadsheet") || mime.contains("excel") ||
            mime == "text/csv" -> FileVisualKind.Spreadsheet
        extension in codeExtensions || mime.contains("javascript") || mime.contains("typescript") ||
            mime == "text/x-python" || mime == "text/x-go" || mime == "text/x-rust" ||
            mime == "application/json" || mime == "application/xml" || mime == "text/html" -> FileVisualKind.Code
        extension in documentExtensions || mime.startsWith("text/") || mime.contains("word") ||
            mime.contains("document") -> FileVisualKind.Document
        else -> FileVisualKind.Unknown
    }
}

fun fileVisualLabel(kind: FileVisualKind): String = when (kind) {
    FileVisualKind.Pdf -> "PDF"
    FileVisualKind.Archive -> "压缩包"
    FileVisualKind.Code -> "代码"
    FileVisualKind.Spreadsheet -> "表格"
    FileVisualKind.Document -> "文档"
    FileVisualKind.Image -> "图片"
    FileVisualKind.Audio -> "音频"
    FileVisualKind.Video -> "视频"
    FileVisualKind.Unknown -> "文件"
}

fun fileVisualLabel(fileName: String?, mimeType: String? = null): String =
    fileVisualLabel(fileVisualKind(fileName, mimeType))

enum class AttachmentCategoryTone {
    Pdf,
    Code,
    Spreadsheet,
    Archive,
    Document,
    Image,
    Audio,
    Video,
    Html,
    Generic,
}

fun attachmentCategoryTone(
    kind: FileVisualKind,
    isHtml: Boolean = false,
): AttachmentCategoryTone =
    if (isHtml) {
        AttachmentCategoryTone.Html
    } else {
        when (kind) {
            FileVisualKind.Pdf -> AttachmentCategoryTone.Pdf
            FileVisualKind.Code -> AttachmentCategoryTone.Code
            FileVisualKind.Spreadsheet -> AttachmentCategoryTone.Spreadsheet
            FileVisualKind.Archive -> AttachmentCategoryTone.Archive
            FileVisualKind.Document -> AttachmentCategoryTone.Document
            FileVisualKind.Image -> AttachmentCategoryTone.Image
            FileVisualKind.Audio -> AttachmentCategoryTone.Audio
            FileVisualKind.Video -> AttachmentCategoryTone.Video
            FileVisualKind.Unknown -> AttachmentCategoryTone.Generic
        }
    }

fun attachmentCategoryLabel(
    kind: FileVisualKind,
    isHtml: Boolean = false,
): String = if (isHtml) "HTML" else fileVisualLabel(kind)