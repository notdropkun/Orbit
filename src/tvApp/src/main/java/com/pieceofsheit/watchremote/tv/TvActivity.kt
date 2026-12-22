package com.pieceofsheit.watchremote.tv

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine

class TvActivity : ComponentActivity() {
    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TvServer.start(applicationContext)
        TvKeepAliveService.start(applicationContext)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val state by TvServer.state.collectAsStateWithLifecycle()
                val accent by TvServer.accent.collectAsStateWithLifecycle()
                val accessibilityReady by TvAccessibilityService.serviceEnabled.collectAsStateWithLifecycle()
                var soundEnabled by remember { mutableStateOf(OrbitSoundEngine.isEnabled(applicationContext)) }

                TvHomeScreen(
                    state = state,
                    accent = accent,
                    accessibilityReady = accessibilityReady,
                    soundEnabled = soundEnabled,
                    onPairClick = {
                        OrbitSoundEngine.play(applicationContext, OrbitCue.TOGGLE, 0.35f)
                        TvServer.startPairingMode()
                    },
                    onStopPairClick = {
                        OrbitSoundEngine.play(applicationContext, OrbitCue.TAP, 0.30f)
                        TvServer.stopPairingMode()
                    },
                    onOpenAccessibility = {
                        OrbitSoundEngine.play(applicationContext, OrbitCue.TAP, 0.30f)
                        runCatching {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    },
                    onForgetWatch = {
                        OrbitSoundEngine.play(applicationContext, OrbitCue.DISCONNECTED, 0.40f)
                        TvServer.forgetWatch()
                    },
                    onToggleSound = {
                        val next = !soundEnabled
                        soundEnabled = next
                        OrbitSoundEngine.setEnabled(applicationContext, next)
                        if (next) OrbitSoundEngine.play(applicationContext, OrbitCue.TOGGLE, 0.45f)
                    },
                    onCycleAccent = {
                        val next = accent.next()
                        OrbitSoundEngine.play(applicationContext, OrbitCue.TOGGLE, 0.35f)
                        TvServer.setAccent(next)
                    },
                    onRenameTv = {
                        OrbitSoundEngine.play(applicationContext, OrbitCue.TAP, 0.3f)
                        val field = EditText(this@TvActivity).apply {
                            setText(state.tvName)
                            setSelection(text.length)
                            inputType = InputType.TYPE_CLASS_TEXT
                            hint = "TV name"
                        }
                        val wrap = LinearLayout(this@TvActivity).apply {
                            setPadding(48, 16, 48, 0)
                            addView(field)
                        }
                        AlertDialog.Builder(this@TvActivity)
                            .setTitle("Rename TV")
                            .setView(wrap)
                            .setPositiveButton("Save") { _, _ ->
                                if (TvServer.renameTv(field.text?.toString())) {
                                    OrbitSoundEngine.play(applicationContext, OrbitCue.TOGGLE, 0.35f)
                                }
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        TvServer.start(applicationContext)
        TvKeepAliveService.start(applicationContext)
    }
}
