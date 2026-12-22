package ru.family.control.child.policy

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.family.control.core.policy.AppPolicyDao
import ru.family.control.core.policy.ControlScheduleDao
import java.util.Calendar
import javax.inject.Inject

@AndroidEntryPoint
class ControlAccessibilityService : AccessibilityService() {
    @Inject lateinit var policyDao: AppPolicyDao
    @Inject lateinit var scheduleDao: ControlScheduleDao
    @Inject lateinit var screenTimeRepository: ScreenTimeRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var blockedPackage: String? = null
    private var overlayView: LinearLayout? = null

    override fun onServiceConnected() {
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            packageNames = null
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return

        scope.launch {
            val shouldBlock = shouldBlock(packageName)
            if (shouldBlock) {
                blockedPackage = packageName
                Handler(Looper.getMainLooper()).post {
                    showBlockOverlay(packageName)
                }
                performGlobalAction(GLOBAL_ACTION_HOME)
            } else if (overlayView != null && packageName != blockedPackage) {
                Handler(Looper.getMainLooper()).post(::hideBlockOverlay)
            }
        }
    }

    private suspend fun shouldBlock(packageName: String): Boolean {
        val policy = policyDao.find(packageName)
        if (policy?.mode == "block") return true

        if (policy?.mode == "allow" || policy?.mode == "limited") {
            val limitMillis = policy.dailyLimitMillis +
                policy.extraMinutesAllowed * 60_000L
            val usedMillis = screenTimeRepository.getForegroundMillis(packageName)
            if (limitMillis > 0L && usedMillis >= limitMillis) return true
        }

        val now = Calendar.getInstance()
        val dayOfWeek = now.get(Calendar.DAY_OF_WEEK)
        val dayBit = 1 shl ((dayOfWeek + 5) % 7)
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val inBlockSchedule = scheduleDao.enabled().any { schedule ->
            schedule.mode == "block" &&
                (schedule.daysMask and dayBit) != 0 &&
                if (schedule.startMinute <= schedule.endMinute) {
                    minute in schedule.startMinute until schedule.endMinute
                } else {
                    minute >= schedule.startMinute || minute < schedule.endMinute
                }
        }
        if (inBlockSchedule) return policy?.mode != "allow"

        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBlockOverlay(packageName: String) {
        if (!Settings.canDrawOverlays(this)) return
        if (overlayView != null) return

        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            setBackgroundColor(0xFFF7F7F7.toInt())
        }
        val title = TextView(this).apply {
            text = "Приложение временно заблокировано"
            textSize = 20f
            setTextColor(0xFF111111.toInt())
        }
        val reason = TextView(this).apply {
            text = "Пакет: $packageName"
            setPadding(0, 16, 0, 16)
            setTextColor(0xFF333333.toInt())
        }
        val extraButton = Button(this).apply {
            text = "Попросить ещё время"
            setOnClickListener {
                scope.launch {
                    screenTimeRepository.requestExtraTime(packageName, 15)
                }
                text = "Запрос отправлен родителю"
                isEnabled = false
            }
        }
        val closeButton = Button(this).apply {
            text = "Закрыть"
            setOnClickListener { hideBlockOverlay() }
        }
        view.addView(title)
        view.addView(reason)
        view.addView(extraButton)
        view.addView(closeButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        getSystemService(WINDOW_SERVICE).let {
            (it as WindowManager).addView(view, params)
        }
        overlayView = view
    }

    private fun hideBlockOverlay() {
        overlayView?.let {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
        }
        overlayView = null
        blockedPackage = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hideBlockOverlay()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hideBlockOverlay()
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() = Unit
}
