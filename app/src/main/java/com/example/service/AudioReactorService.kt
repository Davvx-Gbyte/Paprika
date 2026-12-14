package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.PrismRuntimeStore
import com.example.physics.AudioReactiveFrame
import com.example.physics.AudioSourceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class AudioReactorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PrismRuntimeStore.ensureInitialized(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }

            ACTION_START_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = getParcelableIntentExtra(intent, EXTRA_RESULT_DATA)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || resultCode != Activity.RESULT_OK || data == null) {
                    startMicModeOrFail()
                    return START_NOT_STICKY
                }
                startProjectionMode(resultCode, data)
            }

            ACTION_START_MIC -> {
                startMicModeOrFail()
            }

            else -> {
                stopCaptureAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startProjectionMode(resultCode: Int, data: Intent) {
        if (!hasRecordAudioPermission()) {
            PrismRuntimeStore.postStatusMessage(R.string.msg_mic_permission_needed)
            stopCaptureAndSelf()
            return
        }
        stopCurrentCapture()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                PrismRuntimeStore.NOTIF_ID_AUDIO,
                buildNotification(AudioSourceMode.SCREEN_AUDIO),
                fgsType,
            )
        } catch (_: Throwable) {
            PrismRuntimeStore.postStatusMessage(R.string.msg_audio_capture_failed)
            stopCaptureAndSelf()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val manager = getSystemService(MediaProjectionManager::class.java)
                val projection = manager?.getMediaProjection(resultCode, data)
                if (projection == null) {
                    startMicModeOrFail()
                    return
                }
                projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
                mediaProjection = projection

                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val minBuffer = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(FRAME_SAMPLES * 2)

                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()

                @SuppressLint("MissingPermission")
                val record = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuffer * 2)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()

                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    record.release()
                    startMicModeOrFail()
                    return
                }

                audioRecord = record
                launchAnalysisLoop(record, AudioSourceMode.SCREEN_AUDIO)
            } catch (_: Throwable) {
                startMicModeOrFail()
            }
        }
    }

    private fun startMicModeOrFail() {
        if (!hasRecordAudioPermission()) {
            PrismRuntimeStore.postStatusMessage(R.string.msg_mic_permission_needed)
            stopCaptureAndSelf()
            return
        }
        stopCurrentCapture()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                PrismRuntimeStore.NOTIF_ID_AUDIO,
                buildNotification(AudioSourceMode.MICROPHONE),
                fgsType,
            )

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(FRAME_SAMPLES * 2)

            @SuppressLint("MissingPermission")
            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2,
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                PrismRuntimeStore.postStatusMessage(R.string.msg_audio_capture_failed)
                stopCaptureAndSelf()
                return
            }

            audioRecord = record
            launchAnalysisLoop(record, AudioSourceMode.MICROPHONE)
        } catch (_: Throwable) {
            PrismRuntimeStore.postStatusMessage(R.string.msg_audio_capture_failed)
            stopCaptureAndSelf()
        }
    }

    private fun launchAnalysisLoop(record: AudioRecord, mode: AudioSourceMode) {
        val gain = if (mode == AudioSourceMode.SCREEN_AUDIO) 3.4f else 4.2f
        PrismRuntimeStore.updateAudioFrame(AudioReactiveFrame(source = mode, timestampMs = SystemClock.uptimeMillis()))

        captureJob = serviceScope.launch {
            val buffer = ShortArray(FRAME_SAMPLES)
            var lpState = 0f
            var avgEnergy = 0.04f
            var lastBeatMs = 0L

            try {
                record.startRecording()
            } catch (_: Throwable) {
                PrismRuntimeStore.postStatusMessage(R.string.msg_audio_capture_failed)
                stopCaptureAndSelf()
                return@launch
            }

            while (isActive) {
                val read = try {
                    record.read(buffer, 0, buffer.size)
                } catch (_: Throwable) {
                    -1
                }
                if (read <= 0) continue

                var sumSq = 0.0
                var bassSq = 0.0
                val bands = FloatArray(12)
                val chunk = max(1, read / bands.size)
                var prevSample = 0f

                for (i in 0 until read) {
                    val sample = buffer[i] / 32768f
                    sumSq += sample * sample

                    // Single-pole low-pass for kick & bass punch (~190 Hz at 44.1 kHz)
                    lpState += 0.028f * (sample - lpState)
                    bassSq += lpState * lpState

                    val bandIdx = (i / chunk).coerceIn(0, bands.size - 1)
                    val diff = abs(sample - prevSample)
                    val blended = abs(sample) * 0.65f + diff * 0.55f
                    bands[bandIdx] += blended
                    prevSample = sample
                }

                val rms = (sqrt(sumSq / read).toFloat() * gain).coerceIn(0f, 1.4f)
                val bass = (sqrt(bassSq / read).toFloat() * (gain * 1.45f)).coerceIn(0f, 1.4f)
                for (b in bands.indices) {
                    bands[b] = ((bands[b] / chunk) * gain * 1.35f).coerceIn(0f, 1.35f)
                }

                val energy = bass * 0.68f + rms * 0.32f
                avgEnergy = avgEnergy * 0.90f + energy * 0.10f
                val now = SystemClock.uptimeMillis()
                val beat = if (energy > 0.14f && energy > avgEnergy * 1.46f && now - lastBeatMs > 125L) {
                    lastBeatMs = now
                    ((energy - avgEnergy) * 2.1f + bass * 0.35f).coerceIn(0.26f, 1.25f)
                } else {
                    0f
                }

                PrismRuntimeStore.updateAudioFrame(
                    AudioReactiveFrame(
                        amplitude = rms,
                        bass = bass,
                        beatStrength = beat,
                        bands = bands,
                        source = mode,
                        timestampMs = now,
                    ),
                )
            }
        }
    }

    private fun stopCurrentCapture() {
        captureJob?.cancel()
        captureJob = null
        try {
            audioRecord?.stop()
        } catch (_: IllegalStateException) {
        }
        try {
            audioRecord?.release()
        } catch (_: Throwable) {
        }
        audioRecord = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Throwable) {
        }
        mediaProjection = null
    }

    private fun stopCaptureAndSelf() {
        stopCurrentCapture()
        PrismRuntimeStore.resetAudioOff()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopCurrentCapture()
        PrismRuntimeStore.resetAudioOff()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildNotification(mode: AudioSourceMode): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AudioReactorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (mode == AudioSourceMode.SCREEN_AUDIO) {
            getString(R.string.notif_audio_title_system)
        } else {
            getString(R.string.notif_audio_title_mic)
        }
        return NotificationCompat.Builder(this, PrismRuntimeStore.CHANNEL_AUDIO)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_audio_body))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_action_stop_audio), stopIntent)
            .build()
    }

    private fun getParcelableIntentExtra(intent: Intent, key: String): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(key)
        }
    }

    companion object {
        private const val ACTION_START_PROJECTION = "com.example.action.START_PROJECTION_AUDIO"
        private const val ACTION_START_MIC = "com.example.action.START_MIC_AUDIO"
        private const val ACTION_STOP = "com.example.action.STOP_AUDIO"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val SAMPLE_RATE = 44100
        private const val FRAME_SAMPLES = 1024

        fun startProjection(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, AudioReactorService::class.java).apply {
                action = ACTION_START_PROJECTION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startMicrophone(context: Context) {
            val intent = Intent(context, AudioReactorService::class.java).apply {
                action = ACTION_START_MIC
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AudioReactorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
