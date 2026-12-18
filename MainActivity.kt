package com.gakumas.hifoverlay

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.gakumas.hifoverlay.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var db: HifDatabase

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            launchOverlayService(result.resultCode, result.data)
        } else {
            Toast.makeText(this, "화면 캡처 권한이 거부되어 수동 모드로 시작합니다.", Toast.LENGTH_SHORT).show()
            launchOverlayService(null, null)
        }
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Proceeding regardless; notification enhances foreground stability
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = HifDatabaseRepository.load(this)
        requestNotificationPermissionIfNeeded()
        setupSpinners()
        setupListeners()
        refreshDeckPreview()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setupSpinners() {
        val idolNames = db.idols.map { "${it.nameKo} (${it.type} · ${it.primaryStat.labelKo})" }
        val idolAdapter = ArrayAdapter(this, R.layout.spinner_item, idolNames).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        binding.spinnerIdol.adapter = idolAdapter
        val liljaIndex = db.idols.indexOfFirst { it.id == "lilja" }.coerceAtLeast(0)
        binding.spinnerIdol.setSelection(liljaIndex)

        val archNames = db.archetypes.map { "${it.plan} - ${it.nameKo}" }
        val archAdapter = ArrayAdapter(this, R.layout.spinner_item, archNames).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        binding.spinnerArchetype.adapter = archAdapter

        binding.spinnerIdol.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val idol = db.idols[position]
                val archIdx = db.archetypes.indexOfFirst { it.id == idol.defaultArchetypeId }
                if (archIdx >= 0) binding.spinnerArchetype.setSelection(archIdx)
                refreshDeckPreview()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.spinnerArchetype.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                refreshDeckPreview()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupListeners() {
        binding.rgMode.setOnCheckedChangeListener { _, _ -> refreshDeckPreview() }
        binding.cbPouchDiscount.setOnCheckedChangeListener { _, _ -> refreshDeckPreview() }

        binding.btnOverlayPermission.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "이미 다른 앱 위에 표시 권한이 허용되어 있습니다.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnStartManualOverlay.setOnClickListener {
            if (!ensureOverlayPermission()) return@setOnClickListener
            launchOverlayService(null, null)
        }

        binding.btnStartOcrOverlay.setOnClickListener {
            if (!ensureOverlayPermission()) return@setOnClickListener
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        }

        binding.btnStopOverlay.setOnClickListener {
            stopService(Intent(this, OverlayService::class.java))
            Toast.makeText(this, "오버레이를 종료했습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ensureOverlayPermission(): Boolean {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "먼저 1번 버튼으로 오버레이 권한을 허용해 주세요.", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun buildCurrentRunState(): RunState {
        val mode = if (binding.rbDec2026.isChecked) HifMode.DEC_2026_REINFORCEMENT else HifMode.NORMAL
        val idol = db.idols.getOrNull(binding.spinnerIdol.selectedItemPosition) ?: db.idols.first()
        val arch = db.archetypes.getOrNull(binding.spinnerArchetype.selectedItemPosition) ?: db.archetypes.first()
        val pLv = binding.etPLv.text.toString().toIntOrNull() ?: 80
        val affection = binding.etAffection.text.toString().toIntOrNull() ?: 37
        val maxStamina = (binding.etMaxStamina.text.toString().toIntOrNull() ?: 40).coerceIn(20, 120)
        val spRate = (binding.etSupportSpRate.text.toString().toIntOrNull() ?: 80).coerceIn(0, 100)

        return RunState(
            mode = mode,
            phase = HifPhase.SELECTION,
            day = 1,
            idolId = idol.id,
            archetypeId = arch.id,
            pLv = pLv,
            affection = affection,
            stamina = maxStamina,
            maxStamina = maxStamina,
            ppt = 260,
            vo = 100,
            da = 100,
            vi = 100,
            supportSpRatePct = spRate,
            hasPouchDrinkDiscount = binding.cbPouchDiscount.isChecked
        )
    }

    private fun refreshDeckPreview() {
        val state = buildCurrentRunState()
        val deck = HifInferenceEngine.inferDeck(db, state)
        val proj = HifInferenceEngine.projectStatsAndEval(state, deck.recommendedSupports)
        val supportsText = deck.recommendedSupports.joinToString(" / ") { "${it.nameKo}(${it.rarity})" }

        val sb = StringBuilder()
        sb.appendLine("[${state.mode.labelKo}] ${deck.idol.nameKo} · ${deck.archetype.nameKo}")
        sb.appendLine("추천 파우치: ${deck.bestPouch}")
        sb.appendLine("핵심 스킬: ${deck.coreSkills.take(4).joinToString(", ")}")
        sb.appendLine("추천 드링크: ${deck.drinkPriorities.take(3).joinToString(", ")}")
        sb.appendLine("추천 서포트: $supportsText")
        sb.appendLine("레슨 골격: ${deck.lessonPlanSummary}")
        sb.appendLine("예상 평가치: 평균 ${proj.avgEval.finalEval}(${proj.avgEval.rankLabel}) / 상방 ${proj.upsideEval.finalEval}(${proj.upsideEval.rankLabel})")
        sb.appendLine("주의: ${deck.trapWarning}")
        binding.tvDeckPreview.text = sb.toString().trim()
    }

    private fun launchOverlayService(resultCode: Int?, projectionData: Intent?) {
        val state = buildCurrentRunState()
        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra(OverlayService.EXTRA_MODE, state.mode.id)
            putExtra(OverlayService.EXTRA_IDOL_ID, state.idolId)
            putExtra(OverlayService.EXTRA_ARCHETYPE_ID, state.archetypeId)
            putExtra(OverlayService.EXTRA_PLV, state.pLv)
            putExtra(OverlayService.EXTRA_AFFECTION, state.affection)
            putExtra(OverlayService.EXTRA_MAX_STAMINA, state.maxStamina)
            putExtra(OverlayService.EXTRA_SP_RATE, state.supportSpRatePct)
            putExtra(OverlayService.EXTRA_POUCH_DISCOUNT, state.hasPouchDrinkDiscount)
            if (resultCode != null && projectionData != null) {
                putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                putExtra(OverlayService.EXTRA_PROJECTION_DATA, projectionData)
            }
        }
        ContextCompat.startForegroundService(this, intent)
        Toast.makeText(this, "오버레이 실행 중입니다. 게임 화면으로 전환하세요.", Toast.LENGTH_SHORT).show()
    }
}
