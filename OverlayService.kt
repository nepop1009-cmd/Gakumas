package com.gakumas.hifoverlay

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class OverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "gakumas_hif_overlay_channel"
        const val NOTIFICATION_ID = 1001

        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_IDOL_ID = "extra_idol_id"
        const val EXTRA_ARCHETYPE_ID = "extra_archetype_id"
        const val EXTRA_PLV = "extra_plv"
        const val EXTRA_AFFECTION = "extra_affection"
        const val EXTRA_MAX_STAMINA = "extra_max_stamina"
        const val EXTRA_SP_RATE = "extra_sp_rate"
        const val EXTRA_POUCH_DISCOUNT = "extra_pouch_discount"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var db: HifDatabase
    private lateinit var ocrAnalyzer: OcrAnalyzer
    private lateinit var captureManager: ScreenCaptureManager

    private var runState = RunState()
    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        db = HifDatabaseRepository.load(this)
        ocrAnalyzer = OcrAnalyzer(db)
        captureManager = ScreenCaptureManager(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundSafe()
        initOverlayWindow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            val modeId = it.getStringExtra(EXTRA_MODE) ?: HifMode.NORMAL.id
            val mode = HifMode.values().find { m -> m.id == modeId } ?: HifMode.NORMAL
            val maxStam = it.getIntExtra(EXTRA_MAX_STAMINA, 72).coerceIn(40, 120)

            runState = runState.copy(
                mode = mode,
                idolId = it.getStringExtra(EXTRA_IDOL_ID) ?: "lilja",
                archetypeId = it.getStringExtra(EXTRA_ARCHETYPE_ID) ?: "logic_motivation",
                pLv = it.getIntExtra(EXTRA_PLV, 60),
                affection = it.getIntExtra(EXTRA_AFFECTION, 20),
                stamina = maxStam,
                maxStamina = maxStam,
                ppt = 260,
                supportSpRatePct = it.getIntExtra(EXTRA_SP_RATE, 80),
                hasPouchDrinkDiscount = it.getBooleanExtra(EXTRA_POUCH_DISCOUNT, true)
            )

            val resultCode = it.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            @Suppress("DEPRECATION")
            val projectionData = it.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA)
            if (resultCode == Activity.RESULT_OK && projectionData != null) {
                val ok = captureManager.initialize(resultCode, projectionData)
                runState = runState.copy(
                    lastOcrSummary = if (ok) "OCR 준비 완료 (버튼 탭으로 캡처)" else "OCR 초기화 실패 (수동 조작 사용)"
                )
            }
        }
        renderState()
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun initOverlayWindow() {
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 220
        }

        bindOverlayControls()
        windowManager.addView(overlayView, layoutParams)
    }

    private fun bindOverlayControls() {
        val tvBubble = overlayView.findViewById<TextView>(R.id.tvBubble)
        val layoutCard = overlayView.findViewById<LinearLayout>(R.id.layoutCard)

        // Draggable bubble with click detection
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        tvBubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    layoutParams.x = initialX + (event.rawX - touchX).toInt()
                    layoutParams.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(overlayView, layoutParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - touchX)
                    val dy = abs(event.rawY - touchY)
                    if (dx < 12 && dy < 12) {
                        isExpanded = true
                        tvBubble.visibility = View.GONE
                        layoutCard.visibility = View.VISIBLE
                        renderState()
                    }
                    true
                }
                else -> false
            }
        }

        overlayView.findViewById<Button>(R.id.btnCollapse).setOnClickListener {
            isExpanded = false
            layoutCard.visibility = View.GONE
            tvBubble.visibility = View.VISIBLE
        }

        overlayView.findViewById<Button>(R.id.btnModeToggle).setOnClickListener {
            val nextMode = if (runState.mode == HifMode.NORMAL) {
                HifMode.DEC_2026_REINFORCEMENT
            } else {
                HifMode.NORMAL
            }
            runState = runState.copy(mode = nextMode)
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnDayMinus).setOnClickListener {
            runState = runState.copy(day = (runState.day - 1).coerceAtLeast(1))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnDayPlus).setOnClickListener {
            val maxDay = runState.phase.maxDays
            runState = runState.copy(day = (runState.day + 1).coerceAtMost(maxDay))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnSpDone).setOnClickListener {
            runState = runState.copy(
                spPublicLessonsDone = (runState.spPublicLessonsDone + 1).coerceAtMost(HifInferenceEngine.TOTAL_PUBLIC_LESSONS),
                vo = (runState.vo + 110).coerceAtMost(runState.phase.statCap)
            )
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnPhaseToggle).setOnClickListener {
            val nextPhase = if (runState.phase == HifPhase.SELECTION) HifPhase.FINALS else HifPhase.SELECTION
            val recoveredStam = if (nextPhase == HifPhase.FINALS) {
                (runState.stamina + HifInferenceEngine.postExamStaminaRecovery(runState.maxStamina)).coerceAtMost(runState.maxStamina)
            } else {
                runState.stamina
            }
            runState = runState.copy(
                phase = nextPhase,
                day = 1,
                ppt = 260,
                stamina = recoveredStam
            )
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnStamMinus).setOnClickListener {
            runState = runState.copy(stamina = (runState.stamina - 10).coerceAtLeast(0))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnStamPlus).setOnClickListener {
            runState = runState.copy(stamina = (runState.stamina + 15).coerceAtMost(runState.maxStamina))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnPptPlus).setOnClickListener {
            runState = runState.copy(ppt = (runState.ppt + 50).coerceAtMost(2000))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnDeckMinus).setOnClickListener {
            runState = runState.copy(deckCardCount = (runState.deckCardCount - 1).coerceAtLeast(10))
            renderState()
        }

        overlayView.findViewById<Button>(R.id.btnOcrScan).setOnClickListener {
            triggerOcrScan()
        }

        overlayView.findViewById<Button>(R.id.btnCloseService).setOnClickListener {
            stopSelf()
        }
    }

    private fun triggerOcrScan() {
        val tvOcr = overlayView.findViewById<TextView>(R.id.tvOcrStatus)
        if (!captureManager.isReady) {
            tvOcr.text = "OCR 상태: 화면 캡처 권한 없음 (메인 화면 3번 버튼으로 시작)"
            return
        }
        tvOcr.text = "OCR 상태: 화면 캡처 및 일본어 텍스트 분석 중..."
        captureManager.captureFrame { bitmap ->
            if (bitmap == null) {
                tvOcr.text = "OCR 상태: 프레임 획득 실패 (잠시 후 다시 시도)"
                return@captureFrame
            }
            ocrAnalyzer.analyzeBitmap(bitmap) { result ->
                bitmap.recycle()
                runState = runState.copy(
                    mode = result.detectedMode ?: runState.mode,
                    idolId = result.detectedIdolId ?: runState.idolId,
                    stamina = result.detectedStamina?.first ?: runState.stamina,
                    maxStamina = result.detectedStamina?.second ?: runState.maxStamina,
                    ppt = result.detectedPpt ?: runState.ppt,
                    day = result.detectedDay ?: runState.day,
                    isSaleActive = result.isSaleDetected,
                    lastOcrSummary = result.summaryKo
                )
                renderState()
            }
        }
    }

    private fun renderState() {
        val rec = HifInferenceEngine.recommendChoice(db, runState)
        val idolName = db.idols.find { it.id == runState.idolId }?.nameKo ?: runState.idolId

        overlayView.findViewById<TextView>(R.id.tvHeader).text =
            "$idolName · ${runState.phase.labelKo} ${runState.day}/${runState.phase.maxDays}일"
        overlayView.findViewById<Button>(R.id.btnModeToggle).text =
            if (runState.mode == HifMode.NORMAL) "일반" else "강화월간"

        overlayView.findViewById<TextView>(R.id.tvRecTitle).text =
            "[${rec.priorityBadge}] ${rec.titleKo}"

        val bodyText = buildString {
            rec.actionLines.forEach { appendLine("• $it") }
            appendLine("• 체력 ${runState.stamina}/${runState.maxStamina} · Ppt ${runState.ppt} · 덱 ${runState.deckCardCount}장")
            appendLine("• ${rec.discountPreview}")
            append("• ${rec.postExamRecoveryPreview}")
        }
        overlayView.findViewById<TextView>(R.id.tvRecBody).text = bodyText

        val p = rec.projection
        overlayView.findViewById<TextView>(R.id.tvProjection).text =
            "전8SP 확률 ${p.allEightSpProbabilityPct.toInt()}% (SP율 ${runState.supportSpRatePct}%)\n" +
                "평균 ${p.avgStatsTotal} / 평가 ${p.avgEval.finalEval}(${p.avgEval.rankLabel})\n" +
                "상방 ${p.upsideStatsTotal} / 평가 ${p.upsideEval.finalEval}(${p.upsideEval.rankLabel})\n" +
                p.ssrChainNote

        val warningLines = listOfNotNull(rec.intervalGuardWarning, p.spEfficiencyWarning)
        val tvWarnings = overlayView.findViewById<TextView>(R.id.tvWarnings)
        if (warningLines.isNotEmpty()) {
            tvWarnings.visibility = View.VISIBLE
            tvWarnings.text = warningLines.joinToString("\n")
        } else {
            tvWarnings.visibility = View.GONE
        }

        overlayView.findViewById<TextView>(R.id.tvOcrStatus).text =
            "OCR 상태: ${runState.lastOcrSummary}"
    }

    override fun onDestroy() {
        super.onDestroy()
        captureManager.release()
        ocrAnalyzer.close()
        try {
            if (::overlayView.isInitialized) {
                windowManager.removeView(overlayView)
            }
        } catch (_: Exception) {
        }
    }
}
