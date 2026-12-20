package com.example.hardware

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10

data class SavedAudioClip(
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val timestampMillis: Long
)

class AudioRecorderManager(private val context: Context) {
    private val recordingsDir: File = File(context.applicationContext.filesDir, "recordings").apply {
        if (!exists()) mkdirs()
    }

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeFile: File? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _playingPath = MutableStateFlow<String?>(null)
    val playingPath: StateFlow<String?> = _playingPath.asStateFlow()

    private val _clips = MutableStateFlow<List<SavedAudioClip>>(emptyList())
    val clips: StateFlow<List<SavedAudioClip>> = _clips.asStateFlow()

    init {
        refreshClips()
    }

    fun refreshClips() {
        val list = recordingsDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("m4a", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                SavedAudioClip(
                    fileName = it.name,
                    filePath = it.absolutePath,
                    sizeBytes = it.length(),
                    timestampMillis = it.lastModified()
                )
            } ?: emptyList()
        _clips.value = list
    }

    fun startRecording(): Boolean {
        if (_isRecording.value) return true
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val output = File(recordingsDir, "rekam_$stamp.m4a")
            activeFile = output

            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context.applicationContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64000)
            mr.setAudioSamplingRate(22050)
            mr.setOutputFile(output.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            _isRecording.value = true
            true
        } catch (e: Exception) {
            Log.e("AudioRecorder", "Failed to start recording", e)
            cleanupRecorder()
            false
        }
    }

    fun stopRecording(): SavedAudioClip? {
        if (!_isRecording.value) return null
        return try {
            recorder?.stop()
            val file = activeFile
            cleanupRecorder()
            refreshClips()
            file?.takeIf { it.exists() && it.length() > 0 }?.let {
                SavedAudioClip(
                    fileName = it.name,
                    filePath = it.absolutePath,
                    sizeBytes = it.length(),
                    timestampMillis = it.lastModified()
                )
            }
        } catch (e: Exception) {
            Log.e("AudioRecorder", "Failed to stop recording", e)
            activeFile?.delete()
            cleanupRecorder()
            refreshClips()
            null
        }
    }

    fun sampleLevelDb(): Double {
        if (!_isRecording.value) return -60.0
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            if (amp <= 0) -60.0
            else (20.0 * log10(amp.toDouble() / 32767.0) + 90.0).coerceIn(0.0, 110.0)
        } catch (_: Exception) {
            -40.0
        }
    }

    fun togglePlay(clip: SavedAudioClip) {
        if (_playingPath.value == clip.filePath) {
            stopPlayback()
            return
        }
        stopPlayback()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(clip.filePath)
                setOnCompletionListener {
                    stopPlayback()
                }
                prepare()
                start()
            }
            player = mp
            _playingPath.value = clip.filePath
        } catch (e: Exception) {
            Log.e("AudioRecorder", "Failed to play clip", e)
            stopPlayback()
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
        _playingPath.value = null
    }

    fun deleteClip(clip: SavedAudioClip) {
        if (_playingPath.value == clip.filePath) {
            stopPlayback()
        }
        File(clip.filePath).delete()
        refreshClips()
    }

    private fun cleanupRecorder() {
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        activeFile = null
        _isRecording.value = false
    }

    fun release() {
        stopPlayback()
        if (_isRecording.value) {
            stopRecording()
        } else {
            cleanupRecorder()
        }
    }
}
