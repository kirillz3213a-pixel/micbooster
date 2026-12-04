package com.micbooster

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val engine = MicEngine()

    private lateinit var gainLabel: TextView
    private lateinit var bassLabel: TextView
    private lateinit var status: TextView
    private lateinit var startBtn: Button
    private lateinit var listenBox: CheckBox
    private lateinit var recordBox: CheckBox
    private lateinit var limiterBox: CheckBox

    private var dp = 1f

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1A1D24"))
            cornerRadius = px(16).toFloat()
        }
        setPadding(px(16), px(16), px(16), px(16))
    }

    private fun label(text: String, size: Float = 15f, color: String = "#E8EAF0") = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.parseColor(color))
    }

    private fun gap(h: Int = 12) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, px(h))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dp = resources.displayMetrics.density

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(24), px(16), px(24))
            setBackgroundColor(Color.parseColor("#0F1115"))
        }

        content.addView(label("Mic Booster", 26f).apply { gravity = Gravity.START })
        content.addView(label("Усиление голоса с микрофона", 14f, "#8A90A0"))
        content.addView(gap(16))

        // --- Усиление ---
        val gainCard = card()
        gainLabel = label("")
        gainCard.addView(gainLabel)
        val gainBar = SeekBar(this).apply {
            max = Boost.GAIN_VALUES.size - 1
            progress = Boost.DEFAULT_GAIN_INDEX
        }
        gainCard.addView(gainBar)
        content.addView(gainCard)
        content.addView(gap())

        // --- Бас ---
        val bassCard = card()
        bassLabel = label("")
        bassCard.addView(bassLabel)
        val bassBar = SeekBar(this).apply {
            max = Boost.BASS_VALUES.size - 1
            progress = Boost.DEFAULT_BASS_INDEX
        }
        bassCard.addView(bassBar)
        content.addView(bassCard)
        content.addView(gap())

        // --- Режимы ---
        val optCard = card()
        limiterBox = CheckBox(this).apply {
            text = "Мягкий лимитер (не даёт хрипеть)"
            isChecked = true
            setTextColor(Color.parseColor("#E8EAF0"))
        }
        listenBox = CheckBox(this).apply {
            text = "Слушать в наушниках"
            isChecked = true
            setTextColor(Color.parseColor("#E8EAF0"))
        }
        recordBox = CheckBox(this).apply {
            text = "Писать в WAV-файл"
            isChecked = false
            setTextColor(Color.parseColor("#E8EAF0"))
        }
        optCard.addView(limiterBox)
        optCard.addView(listenBox)
        optCard.addView(recordBox)
        content.addView(optCard)
        content.addView(gap())

        // --- Кнопка и статус ---
        startBtn = Button(this).apply {
            textSize = 17f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#4F8CFF"))
                cornerRadius = px(14).toFloat()
            }
            setOnClickListener { onStartStop() }
        }
        content.addView(startBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, px(56)
        ))
        content.addView(gap())

        status = label("Готов", 14f, "#8A90A0")
        content.addView(status)

        content.addView(gap(20))
        content.addView(label(
            "⚠ Включай «Слушать» только в наушниках — иначе будет свист (обратная связь). " +
                "На x20 и выше звук очень громкий: береги слух.",
            13f, "#E5484D"
        ))

        // --- Слушатели ---
        setSeek(gainBar) { i ->
            engine.boost.gain = Boost.GAIN_VALUES[i]
            gainLabel.text = "Усиление: x${Boost.GAIN_VALUES[i].toInt()}"
        }
        setSeek(bassBar) { i ->
            engine.boost.bass = Boost.BASS_VALUES[i]
            bassLabel.text = "Бас: ${Boost.BASS_VALUES[i]}"
        }
        limiterBox.setOnCheckedChangeListener { _, on -> engine.boost.limiter = on }

        // Стартовые значения
        engine.boost.gain = Boost.GAIN_VALUES[Boost.DEFAULT_GAIN_INDEX]
        engine.boost.bass = Boost.BASS_VALUES[Boost.DEFAULT_BASS_INDEX]
        gainLabel.text = "Усиление: x${Boost.GAIN_VALUES[Boost.DEFAULT_GAIN_INDEX].toInt()}"
        bassLabel.text = "Бас: ${Boost.BASS_VALUES[Boost.DEFAULT_BASS_INDEX]}"

        engine.onStatus = { msg -> runOnUiThread { status.text = msg; updateButton() } }

        setContentView(ScrollView(this).apply { addView(content) })
        updateButton()
    }

    private fun setSeek(bar: SeekBar, onValue: (Int) -> Unit) {
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                onValue(progress)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun onStartStop() {
        if (engine.isRunning) {
            engine.stop()
            updateButton()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        startEngine()
    }

    private fun startEngine() {
        val listen = listenBox.isChecked
        val record = recordBox.isChecked
        if (!listen && !record) {
            status.text = "Выбери: слушать в наушниках и/или писать в файл"
            return
        }
        val file = if (record) {
            val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: filesDir
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            File(dir, "boost_$stamp.wav")
        } else null

        engine.start(listen, file)
        updateButton()
    }

    private fun updateButton() {
        startBtn.text = if (engine.isRunning) "■ Стоп" else "▶ Старт"
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startEngine()
            } else {
                status.text = "Нужно разрешение на микрофон"
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Фоновая запись не нужна и на новых Android всё равно запрещена
        if (engine.isRunning) engine.stop()
        updateButton()
    }

    override fun onDestroy() {
        if (engine.isRunning) engine.stop()
        super.onDestroy()
    }

    companion object {
        private const val REQ_MIC = 1
    }
}
