package com.luckyagent.android.ui

import com.luckyagent.android.data.media.CaptureTarget

/** In-memory request origins survive activity recreation without writing credentials to a Bundle. */
internal class ChatPickerRequests {
    var visualOrigin: AppUiState? = null
    var fileOrigin: AppUiState? = null
    var cameraOrigin: AppUiState? = null
    var cameraTarget: CaptureTarget? = null
    var microphoneOrigin: AppUiState? = null

    fun dispose() {
        cameraTarget?.file?.delete()
        cameraTarget = null
        visualOrigin = null
        fileOrigin = null
        cameraOrigin = null
        microphoneOrigin = null
    }
}
