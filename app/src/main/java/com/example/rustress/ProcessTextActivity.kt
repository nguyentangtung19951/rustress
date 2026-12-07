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
