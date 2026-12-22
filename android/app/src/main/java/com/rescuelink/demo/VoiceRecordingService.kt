package com.rescuelink.demo

import com.rescuelink.core.SarRecorder

/** Records on-device audio for transcription. Audio is never uploaded or saved by the UI. */
internal interface VoiceRecordingService {
    fun start(onComplete: (FloatArray) -> Unit, onError: (String) -> Unit)
    fun stop()
}

internal class SarVoiceRecordingService : VoiceRecordingService {
    private val recorder = SarRecorder()
    override fun start(onComplete: (FloatArray) -> Unit, onError: (String) -> Unit) =
        recorder.start(onComplete, onError)
    override fun stop() = recorder.stop()
}
