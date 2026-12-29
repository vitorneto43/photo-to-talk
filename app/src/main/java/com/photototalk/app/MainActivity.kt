package com.photototalk.app

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var preview: PreviewView
    private lateinit var photo: ImageView
    private lateinit var textView: TextView
    private lateinit var status: TextView
    private lateinit var scriptSpinner: Spinner
    private lateinit var languageSpinner: Spinner
    private lateinit var appLanguageSpinner: Spinner
    private lateinit var db: HistoryDb
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var capture: ImageCapture? = null
    private var readingChunks = listOf<String>()
    private var index = 0
    private var paused = false
    private var stopped = true
    private var generation = 0
    private var working = false
    private var currentPhoto = ""
    private val scripts = arrayOf("Latin", "Chinese", "Japanese", "Korean", "Devanagari")
    private val languages = arrayOf("", "English", "Português", "Español", "Français", "Deutsch", "Italiano", "中文", "日本語", "한국어", "हिन्दी")
    private val languageTags = arrayOf("", "en-US", "pt-BR", "es-ES", "fr-FR", "de-DE", "it-IT", "zh-CN", "ja-JP", "ko-KR", "hi-IN")

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else setStatus(getString(R.string.camera_denied))
    }
    private val importPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val file = newPhotoFile()
            try {
                contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
                    ?: throw IllegalStateException("Unable to open image")
                recognize(file)
            } catch (e: Exception) { file.delete(); setStatus(getString(R.string.import_failed)) }
        }
    }
    private val voiceInput = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val phrase = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (phrase != null) handleVoice(phrase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        preview = findViewById(R.id.previewView)
        photo = findViewById(R.id.photoPreview)
        textView = findViewById(R.id.recognizedText)
        status = findViewById(R.id.statusText)
        scriptSpinner = findViewById(R.id.scriptSpinner)
        languageSpinner = findViewById(R.id.languageSpinner)
        scriptSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, scripts.map { scriptLabel(it) })
        languageSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf(getString(R.string.voice_same_as_app)) + languages.drop(1))
        setUpAppLanguage()
        db = HistoryDb(this)
        tts = TextToSpeech(this, this)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                val token = utteranceId?.substringBefore('_')?.toIntOrNull() ?: return
                runOnUiThread {
                    if (token == generation && !paused && !stopped) { index++; speakChunk() }
                }
            }
            override fun onError(utteranceId: String?) { runOnUiThread { setStatus(getString(R.string.speech_error)) } }
        })
        findViewById<Button>(R.id.captureButton).setOnClickListener { takePhoto() }
        findViewById<Button>(R.id.importButton).setOnClickListener { importPhoto.launch("image/*") }
        findViewById<Button>(R.id.playButton).setOnClickListener { if (paused) { paused = false; stopped = false; speakChunk() } else startReading() }
        findViewById<Button>(R.id.pauseButton).setOnClickListener { if (!stopped) { paused = true; generation++; tts.stop(); setStatus(getString(R.string.paused)) } }
        findViewById<Button>(R.id.stopButton).setOnClickListener { stopReading(); setStatus(getString(R.string.stopped)) }
        findViewById<Button>(R.id.repeatButton).setOnClickListener { startReading() }
        findViewById<Button>(R.id.previousButton).setOnClickListener { moveChunk(-1) }
        findViewById<Button>(R.id.nextButton).setOnClickListener { moveChunk(1) }
        findViewById<Button>(R.id.historyButton).setOnClickListener { showHistory() }
        findViewById<Button>(R.id.voiceButton).setOnClickListener { listenForCommand() }
        savedInstanceState?.let { restoreScan(it) }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    /** Idioma em que o app está agora. Quando a pessoa escolheu um na lista, usa o código com país, que as vozes esperam. */
    private fun appLocale(): Locale {
        val chosen = languageTags[appLanguagePosition()]
        return if (chosen.isNotEmpty()) Locale.forLanguageTag(chosen)
        else ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
    }
    private fun appLanguagePosition(): Int {
        val current = AppCompatDelegate.getApplicationLocales()[0] ?: return 0
        return languageTags.indexOfFirst { it.isNotEmpty() && Locale.forLanguageTag(it).language == current.language }.coerceAtLeast(0)
    }
    private fun setUpAppLanguage() {
        appLanguageSpinner = findViewById(R.id.appLanguageSpinner)
        // O próprio app guarda o idioma: a lista não pode voltar sozinha para a posição antiga
        appLanguageSpinner.isSaveEnabled = false
        appLanguageSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf(getString(R.string.language_device)) + languages.drop(1))
        appLanguageSpinner.setSelection(appLanguagePosition(), false)
        appLanguageSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position == appLanguagePosition()) return
                if (working) { appLanguageSpinner.setSelection(appLanguagePosition()); setStatus(getString(R.string.wait_photo)); return }
                stopReading()
                // Recria a tela já no idioma novo
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags[position]))
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("text", textView.text.toString().take(100_000))
        outState.putString("photo", currentPhoto)
    }
    private fun restoreScan(state: Bundle) {
        textView.text = state.getString("text").orEmpty()
        currentPhoto = state.getString("photo").orEmpty()
        val file = File(currentPhoto)
        if (currentPhoto.isNotEmpty() && file.exists()) { photo.setImageURI(Uri.fromFile(file)); photo.visibility = View.VISIBLE }
    }
    private fun scriptLabel(script: String): String = getString(when (script) {
        "Chinese" -> R.string.script_chinese
        "Japanese" -> R.string.script_japanese
        "Korean" -> R.string.script_korean
        "Devanagari" -> R.string.script_devanagari
        else -> R.string.script_latin
    })

    private fun setStatus(message: String) { status.text = message }
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val cameraPreview = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, capture)
                setStatus(getString(R.string.camera_ready))
            } catch (e: Exception) { setStatus(getString(R.string.camera_unavailable)) }
        }, ContextCompat.getMainExecutor(this))
    }
    private fun newPhotoFile(): File {
        val dir = File(filesDir, "photos").apply { mkdirs() }
        return File.createTempFile("scan_", ".jpg", dir)
    }
    private fun takePhoto() {
        if (working) return
        val camera = capture ?: run { setStatus(getString(R.string.camera_not_ready)); return }
        val file = newPhotoFile()
        working = true
        setStatus(getString(R.string.taking_photo))
        camera.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) { working = false; recognize(file) }
            override fun onError(exception: ImageCaptureException) { working = false; file.delete(); setStatus(getString(R.string.photo_failed)) }
        })
    }
    private fun createRecognizer(script: String): TextRecognizer = when (script) {
        "Chinese" -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        "Japanese" -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
        "Korean" -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        "Devanagari" -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        else -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private fun recognize(file: File) {
        if (working) return
        working = true
        stopReading()
        val script = scripts[scriptSpinner.selectedItemPosition]
        val recognizer = createRecognizer(script)
        setStatus(getString(R.string.recognizing, scriptLabel(script)))
        try {
            val input = InputImage.fromFilePath(this, Uri.fromFile(file))
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    val found = result.text.trim()
                    if (found.isBlank()) {
                        file.delete()
                        setStatus(getString(R.string.no_text))
                    } else {
                        try {
                            db.add(found, file.absolutePath, script)
                            currentPhoto = file.absolutePath
                            textView.text = found
                            photo.setImageURI(null)
                            photo.setImageURI(Uri.fromFile(file))
                            photo.visibility = View.VISIBLE
                            setStatus(getString(R.string.saved_to_history, scriptLabel(script)))
                            startReading()
                        } catch (e: Exception) { file.delete(); setStatus(getString(R.string.save_failed)) }
                    }
                }
                .addOnFailureListener { file.delete(); setStatus(getString(R.string.recognition_failed)) }
                .addOnCompleteListener { recognizer.close(); working = false }
        } catch (e: Exception) { recognizer.close(); file.delete(); working = false; setStatus(getString(R.string.invalid_image)) }
    }
    private fun stopReading() { generation++; tts.stop(); stopped = true; paused = false; index = 0 }
    private fun startReading() {
        val content = textView.text.toString().trim()
        if (content.isBlank()) { setStatus(getString(R.string.no_photo_yet)); return }
        if (!ttsReady) { setStatus(getString(R.string.speech_not_ready)); return }
        stopReading()
        val tag = languageTags[languageSpinner.selectedItemPosition]
        val locale = if (tag.isEmpty()) appLocale() else Locale.forLanguageTag(tag)
        val languageResult = tts.setLanguage(locale)
        if (languageResult == TextToSpeech.LANG_NOT_SUPPORTED || languageResult == TextToSpeech.LANG_MISSING_DATA) {
            setStatus(getString(R.string.voice_unavailable, locale.getDisplayLanguage(appLocale())))
            return
        }
        readingChunks = content.split(Regex("(?<=[.!?。！？])\\s+|\\n+"))
            .flatMap { it.chunked(220) }.filter { it.isNotBlank() }
        index = 0; stopped = false; paused = false; speakChunk()
    }
    private fun speakChunk() {
        if (stopped || paused || !ttsReady) return
        if (index >= readingChunks.size) { stopped = true; setStatus(getString(R.string.reading_complete)); return }
        setStatus(getString(R.string.reading_progress, index + 1, readingChunks.size))
        val result = tts.speak(readingChunks[index], TextToSpeech.QUEUE_FLUSH, null, "${generation}_$index")
        if (result == TextToSpeech.ERROR) { stopped = true; setStatus(getString(R.string.speech_failed)) }
    }
    private fun moveChunk(offset: Int) {
        if (readingChunks.isEmpty()) { startReading(); return }
        generation++; tts.stop()
        index = (index + offset).coerceIn(0, readingChunks.lastIndex)
        paused = false; stopped = false; speakChunk()
    }
    private fun showHistory() {
        val items = db.all()
        if (items.isEmpty()) { setStatus(getString(R.string.history_empty)); return }
        val labels = items.map {
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, appLocale()).format(Date(it.createdAt))
            "$date • ${scriptLabel(it.script)}\n${it.text.replace('\n', ' ').take(75)}"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle(R.string.saved_scans).setItems(labels) { _, which ->
            val item = items[which]
            stopReading()
            textView.text = item.text
            currentPhoto = item.photoPath
            scriptSpinner.setSelection(scripts.indexOf(item.script).coerceAtLeast(0))
            val file = File(item.photoPath)
            photo.visibility = if (file.exists()) View.VISIBLE else View.GONE
            if (file.exists()) { photo.setImageURI(null); photo.setImageURI(Uri.fromFile(file)) }
            setStatus(getString(R.string.loaded_from_history))
            AlertDialog.Builder(this).setMessage(R.string.open_or_delete)
                .setPositiveButton(R.string.read) { _, _ -> startReading() }
                .setNegativeButton(R.string.keep) { _, _ -> }
                .setNeutralButton(R.string.delete) { _, _ -> confirmDelete(item) }.show()
        }.setNegativeButton(R.string.close, null).show()
    }
    private fun confirmDelete(item: SavedScan) {
        AlertDialog.Builder(this).setTitle(R.string.delete_title).setMessage(R.string.delete_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                db.delete(item.id)
                File(item.photoPath).delete()
                if (currentPhoto == item.photoPath) { stopReading(); textView.text = ""; photo.visibility = View.GONE; currentPhoto = "" }
                setStatus(getString(R.string.scan_deleted))
            }.setNegativeButton(R.string.cancel, null).show()
    }
    private fun listenForCommand() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, appLocale().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt))
        }
        try { voiceInput.launch(intent) }
        catch (e: ActivityNotFoundException) { setStatus(getString(R.string.no_speech_service)) }
    }
    private fun handleVoice(raw: String) {
        when (commandFor(raw)) {
            VoiceCommand.CAPTURE -> takePhoto()
            VoiceCommand.PAUSE -> { if (!stopped) { paused = true; generation++; tts.stop(); setStatus(getString(R.string.paused)) } }
            VoiceCommand.STOP -> { stopReading(); setStatus(getString(R.string.stopped)) }
            VoiceCommand.REPEAT -> startReading()
            VoiceCommand.NEXT -> moveChunk(1)
            VoiceCommand.PREVIOUS -> moveChunk(-1)
            VoiceCommand.HISTORY -> showHistory()
            VoiceCommand.PLAY -> { if (paused) { paused = false; stopped = false; speakChunk() } else startReading() }
            null -> setStatus(getString(R.string.command_unknown, raw))
        }
    }
    override fun onInit(code: Int) {
        ttsReady = code == TextToSpeech.SUCCESS
        if (!ttsReady) setStatus(getString(R.string.tts_unavailable))
    }
    override fun onStop() { stopReading(); super.onStop() }
    override fun onDestroy() { stopReading(); tts.shutdown(); db.close(); super.onDestroy() }
}
