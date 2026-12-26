package com.handmotion.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.handmotion.ai.library.GestureLibraryActivity
import com.handmotion.ai.sequence.SequenceEditorActivity
import com.handmotion.ai.service.GestureDetectionService
import com.handmotion.ai.studio.GestureStudioActivity
import com.handmotion.ai.studio.TestingLabActivity
import com.handmotion.ai.ui.UiKit

/**
 * Home screen. The product philosophy is literal: no predefined gestures are
 * offered anywhere. Every path leads into recording your own movement.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var detectionButton: Button
    private lateinit var statusText: TextView
    private lateinit var modelBanner: LinearLayout

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* detection can run without it, just silently */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val (screen, root) = UiKit.rootScreen(this)
        setContentView(screen)

        // ---- Header: logo + name + tagline -------------------------------
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.hm_logo)
            layoutParams = LinearLayout.LayoutParams(UiKit.dp(this@MainActivity, 96f), UiKit.dp(this@MainActivity, 96f))
        }
        root.addView(logo)

        val title = TextView(this).apply {
            setText(getString(R.string.app_name))
            setTextSize(34f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(UiKit.color(this@MainActivity, R.color.text_primary))
        }
        root.addView(title)

        val tagline = TextView(this).apply {
            setText(getString(R.string.tagline))
            setTextSize(15f)
            setTextColor(UiKit.color(this@MainActivity, R.color.accent_soft))
        }
        root.addView(tagline)

        val philosophy = TextView(this).apply {
            setText("“${getString(R.string.philosophy)}”")
            setTextSize(13f)
            setTextColor(UiKit.color(this@MainActivity, R.color.text_secondary))
            setPadding(0, UiKit.dp(this@MainActivity, 12f), 0, 0)
        }
        root.addView(philosophy)

        // ---- Model banner (only when missing) -----------------------------
        modelBanner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16f), UiKit.dp(this@MainActivity, 12f), UiKit.dp(this@MainActivity, 16f), UiKit.dp(this@MainActivity, 12f))
            setBackgroundColor(0x33FF5C5C)
            visibility = android.view.View.GONE
        }
        modelBanner.addView(TextView(this).apply {
            setText(getString(R.string.model_missing_title))
            setTextColor(UiKit.color(this@MainActivity, R.color.danger))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        modelBanner.addView(TextView(this).apply {
            setText(getString(R.string.model_missing_body))
            setTextColor(UiKit.color(this@MainActivity, R.color.text_primary))
            setTextSize(12f)
        })
        root.addView(modelBanner)

        // ---- Primary feature cards ----------------------------------------
        root.addView(UiKit.sectionTitle(this, "CUSTOM GESTURE PROGRAMMING"))

        val features = listOf(
            Triple("Gesture Studio", "Invent, record and program your own hand gestures — no predefined set.") {
                startActivity(Intent(this, GestureStudioActivity::class.java))
            },
            Triple("My Gesture Library", "Edit, duplicate, export, import and delete your personal gestures.") {
                startActivity(Intent(this, GestureLibraryActivity::class.java))
            },
            Triple("Gesture Sequences", "Chain moves into one command: gesture 1 → 2 → 3 → action.") {
                startActivity(Intent(this, SequenceEditorActivity::class.java))
            },
            Triple("Testing Lab", "Try your gesture repeatedly: expected vs detected, latency, false detections.") {
                startActivity(Intent(this, TestingLabActivity::class.java))
            },
        )
        for ((name, desc, action) in features) {
            root.addView(featureCard(name, desc) { action() })
        }

        // ---- Always-on detection toggle ------------------------------------
        root.addView(UiKit.sectionTitle(this, "ALWAYS-ON DETECTION"))
        val detectCard = UiKit.card(this)
        val detectColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 16f), UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 16f))
        }
        detectColumn.addView(TextView(this).apply {
            setText("Use gestures anywhere")
            setTextColor(UiKit.color(this@MainActivity, R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextSize(16f)
        })
        detectColumn.addView(TextView(this).apply {
            setText("Camera-based detection runs while HandMotion AI is open and as a foreground service when you enable it. Everything is on-device; no video is stored or transmitted.")
            setTextColor(UiKit.color(this@MainActivity, R.color.text_secondary))
            setTextSize(12f)
            setPadding(0, UiKit.dp(this@MainActivity, 6f), 0, UiKit.dp(this@MainActivity, 12f))
        })
        detectionButton = UiKit.accentButton(this, "Enable detection") { toggleService() }
        detectColumn.addView(detectionButton)
        detectCard.addView(detectColumn)
        root.addView(detectCard)

        // ---- Permissions & status ------------------------------------------
        root.addView(UiKit.sectionTitle(this, "PERMISSIONS & STATUS"))
        statusText = UiKit.bodyText(this, "", 13f)
        val statusCard = UiKit.card(this)
        statusCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 14f), UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 14f))
            addView(statusText)
            addView(UiKit.accentButton(this@MainActivity, "Grant permissions") { requestAllPermissions() }.also {
                it.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiKit.dp(this@MainActivity, 12f) }
            })
        })
        root.addView(statusCard)

        // ---- Setup hint if model missing -----------------------------------
        if (!HandMotionApplication.get(this).isHandModelBundled()) {
            modelBanner.visibility = android.view.View.VISIBLE
        }

        updateStatus()
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun featureCard(name: String, desc: String, onClick: () -> Unit): android.view.View {
        val card = UiKit.card(this)
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener { onClick() }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 16f), UiKit.dp(this@MainActivity, 18f), UiKit.dp(this@MainActivity, 16f))
        }
        column.addView(TextView(this).apply {
            setText(name)
            setTextColor(UiKit.color(this@MainActivity, R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextSize(17f)
        })
        column.addView(TextView(this).apply {
            setText(desc)
            setTextColor(UiKit.color(this@MainActivity, R.color.text_secondary))
            setTextSize(13f)
            setPadding(0, UiKit.dp(this@MainActivity, 4f), 0, 0)
        })
        card.addView(column)
        return card
    }

    private fun toggleService() {
        if (GestureDetectionService.isRunning) {
            stopService(Intent(this, GestureDetectionService::class.java))
            detectionButton.setText("Enable detection")
            Toast.makeText(this, "Detection stopped", Toast.LENGTH_SHORT).show()
        } else {
            if (!hasCameraPermission()) {
                requestAllPermissions()
                return
            }
            val intent = Intent(this, GestureDetectionService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            detectionButton.setText("Disable detection")
            Toast.makeText(this, getString(R.string.notif_detection_text), Toast.LENGTH_SHORT).show()
        }
        updateStatus()
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            updateStatus()
        }

    private fun requestAllPermissions() {
        val wanted = buildList {
            add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(wanted.toTypedArray())
    }

    private fun updateStatus() {
        val camera = if (hasCameraPermission()) "granted" else "missing"
        val accessibility = if (com.handmotion.ai.action.AccessibilityActionService.isEnabled()) "enabled" else "not enabled"
        val writeSettings = if (android.provider.Settings.System.canWrite(this)) "granted" else "missing (for brightness actions)"
        val model = if (HandMotionApplication.get(this).isHandModelBundled()) "bundled (offline)" else "NOT bundled"
        statusText.setText(
            "Camera permission: $camera\n" +
                "Accessibility service: $accessibility\n" +
                "WRITE_SETTINGS (brightness): $writeSettings\n" +
                "Hand model: $model\n" +
                "Detection: ${if (GestureDetectionService.isRunning) "running" else "stopped"}"
        )
    }
}
