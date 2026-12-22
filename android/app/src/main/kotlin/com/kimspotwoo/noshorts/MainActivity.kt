package com.kimspotwoo.noshorts

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).setMethodCallHandler { call, result ->
            when (call.method) {
                "isServiceEnabled" -> result.success(isBlockerServiceEnabled())
                "getSettings" -> result.success(BlockerSettings(this).toMap())
                "setSettings" -> {
                    val settings = BlockerSettings(this)
                    call.argument<Boolean>(BlockerSettings.KEY_MASK)?.let { settings.maskEnabled = it }
                    call.argument<Boolean>(BlockerSettings.KEY_WARNING)?.let { settings.warningEnabled = it }
                    call.argument<Boolean>(BlockerSettings.KEY_HARD_BLOCK)?.let { settings.hardBlockEnabled = it }
                    call.argument<Boolean>(BlockerSettings.KEY_EXTRA_CONFIRM)?.let { settings.extraConfirmEnabled = it }
                    call.argument<Int>(BlockerSettings.KEY_EXTRA_CONFIRM_COUNT)?.let { settings.extraConfirmCount = it }
                    result.success(settings.toMap())
                }
                "openAccessibilitySettings" -> {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun isBlockerServiceEnabled(): Boolean {
        val expected = ComponentName(this, ShortsBlockerService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    companion object {
        private const val CHANNEL = "com.kimspotwoo.noshorts/blocker"
    }
}
