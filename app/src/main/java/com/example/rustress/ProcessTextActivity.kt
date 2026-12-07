package com.example.rustress

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread

class ProcessTextActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var currentRawText: String = ""
    private lateinit var resultTextView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE)

        tts = TextToSpeech(this, this)

        val selectedText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: "Привет! Выделите любой русский текст, чтобы увидеть ударение."
        currentRawText = selectedText

        // Tạo giao diện cửa sổ nổi bằng code
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 40, 48, 40)
            setBackgroundColor(Color.WHITE)
        }

        val titleView = TextView(this).apply {
            text = "Trọng âm & Phát âm tiếng Nga"
            textSize = 15f
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, 20)
        }

        resultTextView = TextView(this).apply {
            text = "Đang phân tích trọng âm..."
            textSize = 22f
            setTextColor(Color.BLACK)
            setLineSpacing(12f, 1.1f)
            setTextIsSelectable(true)
        }

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                bottomMargin = 32
            }
            addView(resultTextView)
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val btnSlow = Button(this).apply {
            text = "Đọc chậm"
            setOnClickListener { speakRussian(currentRawText, 0.65f) }
        }

        val btnNormal = Button(this).apply {
            text = "Nghe chuẩn"
            setOnClickListener { speakRussian(currentRawText, 1.0f) }
        }

        val btnClose = Button(this).apply {
            text = "Đóng"
            setOnClickListener { finish() }
        }

        buttonRow.addView(btnSlow)
        buttonRow.addView(btnNormal)
        buttonRow.addView(btnClose)

        rootLayout.addView(titleView)
        rootLayout.addView(scrollView)
        rootLayout.addView(buttonRow)

        setContentView(rootLayout)

        fetchStressedText(selectedText)
    }

    private fun fetchStressedText(text: String) {
        thread {
            val stressed = try {
                val encoded = URLEncoder.encode(text, "UTF-8")
                val url = URL("https://russiangram.com")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().readText()
                    response.trim('"').replace("\\u0301", "\u0301").replace("\\n", "\n")
                } else {
                    addBasicStressFallback(text)
                }
            } catch (e: Exception) {
                addBasicStressFallback(text)
            }

            runOnUiThread {
                resultTextView.text = highlightStressedVowels(stressed)
            }
        }
    }

    // Xử lý dự phòng nếu mất mạng (tự động nhấn vào chữ ё và các từ phổ biến)
    private fun addBasicStressFallback(input: String): String {
        val dict = mapOf(
            "привет" to "приве́т",
            "спасибо" to "спаси́бо",
            "хорошо" to "хорошо́",
            "пожалуйста" to "пожа́луйста",
            "здравствуйте" to "здра́вствуйте",
            "молоко" to "молоко́",
            "сегодня" to "сего́дня",
            "сейчас" to "сейча́с",
            "потому" to "потому́",
            "чтобы" to "что́бы"
        )
        var out = input
        for ((k, v) in dict) {
            out = out.replace(Regex("(?i)\\b$k\\b")) { match ->
                if (match.value[0].isUpperCase()) v.replaceFirstChar { it.uppercase() } else v
            }
        }
        return out
    }

    // Tô màu đỏ cho nguyên âm có dấu trọng âm (\u0301) hoặc chữ ё
    private fun highlightStressedVowels(text: String): SpannableStringBuilder {
        val ssb = SpannableStringBuilder(text)
        for (i in text.indices) {
            if (text[i] == '\u0301' && i > 0) {
                ssb.setSpan(ForegroundColorSpan(Color.RED), i - 1, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ssb.setSpan(StyleSpan(Typeface.BOLD), i - 1, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else if (text[i] == 'ё' || text[i] == 'Ё') {
                ssb.setSpan(ForegroundColorSpan(Color.RED), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ssb.setSpan(StyleSpan(Typeface.BOLD), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return ssb
    }

    private fun speakRussian(text: String, rate: Float) {
        tts?.setSpeechRate(rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "RU_TTS")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
