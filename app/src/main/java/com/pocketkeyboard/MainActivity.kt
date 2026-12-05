package com.pocketkeyboard

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.pocketkeyboard.ui.screens.MainScreen
import com.pocketkeyboard.ui.theme.PocketKeyboardTheme
import com.pocketkeyboard.viewmodel.FocusUnlockKey
import com.pocketkeyboard.viewmodel.KeyboardViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: KeyboardViewModel by viewModels()
    private var lastVolPressMs: Long = 0L
    private var consumedUnlockKeyCode: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PocketKeyboardTheme {
                MainScreen(viewModel = viewModel)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window?.decorView?.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (viewModel.isLowLatencyTouchActive) {
            val action = ev.actionMasked
            if (action == MotionEvent.ACTION_DOWN ||
                action == MotionEvent.ACTION_POINTER_DOWN ||
                action == MotionEvent.ACTION_HOVER_ENTER
            ) {
                window?.decorView?.requestUnbufferedDispatch(ev)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP && consumedUnlockKeyCode == event.keyCode) {
            consumedUnlockKeyCode = null
            return true
        }

        if (viewModel.isFocusLocked.value) {
            val code = event.keyCode
            val isVolUp = code == KeyEvent.KEYCODE_VOLUME_UP
            val isVolDown = code == KeyEvent.KEYCODE_VOLUME_DOWN

            if (isVolUp || isVolDown) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    val shouldUnlock = when (viewModel.focusUnlockKey.value) {
                        FocusUnlockKey.ANY_VOLUME -> true
                        FocusUnlockKey.VOLUME_UP -> isVolUp
                        FocusUnlockKey.VOLUME_DOWN -> isVolDown
                        FocusUnlockKey.DOUBLE_VOLUME -> {
                            val now = SystemClock.elapsedRealtime()
                            val hit = (now - lastVolPressMs) <= 600L
                            lastVolPressMs = if (hit) 0L else now
                            hit
                        }
                    }
                    if (shouldUnlock) {
                        consumedUnlockKeyCode = code
                        viewModel.setFocusLocked(false)
                    }
                }
                // Swallow all volume events while locked so volume HUD never interrupts play/drawing
                return true
            }
        }

        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        // Pressing Power turns off the screen (triggering onStop); release Focus Lock automatically.
        if (viewModel.isFocusLocked.value) {
            lastVolPressMs = 0L
            consumedUnlockKeyCode = null
            viewModel.setFocusLocked(false)
        }
    }
}
