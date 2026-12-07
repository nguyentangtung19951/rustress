kotlin
package com.example.rustress

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class ProcessTextActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var currentRawText: String = ""
    private lateinit var resultTextView: TextView

    companion object {
        private val cache = ConcurrentHashMap<String, String>()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE)

        tts = TextToSpeech(this, this)

        val selectedText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: "Привет! Выделите любой русский текст, чтобы увидеть ударение."
        currentRawText = selectedText

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 36, 44, 32)
            setBackgroundColor(Color.WHITE)
        }

        val titleView = TextView(this).apply {
            text = "Trọng âm & Phát âm tiếng Nga"
            textSize = 14f
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, 20)
        }

        resultTextView = TextView(this).apply {
            text = "Đang tra trọng âm..."
            textSize = 23f
            setTextColor(Color.BLACK)
            setLineSpacing(14f, 1.15f)
            setTextIsSelectable(true)
        }

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                bottomMargin = 28
            }
            addView(resultTextView)
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val btnSlow = Button(this).apply {
            text = "Chậm"
            setOnClickListener { speakRussian(currentRawText, 0.65f) }
        }

        val btnNormal = Button(this).apply {
            text = "Đọc"
            setOnClickListener { speakRussian(currentRawText, 1.0f) }
        }

        val btnClose = Button(this).apply {
            text = "Đóng"
            setOnClickListener { finish() }
        }
        
        buttonRow.addView(btnNormal)
        buttonRow.addView(btnClose)

        rootLayout.addView(titleView)
        rootLayout.addView(scrollView)
        rootLayout.addView(buttonRow)

        setContentView(rootLayout)

        window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )

        processAllWords(selectedText)
    }

    private fun processAllWords(input: String) {
        thread {
            val regex = Regex("[А-Яа-яЁё]+")
            val matches = regex.findAll(input).toList()
            val sb = StringBuilder()
            var lastIndex = 0

            for (match in matches) {
                sb.append(input.substring(lastIndex, match.range.first))
                val originalWord = match.value
                val stressedWord = getStressedWord(originalWord)
                sb.append(stressedWord)
                lastIndex = match.range.last + 1
            }
            sb.append(input.substring(lastIndex))

            val finalOutput = sb.toString()
            runOnUiThread {
                resultTextView.text = highlightStressedVowels(finalOutput)
            }
        }
    }

    private fun getStressedWord(word: String): String {
        val lower = word.lowercase(Locale("ru", "RU"))
        if (lower.contains('ё')) return word
        val vowelsCount = lower.count { it in "аеиоуыэюя" }
        if (vowelsCount <= 1) return word

        cache[lower]?.let { cached ->
            return preserveCase(word, cached)
        }

        val fromWiktionary = queryWiktionary(lower)
        if (fromWiktionary != null) {
            cache[lower] = fromWiktionary
            return preserveCase(word, fromWiktionary)
        }

        return word
    }

    private fun queryWiktionary(wordLower: String): String? {
        return try {
            val uri = Uri.Builder()
                .scheme("https")
                .authority("ru.wiktionary.org")
                .appendPath("w")
                .appendPath("api.php")
                .appendQueryParameter("action", "query")
                .appendQueryParameter("prop", "revisions")
                .appendQueryParameter("rvprop", "content")
                .appendQueryParameter("redirects", "1")
                .appendQueryParameter("format", "json")
                .appendQueryParameter("titles", wordLower)
                .build()

            val conn = URL(uri.toString()).openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "RuStressAndroidApp/1.0")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000

            if (conn.responseCode == 200) {
                val jsonText = conn.inputStream.bufferedReader().readText()
                val pages = JSONObject(jsonText).getJSONObject("query").getJSONObject("pages")
                val firstKey = pages.keys().next()
                if (firstKey == "-1") return null

                val content = pages.getJSONObject(firstKey)
                    .getJSONArray("revisions")
                    .getJSONObject(0)
                    .getString("*")

                val stressedRegex = Regex("[а-яё\u0301]+")
                for (m in stressedRegex.findAll(content.lowercase(Locale("ru", "RU")))) {
                    val candidate = m.value
                    if (candidate.contains('\u0301') && candidate.replace("\u0301", "") == wordLower) {
                        return candidate
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun preserveCase(original: String, stressedLower: String): String {
        if (original.isEmpty()) return stressedLower
        if (original.all { it.isUpperCase() }) {
            return stressedLower.uppercase(Locale("ru", "RU"))
        }
        if (original[0].isUpperCase()) {
            return stressedLower.replaceFirstChar { it.uppercase(Locale("ru", "RU")) }
        }
        return stressedLower
    }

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
