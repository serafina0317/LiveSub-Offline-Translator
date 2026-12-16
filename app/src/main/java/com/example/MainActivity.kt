package com.example

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.example.overlay.FloatingSubtitleService
import com.example.ui.AudioTranslatorViewModel
import com.example.ui.MainScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: AudioTranslatorViewModel by viewModels()

    // MediaProjection permission result launcher with detailed ColorOS / Android 14+ diagnostics
    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.dismissError()
            // Start foreground service FIRST so MediaProjection token is consumed only after
            // ServiceCompat.startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) runs.
            viewModel.startInternalCapture(result.resultCode, data)
            openOverlayIfEnabled()
        } else {
            val codeDesc = when (result.resultCode) {
                Activity.RESULT_CANCELED -> "RESULT_CANCELED(0)"
                Activity.RESULT_OK -> "RESULT_OK(-1)"
                else -> "code=${result.resultCode}"
            }
            val dataDesc = if (data == null) "空" else "非空"
            viewModel.showError(
                "系统内录授权未完成（$codeDesc，data=$dataDesc）。" +
                    "若您已点击“整个屏幕/立即开始”仍提示失败，请先关闭其他悬浮球或护眼滤镜，再重试一次。"
            )
        }
    }

    private var pendingMicCapture = false
    private var pendingCaptureAfterOverlay: Boolean? = null
    private var overlayCheckJob: Job? = null

    // Permission launcher for RECORD_AUDIO and POST_NOTIFICATIONS
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val recordAudioGranted = permissions[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions[Manifest.permission.POST_NOTIFICATIONS]
                ?: (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        } else {
            true
        }

        if (!notificationsGranted) {
            Toast.makeText(
                this,
                "建议开启通知权限，以确保系统内录前台服务在后台稳定运行",
                Toast.LENGTH_LONG
            ).show()
        }

        if (recordAudioGranted) {
            if (pendingMicCapture) {
                viewModel.startMicCapture()
                openOverlayIfEnabled()
            } else {
                launchScreenCaptureIntent()
            }
        } else {
            viewModel.showError("未获得麦克风/音频录制权限，无法采集音频。请在系统设置中允许本应用使用麦克风权限。")
            Toast.makeText(this, "未获得音频录制权限", Toast.LENGTH_SHORT).show()
        }
    }

    // Permission launcher for SYSTEM_ALERT_WINDOW (Floating Window overlay)
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (hasOverlayPermission()) {
            onOverlayAllowed(quiet = false)
        } else {
            viewModel.showError("未开启悬浮窗权限（显示在其他应用上层），字幕将暂时无法悬浮在视频上方。")
            resumePendingCapture()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            pendingMicCapture = savedInstanceState.getBoolean(STATE_PENDING_MIC_CAPTURE)
            if (savedInstanceState.containsKey(STATE_PENDING_CAPTURE_AFTER_OVERLAY)) {
                pendingCaptureAfterOverlay = savedInstanceState.getBoolean(STATE_PENDING_CAPTURE_AFTER_OVERLAY)
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            MyApplicationTheme {
                MainScreen(
                    viewModel = viewModel,
                    onRequestCapturePermission = { isMic -> checkAndRequestPermissions(isMic) },
                    onRequestOverlayPermission = { requestFloatingOverlay() }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_PENDING_MIC_CAPTURE, pendingMicCapture)
        pendingCaptureAfterOverlay?.let { outState.putBoolean(STATE_PENDING_CAPTURE_AFTER_OVERLAY, it) }
    }

    private fun hasOverlayPermission(): Boolean {
        if (Settings.canDrawOverlays(this)) return true
        val appOps = getSystemService(AppOpsManager::class.java) ?: return false
        return appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun onOverlayAllowed(quiet: Boolean) {
        viewModel.dismissError()
        if (pendingCaptureAfterOverlay != null) {
            resumePendingCapture()
            return
        }
        viewModel.startFloatingOverlay()
        if (!quiet) Toast.makeText(this, "悬浮字幕已开启", Toast.LENGTH_SHORT).show()
    }

    private fun resumePendingCapture() {
        val isMic = pendingCaptureAfterOverlay ?: return
        pendingCaptureAfterOverlay = null
        checkAndRequestPermissions(isMic, overlayAlreadyAsked = true)
    }

    /** Opens the floating subtitles together with capture, unless turned off in Settings. */
    private fun openOverlayIfEnabled() {
        if (viewModel.appSettings.value.isAutoOverlayEnabled && hasOverlayPermission()) {
            viewModel.startFloatingOverlay()
        }
    }

    fun requestFloatingOverlay(quiet: Boolean = false) {
        if (hasOverlayPermission()) {
            onOverlayAllowed(quiet)
            return
        }
        if (overlayCheckJob?.isActive == true) return
        overlayCheckJob = lifecycleScope.launch {
            repeat(4) {
                delay(250)
                if (hasOverlayPermission()) {
                    onOverlayAllowed(quiet)
                    return@launch
                }
            }
            val explanation = "请允许「悬浮窗 / 显示在其他应用上层」权限，以便实时字幕悬浮在视频画面上方。"
            Toast.makeText(this@MainActivity, explanation, Toast.LENGTH_LONG).show()
            viewModel.showError(explanation)
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                overlayPermissionLauncher.launch(intent)
            } catch (e: Exception) {
                try {
                    overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                } catch (ex: Exception) {
                    viewModel.showError("无法打开系统悬浮窗设置页（${ex.javaClass.simpleName}）：${ex.localizedMessage}")
                    resumePendingCapture()
                }
            }
        }
    }

    private fun checkAndRequestPermissions(isMic: Boolean = false, overlayAlreadyAsked: Boolean = false) {
        if (!overlayAlreadyAsked && viewModel.appSettings.value.isAutoOverlayEnabled && !hasOverlayPermission()) {
            pendingCaptureAfterOverlay = isMic
            requestFloatingOverlay()
            return
        }

        pendingMicCapture = isMic
        val permissionsToRequest = mutableListOf<String>()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionsToRequest.add(Manifest.permission.RECORD_AUDIO)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            if (isMic) {
                viewModel.startMicCapture()
                openOverlayIfEnabled()
            } else {
                launchScreenCaptureIntent()
            }
        }
    }

    private fun launchScreenCaptureIntent() {
        val mediaProjectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mediaProjectionManager == null) {
            viewModel.showError("当前设备不支持 MediaProjection 系统内录服务。")
            return
        }
        // ColorOS / Android 14+ guard: hide any active overlay window BEFORE launching the system
        // screen-capture dialog so tapjacking protection does not cancel the user's confirmation.
        if (FloatingSubtitleService.isOverlayActive.value) {
            viewModel.stopFloatingOverlay()
        }
        try {
            val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                try {
                    mediaProjectionManager.createScreenCaptureIntent(
                        MediaProjectionConfig.createConfigForDefaultDisplay()
                    )
                } catch (_: Throwable) {
                    mediaProjectionManager.createScreenCaptureIntent()
                }
            } else {
                mediaProjectionManager.createScreenCaptureIntent()
            }
            mediaProjectionLauncher.launch(captureIntent)
        } catch (e: Exception) {
            viewModel.showError("无法拉起系统内录授权弹窗（${e.javaClass.simpleName}）：${e.localizedMessage}")
        }
    }

    private companion object {
        const val STATE_PENDING_MIC_CAPTURE = "pending_mic_capture"
        const val STATE_PENDING_CAPTURE_AFTER_OVERLAY = "pending_capture_after_overlay"
    }
}
