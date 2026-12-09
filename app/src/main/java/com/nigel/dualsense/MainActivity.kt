package com.nigel.dualsense

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

class MainActivity : Activity() {

    private lateinit var controller: ControllerView
    private lateinit var haptics: HapticEngine
    private lateinit var motion: MotionEngine
    private lateinit var settings: Settings
    private lateinit var menu: SettingsMenu

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }

        settings = Settings(this)
        haptics = HapticEngine(this)
        motion = MotionEngine(this)
        controller = ControllerView(this)
        controller.haptics = haptics

        motion.listener = MotionEngine.Listener { gx, gy, gz, ax, ay, az ->
            controller.handleMotion(gx, gy, gz, ax, ay, az)
        }
        controller.onLightModeTap = { settings.lightMode = it }
        controller.onPlayerTap = { settings.player = it }

        menu = SettingsMenu(
            this, settings, motion.hasGyro, motion.hasAccel,
            { applyAll() },
            { controller.calibrateMotion() }
        )
        controller.onMenuRequested = { menu.show() }

        setContentView(controller)
        applyAll()
        hideSystemBars()
    }

    private fun applyAll() {
        controller.applySettings(settings)
        val mode = settings.gyroMode
        motion.configure(mode == 1 || mode == 2, mode == 3)
    }

    override fun onResume() {
        super.onResume()
        motion.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onPause() {
        super.onPause()
        motion.stop()
        controller.releaseAll()
        haptics.cancel()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }
}
