package com.xingsen.rainmusic.ui.gesture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.sqrt

/**
 * 摇一摇检测。
 *
 * 加速度计**不需要任何权限**（既不是危险权限，也不在敏感权限清单里），
 * 所以可以常驻根节点而不给用户增加授权负担。
 *
 * 判定口径：三轴加速度换算成重力倍数 g，合成值超过 4.2g 视为一次摇动，
 * 1500ms 内只触发一次——摇一下的加速度曲线有多个峰，不去抖会连切七八首。
 *
 * 注册时机跟随 Lifecycle：STARTED 之后注册、STOP 时注销。
 * 否则应用退到后台仍在采样（耗电），且在后台摇手机也会切歌，属于意外行为。
 */
@Composable
fun ShakeDetector(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnShake by rememberUpdatedState(onShake)

    DisposableEffect(enabled, lifecycleOwner) {
        if (!enabled) return@DisposableEffect onDispose {}

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || accelerometer == null) {
            // 少数模拟器/平板没有加速度计：静默降级，不影响其他手势
            return@DisposableEffect onDispose {}
        }

        var lastShakeAt = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values[0] / SensorManager.GRAVITY_EARTH
                val gy = event.values[1] / SensorManager.GRAVITY_EARTH
                val gz = event.values[2] / SensorManager.GRAVITY_EARTH
                val g = sqrt(gx * gx + gy * gy + gz * gz)
                if (g < SHAKE_THRESHOLD_G) return

                val now = event.timestamp / 1_000_000L
                if (now - lastShakeAt < SHAKE_COOLDOWN_MS) return
                lastShakeAt = now
                currentOnShake()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> sensorManager.registerListener(
                    listener,
                    accelerometer,
                    SensorManager.SENSOR_DELAY_GAME
                )

                Lifecycle.Event.ON_STOP -> sensorManager.unregisterListener(listener)

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensorManager.unregisterListener(listener)
        }
    }
}

/**
 * 摇动判定阈值（重力倍数）。
 *
 * 静止时合成值恒为 1g；抬手看一眼、走路、放桌上能到 1.3–2.0g；
 * 3.2g 时"边走边晃手机"仍会误触发（用户第二次反馈"还需要更用力"）。
 * 4.2g 相当于手腕发力甩一下才够，日常持握几乎碰不到；
 * 常见手机加速度计量程 4–8g，4.2g 仍在可测范围内，不会因为削顶永远达不到。
 */
private const val SHAKE_THRESHOLD_G = 4.2f

/**
 * 两次切歌的最小间隔。
 *
 * 阈值抬到 4.2g 之后能穿过来的峰更少，但一次狠甩仍可能出现两次；
 * 1500ms 保证"一次甩动 = 一首"，代价是连续摇两下要等一秒半。
 */
private const val SHAKE_COOLDOWN_MS = 1500L
