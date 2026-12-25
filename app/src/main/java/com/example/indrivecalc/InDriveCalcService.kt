package com.example.indrivecalc

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Toast
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

class InDriveCalcService : AccessibilityService() {
    private var windowManager: WindowManager? = null
    private var floatingButton: TextView? = null
    private var dismissTarget: TextView? = null
    private var receiverRegistered = false

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_DISMISS_OVERLAY -> removeOverlay()
                else -> refreshOverlay()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        registerRefreshReceiver()
        refreshOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        removeOverlay()
        if (receiverRegistered) {
            unregisterReceiver(refreshReceiver)
            receiverRegistered = false
        }
        super.onDestroy()
    }

    private fun registerRefreshReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_REFRESH_OVERLAY)
            addAction(ACTION_DISMISS_OVERLAY)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(refreshReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(refreshReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun refreshOverlay() {
        if (Settings.canDrawOverlays(this)) {
            addOverlay()
        } else {
            removeOverlay()
        }
    }

    private fun addOverlay() {
        if (floatingButton != null) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val button = TextView(this).apply {
            text = getString(R.string.overlay_default_text)
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(32).toFloat()
                setColor(0xE6111111.toInt())
                setStroke(dp(2), 0xFF00E676.toInt())
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(220)
        }

        button.setOnTouchListener(createTouchListener(button, params, manager))
        button.setOnClickListener { calculateAndShow() }

        try {
            manager.addView(button, params)
            windowManager = manager
            floatingButton = button
        } catch (exception: WindowManager.BadTokenException) {
            Toast.makeText(this, R.string.overlay_unavailable, Toast.LENGTH_SHORT).show()
        } catch (exception: SecurityException) {
            Toast.makeText(this, R.string.overlay_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun createTouchListener(
        button: TextView,
        params: WindowManager.LayoutParams,
        manager: WindowManager
    ) = View.OnTouchListener { _, event ->
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                button.setTag(
                    R.id.touch_state,
                    TouchState(event.rawX, event.rawY, params.x, params.y, touchSlop)
                )
                true
            }

            MotionEvent.ACTION_MOVE -> {
                val state = button.getTag(R.id.touch_state) as? TouchState
                if (state != null) {
                    val deltaX = (event.rawX - state.startRawX).toInt()
                    val deltaY = (event.rawY - state.startRawY).toInt()
                    if (state.dragging || abs(deltaX) > state.touchSlop || abs(deltaY) > state.touchSlop) {
                        state.dragging = true
                        showDismissTarget(manager)
                        params.x = (state.startX + deltaX).coerceIn(
                            0,
                            (resources.displayMetrics.widthPixels - button.width).coerceAtLeast(0)
                        )
                        params.y = (state.startY + deltaY).coerceIn(
                            0,
                            (resources.displayMetrics.heightPixels - button.height).coerceAtLeast(0)
                        )
                        try {
                            manager.updateViewLayout(button, params)
                        } catch (exception: IllegalArgumentException) {
                            Log.w(TAG, "Overlay window was removed while dragging", exception)
                            removeOverlay()
                        }
                    }
                }
                true
            }

            MotionEvent.ACTION_UP -> {
                val state = button.getTag(R.id.touch_state) as? TouchState
                button.setTag(R.id.touch_state, null)
                val shouldDismiss = state?.dragging == true &&
                    isOverDismissTarget(event.rawX, event.rawY)
                removeDismissTarget()
                if (shouldDismiss) {
                    removeOverlay()
                    Toast.makeText(this, R.string.overlay_dismissed, Toast.LENGTH_SHORT).show()
                } else if (state?.dragging != true) {
                    button.performClick()
                }
                true
            }

            MotionEvent.ACTION_CANCEL -> {
                button.setTag(R.id.touch_state, null)
                removeDismissTarget()
                true
            }

            else -> false
        }
    }

    private fun calculateAndShow() {
        val root = rootInActiveWindow
        if (root == null) {
            showError(getString(R.string.no_screen_text))
            return
        }

        val screenText = StringBuilder()
        try {
            appendNodeText(root, screenText)
        } finally {
            root.recycle()
        }

        val parsed = TripTextParser.parse(screenText.toString())
        if (parsed == null) {
            val message = if (screenText.isEmpty()) {
                getString(R.string.no_screen_text)
            } else {
                getString(R.string.no_price_or_distance)
            }
            showError(message)
            return
        }

        val pricePerKm = parsed.priceCop / parsed.totalKm
        val result = "${formatCop(pricePerKm)}/km (${formatKm(parsed.totalKm)} km)"
        floatingButton?.text = result
        Toast.makeText(this, result, Toast.LENGTH_SHORT).show()
    }

    private fun appendNodeText(node: AccessibilityNodeInfo, output: StringBuilder) {
        if (isVisibleOnScreen(node)) {
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let {
                output.append(it).append(' ')
            }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
                output.append(it).append(' ')
            }
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                appendNodeText(child, output)
            } finally {
                child.recycle()
            }
        }
    }

    private fun isVisibleOnScreen(node: AccessibilityNodeInfo): Boolean {
        if (node.isVisibleToUser) return true
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return bounds.intersects(
            0,
            0,
            resources.displayMetrics.widthPixels,
            resources.displayMetrics.heightPixels
        )
    }

    private fun showError(message: String) {
        floatingButton?.text = getString(R.string.overlay_default_text)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun removeOverlay() {
        removeDismissTarget()
        val button = floatingButton ?: return
        try {
            windowManager?.removeView(button)
        } catch (exception: IllegalArgumentException) {
            Log.w(TAG, "Overlay window was already removed", exception)
        }
        floatingButton = null
        windowManager = null
    }

    private fun showDismissTarget(manager: WindowManager) {
        if (dismissTarget != null) return
        val target = TextView(this).apply {
            text = getString(R.string.overlay_dismiss_target)
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(0xEEB3261E.toInt())
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }
        try {
            manager.addView(target, params)
            dismissTarget = target
        } catch (exception: WindowManager.BadTokenException) {
            Log.w(TAG, "Could not show the overlay dismissal target", exception)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Could not show the overlay dismissal target", exception)
        }
    }

    private fun isOverDismissTarget(rawX: Float, rawY: Float): Boolean {
        val target = dismissTarget ?: return false
        val location = IntArray(2)
        target.getLocationOnScreen(location)
        return rawX >= location[0] &&
            rawX <= location[0] + target.width &&
            rawY >= location[1] &&
            rawY <= location[1] + target.height
    }

    private fun removeDismissTarget() {
        val target = dismissTarget ?: return
        try {
            windowManager?.removeView(target)
        } catch (exception: IllegalArgumentException) {
            Log.w(TAG, "Dismissal target window was already removed", exception)
        }
        dismissTarget = null
    }

    private fun formatCop(value: Double): String {
        val formatter = NumberFormat.getIntegerInstance(Locale("es", "CO"))
        return "$" + formatter.format(value)
    }

    private fun formatKm(value: Double): String {
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ','
            decimalSeparator = '.'
        }
        val formatter = DecimalFormat("#,##0.0#", symbols)
        return formatter.format(value)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class TouchState(
        val startRawX: Float,
        val startRawY: Float,
        val startX: Int,
        val startY: Int,
        val touchSlop: Int,
        var dragging: Boolean = false
    )

    companion object {
        const val ACTION_REFRESH_OVERLAY = "com.example.indrivecalc.REFRESH_OVERLAY"
        const val ACTION_DISMISS_OVERLAY = "com.example.indrivecalc.DISMISS_OVERLAY"
        private const val TAG = "InDriveCalcService"
    }
}

internal object TripTextParser {
    private val distancePattern = Regex(
        """(?i)(?<![\p{L}\d])(\d+(?:[.,]\d+)?)\s*(km|kil[oó]metros?|m|metros?)(?![\p{L}])"""
    )
    private val meterPattern = Regex(
        """(?i)(?<![\p{L}\d])(\d+(?:[.,]\d+)?)\s*(m|metros?)(?![\p{L}])"""
    )
    private val timedLegPattern = Regex(
        """(?i)(\d+)\s*min(?:utos?)?\s*[,;:\-]?\s*(\d+(?:[.,]\d+)?)\s*(km|kil[oó]metros?|m|metros?)(?![\p{L}])"""
    )
    private val currencyPricePattern = Regex(
        """(?i)(?:COP\s*|\$\s*)(\d{1,3}(?:[.,]\d{3})+|\d+)(?![\d.,])"""
    )
    private val plainPricePattern = Regex(
        """(?i)(?<![\p{L}\d.,])(\d{1,3}(?:[.,]\d{3})+|\d{4,})(?![\d.,]|\s*(?:km|m)\b)"""
    )

    fun parse(text: String): ParsedTrip? {
        val timedLegs = timedLegPattern.findAll(text).mapNotNull { match ->
            val distance = toKilometers(match.groupValues[2], match.groupValues[3])
                ?: return@mapNotNull null
            TimedLeg(match.groupValues[1], distance)
        }.distinct().toList()

        val meterDistances = meterPattern.findAll(text).mapNotNull { match ->
            toKilometers(match.groupValues[1], match.groupValues[2])
        }.distinct().toList()

        val distances: List<Double> = if (timedLegs.isNotEmpty()) {
            timedLegs.map { it.distanceKm } + meterDistances
        } else {
            distancePattern.findAll(text).mapNotNull { match ->
                toKilometers(match.groupValues[1], match.groupValues[2])
            }.distinct().toList()
        }
        val totalKm = distances.sum()
        if (totalKm <= 0.0) return null

        val price = findPrice(text) ?: return null
        if (price <= 0L) return null
        return ParsedTrip(price.toDouble(), totalKm)
    }

    private fun toKilometers(amountText: String, unitText: String): Double? {
        val amount = amountText.replace(',', '.').toDoubleOrNull() ?: return null
        return if (unitText.lowercase(Locale.ROOT).startsWith("m")) {
            amount / 1000.0
        } else {
            amount
        }
    }

    private fun findPrice(text: String): Long? {
        val currencyMatch = currencyPricePattern.find(text)
        val amount = currencyMatch?.groupValues?.get(1)
            ?: plainPricePattern.find(text)?.groupValues?.get(1)
            ?: return null
        return amount.filter { it.isDigit() }.toLongOrNull()
    }

    private data class TimedLeg(val durationMinutes: String, val distanceKm: Double)
}

internal data class ParsedTrip(val priceCop: Double, val totalKm: Double)
