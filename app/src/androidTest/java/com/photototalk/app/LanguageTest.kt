package com.photototalk.app

import android.Manifest
import android.graphics.Bitmap
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Troca o idioma pela lista do app e confere se os botões mudaram e se o texto da foto continuou na tela. */
@RunWith(AndroidJUnit4::class)
class LanguageTest {
    private val expected = listOf(1 to "Capture", 2 to "Fotografar", 3 to "Capturar", 4 to "Capturer", 5 to "Aufnehmen", 6 to "Scatta", 7 to "拍照", 8 to "撮影", 9 to "촬영", 10 to "फोटो लें")

    @Test fun switchesEveryLanguage() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.uiAutomation.grantRuntimePermission("com.photototalk.app", Manifest.permission.CAMERA)
        val dir = File(inst.targetContext.getExternalFilesDir(null), "telas").apply { mkdirs() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<TextView>(R.id.recognizedText).text = "Texto de teste" }
            for ((position, label) in expected) {
                scenario.onActivity { it.findViewById<Spinner>(R.id.appLanguageSpinner).setSelection(position) }
                Thread.sleep(4000)
                inst.uiAutomation.takeScreenshot()?.let { shot -> File(dir, "$position.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) } }
                scenario.onActivity { it.findViewById<Button>(R.id.voiceButton).let { b -> b.requestRectangleOnScreen(android.graphics.Rect(0, 0, b.width, b.height * 2), true) } }
                Thread.sleep(500)
                inst.uiAutomation.takeScreenshot()?.let { shot -> File(dir, "${position}b.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) } }
                scenario.onActivity {
                    assertEquals(label, it.findViewById<Button>(R.id.captureButton).text.toString())
                    assertEquals(position, it.findViewById<Spinner>(R.id.appLanguageSpinner).selectedItemPosition)
                    assertEquals("Texto de teste", it.findViewById<TextView>(R.id.recognizedText).text.toString())
                }
            }
        }
    }
}
