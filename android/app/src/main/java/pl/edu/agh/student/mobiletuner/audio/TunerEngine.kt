package pl.edu.agh.student.mobiletuner.audio

import android.Manifest
import android.content.Context
import android.media.AudioFormat
import android.media.AudioFormat.CHANNEL_IN_MONO
import android.media.AudioFormat.ENCODING_PCM_FLOAT
import android.media.AudioManager
import android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource.UNPROCESSED
import android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION
import android.os.Process
import androidx.annotation.RequiresPermission
import uniffi.dsp_core.Tuner
import uniffi.dsp_core.TunerConfig
import uniffi.dsp_core.TunerResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

// Called on the DSP thread after each plot frame is published (~ 30 times per sec)
fun interface PlotListener { fun onPlotFrame() }

// Called on the DSP thread when the target note has been held in tune, once per streak
fun interface TunedListener { fun onTuned(midi: Int) }

class TunerEngine(context: Context) : AutoCloseable {
    @Volatile var latest = Snapshot.EMPTY
        private set

    @Volatile private var running = false
    @Volatile private var tuner: Tuner? = null
    @Volatile private var targetMidi = 69

    @Volatile private var learnRequested = false
    val isLearningNoise: Boolean
        get() = learnRequested

    private var thread: Thread? = null

    // Analysis parameters default in dsp-core (TunerConfig); only the rate is ours.
    private val config = TunerConfig(sampleRate = SAMPLE_RATE_HZ.toUInt())
    private val hopBytes = config.hopSize.toInt() * 4
    private val pcm = ByteBuffer.allocateDirect(hopBytes).order(ByteOrder.nativeOrder())
    private val noise = ByteBuffer.allocateDirect(NOISE_HOPS * hopBytes).order(ByteOrder.nativeOrder())

    private val audioManager = context.getSystemService(AudioManager::class.java)

    // plot-related
    val grid = SpectrumGrid(SAMPLE_RATE_HZ, config.fftSize.toInt(), config.minHz, config.maxHz)
    val plot = TripleBuffer(SpectrumGrid.POINTS)

    @Volatile var plotListener: PlotListener? = null
    @Volatile var tunedListener: TunedListener? = null
    @Volatile var ghost: FloatArray? = null
        private set

    private var nextPlotNs = 0L

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start() {
        if (running) return
        val record = AudioRecord.Builder()
            .setAudioSource(if (unprocessedSupported()) UNPROCESSED else VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(ENCODING_PCM_FLOAT)
                    .setSampleRate(SAMPLE_RATE_HZ)
                    .setChannelMask(CHANNEL_IN_MONO)
                    .build())
            .setBufferSizeInBytes(
                maxOf(
                    AudioRecord.getMinBufferSize(
                        SAMPLE_RATE_HZ, CHANNEL_IN_MONO, ENCODING_PCM_FLOAT
                    ),
                    hopBytes * 4))
            .build()
        // Fails when another app holds the mic; startRecording() would then throw on the DSP thread.
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            latest = Snapshot(null, null, 0, 0, "microphone unavailable", null)
            return
        }

        var coreError: String? = null
        if (tuner == null) tuner = try{
            Tuner(config).also { it.setTarget(targetMidi) }
        } catch (e: Exception) {
            coreError = e.message
            null
        }
        ghost = tuner?.let { ghostFor(it) }
        plotListener?.onPlotFrame()
        // A learning run cut short by stop() starts over rather than mixing two sessions.
        noise.clear()
        running = true
        thread = Thread({ loop(record, coreError)}, "dsp").apply { start() }
    }

    private fun loop(record: AudioRecord, coreError: String?) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val hopsPerSecond = SAMPLE_RATE_HZ.toDouble() / config.hopSize.toDouble()
        val stabilizer = PitchStabilizer(hopsPerSecond)
        val detector = InTuneDetector(hopsPerSecond)
        var stabilizedTarget = targetMidi
        var noiseError: String? = null
        var hops = 0L
        var dropped = 0L
        record.startRecording()
        while (running) {
            // read() never moves position; it must stay 0 (the UniFFI converter ignores it)
            val read = record.read(pcm, hopBytes, AudioRecord.READ_BLOCKING)
            if (read < 0) {
                if (running) {
                    latest = Snapshot(null, null, hops, dropped, "microphone unavailable", noiseError)
                }
                break
            }
            if (read != hopBytes) continue
            hops++
            val t = tuner
            var runDone = false
            if (learnRequested) {
                if (noise.position() == 0) noiseError = null
                noise.put(pcm)
                pcm.rewind()
                if (!noise.hasRemaining()) {
                    noise.rewind()
                    noiseError = learnNoise(t)
                    noise.clear()
                    runDone = true
                }
            }
            val result = if (t == null) null else try {
                t.process(pcm)
            } catch (e: Exception) {
                dropped++
                null
            }
            // Cents are relative to the target, so a new target starts a new reading.
            val target = targetMidi
            if (target != stabilizedTarget) {
                stabilizer.reset()
                detector.reset()
                stabilizedTarget = target
            }
            val reading = stabilizer.update(result?.pitchHz ?: 0f, result?.cents ?: 0f)
            if (detector.update(reading)) tunedListener?.onTuned(target)
            latest = Snapshot(result, reading, hops, dropped, coreError, noiseError)
            if (t != null && result != null) publishPlot(result)
            if (runDone) learnRequested = false
        }
        record.stop()
        record.release()
    }

    /** Null on success, otherwise why learning failed. */
    private fun learnNoise(t: Tuner?): String? = if (t == null) {
        "core unavailable"
    } else try {
        t.learnNoise(noise)
        null
    } catch (e: Exception) {
        // The previous profile stays; the user can calibrate again.
        e.message ?: e.javaClass.simpleName
    }

    private fun publishPlot(result: TunerResult) {
        val now = System.nanoTime()
        if (now < nextPlotNs) return

        nextPlotNs = maxOf(nextPlotNs + PLOT_PERIOD_NS, now)
        grid.downsample(ByteBuffer.wrap(result.spectrum).order(ByteOrder.nativeOrder()).asFloatBuffer(),
            plot.back())
        plot.publish()
        plotListener?.onPlotFrame()
    }

    private fun ghostFor(t: Tuner): FloatArray? = try {
        FloatArray(SpectrumGrid.POINTS).also {
            grid.downsample(FloatBuffer.wrap(t.targetSpectrum().toFloatArray()), it)
        }
    } catch (e: Exception) {
        null
    }

    fun requestNoiseLearning() {
        learnRequested = true
    }

    private fun unprocessedSupported(): Boolean =
        audioManager?.getProperty(PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"

    fun setTarget(midi: Int) {
        if (midi !in 0..127 || midi == targetMidi) return
        if (runCatching { tuner?.setTarget(midi) }.isSuccess) {
            targetMidi = midi
            ghost = tuner?.let { ghostFor(it) }
            plotListener?.onPlotFrame()
        }
    }

    fun stop() {
        running = false
        thread?.join()
        thread = null
    }

    override fun close() {
        stop()
        tuner?.close()
        tuner = null
    }

    companion object {
        // Requested explicitly, so AudioRecord either runs at it or fails to initialise.
        const val SAMPLE_RATE_HZ = 48000
        // ~1 s of silence at 48 kHz with the default hop
        const val NOISE_HOPS = 47

        const val PLOT_PERIOD_NS = 1_000_000_000L / 30
    }
}