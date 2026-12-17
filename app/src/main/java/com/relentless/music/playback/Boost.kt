package com.relentless.music.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import com.relentless.music.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The volume booster: Android's [LoudnessEnhancer] on the player's own audio session, so only this app gets louder.
 * The effect squeezes the peaks it would otherwise clip. The amount is [com.relentless.music.data.settings.Prefs.boost],
 * the extra over 100%: up to [SAFE] is the safe zone, anything more needs [unlocked].
 */
object Boost {
    const val SAFE = 40
    const val HIGH = 70
    const val MAX = 100

    /** 100 extra is +15 dB; in millibels, as the effect takes it. */
    fun gainMb(boost: Int): Int = boost.coerceIn(0, MAX) * 15

    /** The listener accepted the risk of going past the safe zone; forgotten when the app restarts or headphones connect. */
    val unlocked = MutableStateFlow(false)

    /** False on the rare phone that refuses the effect. */
    val supported = MutableStateFlow(true)

    fun set(value: Int) {
        val v = value.coerceIn(0, if (unlocked.value) MAX else SAFE)
        AppGraph.settings.update { it.copy(boost = v) }
    }

    /** Headphones just connected: back inside the safe zone, so a speaker-sized boost never lands in the ears. */
    private fun relock() {
        unlocked.value = false
        set(AppGraph.settings.current.boost)
    }

    /** Applies the chosen boost to [sessionId] until [Effect.release]. */
    class Effect(context: Context, sessionId: Int) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val effect = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        private val audio = context.getSystemService(AudioManager::class.java)
        private val headphones = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        )
        private val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { it.isSink && it.type in headphones }) relock()
            }
        }

        init {
            supported.value = effect != null
            audio.registerAudioDeviceCallback(devices, null)
            scope.launch {
                AppGraph.settings.state.map { it.boost }.distinctUntilChanged().collect { boost ->
                    runCatching {
                        effect?.setTargetGain(gainMb(boost))
                        effect?.enabled = boost > 0
                    }.onFailure { supported.value = false }
                }
            }
        }

        fun release() {
            scope.cancel()
            audio.unregisterAudioDeviceCallback(devices)
            effect?.release()
        }
    }
}
