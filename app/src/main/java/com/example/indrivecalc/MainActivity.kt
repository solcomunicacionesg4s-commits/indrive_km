package com.example.indrivecalc

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var overlayStatus: TextView
    private lateinit var accessibilityStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(32), dp(24), dp(32))
            setBackgroundColor(0xFF111111.toInt())
        }

        content.addView(TextView(this).apply {
            text = getString(R.string.main_title)
            textSize = 26f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }, fullWidthWrap())

        content.addView(TextView(this).apply {
            text = getString(R.string.main_description)
            textSize = 16f
            setTextColor(0xFFCCCCCC.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(24))
        }, fullWidthWrap())

        val overlayButton = Button(this).apply {
            text = getString(R.string.overlay_button)
            textSize = 16f
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
        content.addView(overlayButton, buttonLayoutParams())
        overlayStatus = statusView().also { content.addView(it, fullWidthWrap()) }

        val accessibilityButton = Button(this).apply {
            text = getString(R.string.accessibility_button)
            textSize = 16f
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        content.addView(accessibilityButton, buttonLayoutParams())
        accessibilityStatus = statusView().also { content.addView(it, fullWidthWrap()) }

        setContentView(content)
        updatePermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::overlayStatus.isInitialized) {
            updatePermissionStatus()
            sendBroadcast(Intent(InDriveCalcService.ACTION_REFRESH_OVERLAY).setPackage(packageName))
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            sendBroadcast(Intent(InDriveCalcService.ACTION_DISMISS_OVERLAY).setPackage(packageName))
        }
        super.onDestroy()
    }

    private fun updatePermissionStatus() {
        setStatus(overlayStatus, Settings.canDrawOverlays(this))
        setStatus(accessibilityStatus, isAccessibilityServiceEnabled())
    }

    private fun setStatus(view: TextView, enabled: Boolean) {
        val status = if (enabled) getString(R.string.permission_active) else getString(R.string.permission_pending)
        view.text = status
        view.setTextColor(if (enabled) 0xFF00E676.toInt() else 0xFFFFB74D.toInt())
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val component = ComponentName(this, InDriveCalcService::class.java).flattenToString()
        return enabledServices.split(':').any { it.equals(component, ignoreCase = true) }
    }

    private fun statusView() = TextView(this).apply {
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(0, dp(2), 0, dp(18))
    }

    private fun fullWidthWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun buttonLayoutParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(64)
    ).apply {
        bottomMargin = dp(8)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
