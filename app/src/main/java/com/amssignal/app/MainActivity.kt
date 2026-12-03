package com.amssignal.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.database.Cursor
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import android.os.Handler
import android.os.Looper

class MainActivity : Activity() {
    private val durations = listOf("۱۵ ثانیه", "۲۰ ثانیه", "۳۰ ثانیه", "۴۵ ثانیه", "۱ دقیقه", "۲ دقیقه", "بدون محدودیت")
    private val seconds = listOf(15, 20, 30, 45, 60, 120, 0)
    private lateinit var keyword: EditText
    private lateinit var duration: Spinner
    private lateinit var songName: TextView
    private lateinit var startLabel: TextView
    private lateinit var endLabel: TextView
    private lateinit var startSeek: SeekBar
    private lateinit var endSeek: SeekBar
    private var selectedUri: Uri? = null
    private var songDurationMs: Long = 0L
    private var previewPlayer: MediaPlayer? = null
    private val previewHandler = Handler(Looper.getMainLooper())
    private val previewLoop = object : Runnable {
        override fun run() {
            val p = previewPlayer ?: return
            val endMs = endSeek.progress * 1000L
            val startMs = startSeek.progress * 1000L
            if (p.isPlaying && p.currentPosition >= endMs) {
                p.seekTo(startMs.toInt())
            }
            previewHandler.postDelayed(this, 80)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("ams_settings", MODE_PRIVATE)
        selectedUri = prefs.getString("custom_sound_uri", null)?.let { Uri.parse(it) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 24)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(TextView(this).apply { text = "AMS Signal"; textSize = 28f; gravity = Gravity.CENTER })
        root.addView(TextView(this).apply {
            text = "هشدار اعلان‌های کانال تلگرام"; textSize = 16f; setPadding(0, 12, 0, 22)
        })
        root.addView(TextView(this).apply { text = "شناسه یا عبارت کانال"; textSize = 16f })
        keyword = EditText(this).apply {
            setSingleLine(true); hint = "مثلاً ZahidPros123"
            setText(prefs.getString("channel_keyword", "ZahidPros123"))
        }
        root.addView(keyword, LinearLayout.LayoutParams(-1, -2))
        root.addView(TextView(this).apply { text = "مدت زنگ"; textSize = 16f; setPadding(0, 18, 0, 4) })
        duration = Spinner(this)
        duration.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, durations)
        val current = prefs.getInt("duration_seconds", 30)
        duration.setSelection(seconds.indexOf(current).takeIf { it >= 0 } ?: 2)
        root.addView(duration, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply { text = "صدای زنگ"; textSize = 18f; setPadding(0, 22, 0, 4) })
        songName = TextView(this).apply { textSize = 14f; setPadding(0, 4, 0, 8) }
        root.addView(songName)
        root.addView(Button(this).apply {
            text = "انتخاب آهنگ از گوشی"
            setOnClickListener {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(pick, 21)
            }
        }, LinearLayout.LayoutParams(-1, -2))

        startLabel = TextView(this).apply { textSize = 14f; setPadding(0, 12, 0, 0) }
        root.addView(startLabel)
        startSeek = SeekBar(this).apply { max = 1; progress = 0; isEnabled = false }
        root.addView(startSeek, LinearLayout.LayoutParams(-1, -2))
        endLabel = TextView(this).apply { textSize = 14f; setPadding(0, 8, 0, 0) }
        root.addView(endLabel)
        endSeek = SeekBar(this).apply { max = 1; progress = 1; isEnabled = false }
        root.addView(endSeek, LinearLayout.LayoutParams(-1, -2))
        val previewRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        previewRow.addView(Button(this).apply { text = "پیش‌نمایش قسمت انتخابی"; setOnClickListener { previewSelection() } }, LinearLayout.LayoutParams(0, -2, 1f))
        previewRow.addView(Button(this).apply { text = "توقف"; setOnClickListener { stopPreview() } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(previewRow)

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { updateRangeLabels() }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (startSeek.progress >= endSeek.progress) {
                    if (seekBar === startSeek) startSeek.progress = (endSeek.progress - 1).coerceAtLeast(0)
                    else endSeek.progress = (startSeek.progress + 1).coerceAtMost(endSeek.max)
                }
                updateRangeLabels()
            }
        }
        startSeek.setOnSeekBarChangeListener(listener)
        endSeek.setOnSeekBarChangeListener(listener)
        restoreSelectedSong()

        root.addView(Button(this).apply {
            text = "ذخیره تنظیمات"
            setOnClickListener {
                prefs.edit()
                    .putString("channel_keyword", keyword.text.toString().trim().ifBlank { "ZahidPros123" })
                    .putInt("duration_seconds", seconds[duration.selectedItemPosition])
                    .putString("custom_sound_uri", selectedUri?.toString())
                    .putLong("sound_start_ms", startSeek.progress * 1000L)
                    .putLong("sound_end_ms", endSeek.progress * 1000L)
                    .apply()
                Toast.makeText(this@MainActivity, "تنظیمات ذخیره شد", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 18 })

        root.addView(Button(this).apply {
            text = "فعال‌کردن دسترسی اعلان‌ها"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        if (Build.VERSION.SDK_INT >= 33) {
            root.addView(Button(this).apply {
                text = "اجازه اعلان‌های AMS Signal"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10) }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        }
        root.addView(TextView(this).apply {
            text = "توجه: زنگ فقط وقتی فعال می‌شود که تلگرام برای پیام کانال اعلان بفرستد و عبارت کانال در متن اعلان دیده شود."
            textSize = 13f; setPadding(0, 22, 0, 0)
        })
        setContentView(root)
    }

    @Deprecated("Deprecated in Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 21 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                selectedUri = uri
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(this, uri)
                songDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                retriever.release()
                if (songDurationMs < 2000L) throw IllegalArgumentException("مدت آهنگ قابل تشخیص نیست")
                val totalSeconds = (songDurationMs / 1000L).toInt().coerceAtLeast(2)
                startSeek.max = totalSeconds
                endSeek.max = totalSeconds
                startSeek.progress = 0
                endSeek.progress = totalSeconds
                startSeek.isEnabled = true
                endSeek.isEnabled = true
                songName.text = "آهنگ انتخاب‌شده: ${queryDisplayName(uri)}"
                updateRangeLabels()
                Toast.makeText(this, "آهنگ انتخاب شد؛ قسمت دلخواه را با دو نوار مشخص کن", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                selectedUri = null
                Toast.makeText(this, "خواندن این فایل ممکن نشد. یک فایل صوتی معمولی انتخاب کن.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreSelectedSong() {
        val uri = selectedUri ?: run { songName.text = "صدای پیش‌فرض هشدار گوشی"; updateRangeLabels(); return }
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            songDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            retriever.release()
            if (songDurationMs <= 0L) throw IllegalStateException()
            val total = (songDurationMs / 1000L).toInt().coerceAtLeast(2)
            startSeek.max = total; endSeek.max = total
            val prefs = getSharedPreferences("ams_settings", MODE_PRIVATE)
            startSeek.progress = (prefs.getLong("sound_start_ms", 0L) / 1000L).toInt().coerceIn(0, total - 1)
            endSeek.progress = (prefs.getLong("sound_end_ms", songDurationMs) / 1000L).toInt().coerceIn(startSeek.progress + 1, total)
            startSeek.isEnabled = true; endSeek.isEnabled = true
            songName.text = "آهنگ انتخاب‌شده: ${queryDisplayName(uri)}"
        } catch (_: Exception) {
            selectedUri = null
            songName.text = "فایل قبلی در دسترس نیست؛ آهنگ را دوباره انتخاب کن"
        }
        updateRangeLabels()
    }

    private fun queryDisplayName(uri: Uri): String {
        var name = "فایل صوتی"
        val cursor: Cursor? = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
        return name
    }

    private fun updateRangeLabels() {
        startLabel.text = "شروع قسمت: ${formatTime(startSeek.progress * 1000L)}"
        endLabel.text = "پایان قسمت: ${formatTime(endSeek.progress * 1000L)}"
    }

    private fun formatTime(ms: Long): String = String.format("%d:%02d", ms / 60000L, (ms / 1000L) % 60L)

    private fun previewSelection() {
        val uri = selectedUri ?: run { Toast.makeText(this, "اول یک آهنگ انتخاب کن", Toast.LENGTH_SHORT).show(); return }
        stopPreview()
        try {
            val startMs = startSeek.progress * 1000
            val endMs = endSeek.progress * 1000
            previewPlayer = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                setOnPreparedListener { mp -> mp.seekTo(startMs); mp.start(); previewHandler.post(previewLoop) }
                setOnErrorListener { _, _, _ -> stopPreview(); true }
                prepareAsync()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "پخش پیش‌نمایش ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopPreview() {
        previewHandler.removeCallbacks(previewLoop)
        try { previewPlayer?.stop() } catch (_: Exception) {}
        try { previewPlayer?.release() } catch (_: Exception) {}
        previewPlayer = null
    }

    override fun onDestroy() { stopPreview(); super.onDestroy() }
}
