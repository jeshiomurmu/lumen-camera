package app.lumen.camera.util

import android.content.ContentValues
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Records gyroscope + accelerometer while a video is being recorded and writes a Gyroflow
 * `.gcsv` sidecar (https://docs.gyroflow.xyz/app/technical-details/gcsv-format) so the clip
 * can be stabilised afterwards in Gyroflow with the real camera motion.
 *
 * - Samples come from the calibrated gyroscope (rad/s) and the accelerometer (converted to g),
 *   at the fastest rate the phone allows (HIGH_SAMPLING_RATE_SENSORS; usually 200-500 Hz).
 * - Times are on the same clock as the video frames, relative to the first frame (µs).
 * - Axes stay in the phone's sensor frame; the `orientation` header maps them onto the
 *   recorded image the same way Gyroflow's parser does for Android camera apps.
 */
class GyroLogger(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val gyro: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accel: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var thread: HandlerThread? = null

    // growing sample buffers (time in ns on the sensor clock)
    private val lock = Any()
    private var t = LongArray(4096)
    private var g = FloatArray(4096 * 3)
    private var a = FloatArray(4096 * 3)
    private var n = 0
    private val lastAccel = floatArrayOf(0f, 0f, 1f)

    val available: Boolean get() = gyro != null
    val sampleCount: Int get() = synchronized(lock) { n }

    fun start() {
        val gs = gyro ?: return
        synchronized(lock) { n = 0 }
        val th = HandlerThread("LumenGyro").also { it.start() }
        thread = th
        val h = Handler(th.looper)
        accel?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST, h) }
        sm?.registerListener(this, gs, SensorManager.SENSOR_DELAY_FASTEST, h)
    }

    fun stop() {
        sm?.unregisterListener(this)
        thread?.quitSafely()
        thread = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAccel[0] = e.values[0] / SensorManager.GRAVITY_EARTH
                lastAccel[1] = e.values[1] / SensorManager.GRAVITY_EARTH
                lastAccel[2] = e.values[2] / SensorManager.GRAVITY_EARTH
            }
            Sensor.TYPE_GYROSCOPE -> synchronized(lock) {
                if (n == t.size) {
                    t = t.copyOf(n * 2); g = g.copyOf(n * 6); a = a.copyOf(n * 6)
                }
                t[n] = e.timestamp
                g[3 * n] = e.values[0]; g[3 * n + 1] = e.values[1]; g[3 * n + 2] = e.values[2]
                a[3 * n] = lastAccel[0]; a[3 * n + 1] = lastAccel[1]; a[3 * n + 2] = lastAccel[2]
                n++
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** What the header says about the clip. */
    data class Clip(
        val videoFileName: String,
        /** Time of the first video frame on System.nanoTime's clock (monotonic). */
        val firstFrameMonoNs: Long,
        val sensorOrientation: Int,
        val frontFacing: Boolean,
        /** Rolling-shutter readout of one frame, ns (0 = unknown). */
        val readoutNs: Long,
        val focalLengthMm: Float,
        val sensorWidthMm: Float,
        val sensorHeightMm: Float,
        val width: Int,
        val height: Int,
        val fps: Int,
    )

    /** Builds the .gcsv text. Sensor event times are on the elapsedRealtime clock. */
    fun gcsv(clip: Clip, realtimeMinusMonoNs: Long = SystemClock.elapsedRealtimeNanos() - System.nanoTime()): String {
        val sb = StringBuilder(64 * (sampleCount + 20))
        sb.append("GYROFLOW IMU LOG\n")
        sb.append("version,1.3\n")
        sb.append("id,").append(clean(Build.MODEL)).append('\n')
        sb.append("orientation,").append(imuOrientation(clip.sensorOrientation, clip.frontFacing)).append('\n')
        if (clip.readoutNs > 0) {
            sb.append("frame_readout_time,").append(String.format(Locale.US, "%.3f", clip.readoutNs / 1e6)).append('\n')
            sb.append("frame_readout_direction,0\n")
        }
        sb.append("tscale,0.000001\n")
        sb.append("gscale,1\n")
        sb.append("ascale,1\n")
        sb.append("vendor,").append(clean(Build.MANUFACTURER)).append('\n')
        sb.append("videofilename,").append(clean(clip.videoFileName)).append('\n')
        sb.append("timestamp,").append(System.currentTimeMillis() / 1000).append('\n')
        sb.append("note,Lumen Camera ").append(clip.width).append('x').append(clip.height).append(' ').append(clip.fps).append("fps")
            .append(String.format(Locale.US, " focal %.2fmm sensor %.2fx%.2fmm", clip.focalLengthMm, clip.sensorWidthMm, clip.sensorHeightMm))
            .append('\n')
        sb.append("t,gx,gy,gz,ax,ay,az\n")
        synchronized(lock) {
            for (i in 0 until n) {
                val mono = t[i] - realtimeMinusMonoNs
                val us = (mono - clip.firstFrameMonoNs) / 1000
                if (us < -500_000) continue   // more than half a second before the first frame
                sb.append(us).append(',')
                f(sb, g[3 * i]); sb.append(','); f(sb, g[3 * i + 1]); sb.append(','); f(sb, g[3 * i + 2]); sb.append(',')
                f(sb, a[3 * i]); sb.append(','); f(sb, a[3 * i + 1]); sb.append(','); f(sb, a[3 * i + 2]); sb.append('\n')
            }
        }
        return sb.toString()
    }

    /** Average sample rate over the recording, Hz. */
    fun rateHz(): Float = synchronized(lock) {
        if (n < 2) 0f else (n - 1) / ((t[n - 1] - t[0]) / 1e9f)
    }

    /**
     * Saves the log to Download/Lumen (Android keeps non-media files out of DCIM). Same base
     * name as the video, so copying both into one folder lets Gyroflow pick it up by itself.
     */
    fun save(context: Context, clip: Clip): Uri? {
        val name = clip.videoFileName.substringBeforeLast('.') + ".gcsv"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Lumen")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(gcsv(clip).toByteArray()) }
        return uri
    }

    companion object {
        private fun clean(s: String) = s.replace(',', ' ').replace('\n', ' ').trim()

        private fun f(sb: StringBuilder, v: Float) {
            // 6 decimals is far below sensor noise; avoids locale commas
            sb.append(String.format(Locale.US, "%.6f", v))
        }

        /**
         * Gyroflow IMU orientation for an Android camera from its sensor orientation, as
         * telemetry-parser derives it for Android camera apps (MotionCam): the IMU frame is
         * x up, y left, z towards the viewer in the recorded (sensor-oriented) image, and the
         * camera's axes follow from the clockwise rotation that makes the raw image upright on
         * a portrait phone. A back camera at 90° gives "XYZ".
         */
        fun imuOrientation(sensorOrientation: Int, front: Boolean): String {
            fun back(angle: Double): Array<DoubleArray> {
                val s = sin(Math.toRadians(angle)).roundToInt().toDouble()
                val c = cos(Math.toRadians(angle)).roundToInt().toDouble()
                return arrayOf(doubleArrayOf(c, -s, 0.0), doubleArrayOf(-s, -c, 0.0), doubleArrayOf(0.0, 0.0, -1.0))
            }
            val m = if (front) {
                val b = back(360.0 - sensorOrientation)
                arrayOf(b[0].map { -it }.toDoubleArray(), b[1], b[2].map { -it }.toDoubleArray())
            } else back(sensorOrientation.toDouble())
            val rows = arrayOf(m[1].map { -it }, m[0].map { -it }, m[2].map { -it })
            val used = BooleanArray(3)
            val out = StringBuilder()
            for (row in rows) {
                var axis = 0
                for (k in 1..2) if (abs(row[k]) > abs(row[axis])) axis = k
                if (used[axis] || abs(row[axis]) < 0.5) return "XYZ"
                used[axis] = true
                val ch = "XYZ"[axis]
                out.append(if (row[axis] < 0) ch.lowercaseChar() else ch)
            }
            return out.toString()
        }
    }
}
