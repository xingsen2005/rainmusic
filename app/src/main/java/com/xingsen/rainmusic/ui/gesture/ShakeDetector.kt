package com.xingsen.rainmusic.ui.gesture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import kotlin.math.sqrt

/**
 * 摇一摇检测。
 *
 * 加速度计**不需要任何权限**（既不是危险权限，也不在敏感权限清单里），
 * 所以可以常驻根节点而不给用户增加授权负担。
 *
 * ## 判定量：线性加速度，不是总加速度
 *
 * 加速度计读到的值里**含重力**：静止不动时合成值恒为 1g。
 * 早先这里判的是"合成值 > 阈值"，于是有两条毛病：
 *
 * 1. **重力白送 1g**：沿重力方向甩（上下甩）时，合成值 = 1 + 力度，
 *    同样的力度比横甩更容易过线——判定口径随手机怎么拿而变；
 * 2. 阈值写的是"合成值"，读的人却以为它是"晃动的力度"。
 *
 * 现在判的是**线性加速度幅值**（把重力减掉之后的晃动本身）：
 * `|a − g|`。它就是"晃动本身有多大力"，与姿态无关——
 * 竖着拿、横着拿、放在桌上晃，需要的力是同一个数。
 *
 * ## 重力怎么减
 *
 * 用一条**慢速低通**估重力：α = 0.95（采样 50Hz 时约 0.4Hz 截止），
 * 只跟缓慢的姿态变化（转手腕、把手机从桌上拿起来），不跟晃动本身。
 * α 不能再大（大就更快、更容易把晃动当成重力减掉，力度会被低估）；
 * 也不能再小（小就跟不住姿态，转个手机就把"力度"算虚了）。
 * 首帧直接拿采样值当重力初值，避免启动那一秒的收敛过程里判错。
 *
 * ## 力度门槛
 *
 * 线性加速度 5.0g —— 比旧口径（合成值 4.2g ≈ 横甩 4.06g / 竖甩 3.2g）
 * 明显更费力：横甩要从约 4.1g 提到 5.0g，竖甩从约 3.2g 提到 5.0g。
 * 手机加速度计量程普遍是 ±2g ~ ±16g，5.0g 仍在可测范围内；
 * 真正兜底的是 [SHAKE_MAX_RANGE_RATIO]：量程小的机器上按量程自动下调，
 * 不会出现"永远触发不了"的情况。
 *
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

        // 量程兜底：阈值不能超过量程的 90%，否则这台机器永远达不到
        val maxRangeG = accelerometer.maximumRange / SensorManager.GRAVITY_EARTH
        val thresholdG = minOf(SHAKE_THRESHOLD_G, maxRangeG * SHAKE_MAX_RANGE_RATIO)

        var lastShakeAt = 0L
        val listener = object : SensorEventListener {
            // 重力估计（低通结果）：三轴，单位是 g
            private val gravity = FloatArray(3)
            private var gravityReady = false

            // 力度峰值统计：每 [SHAKE_REPORT_MS] 报一次窗口内的峰值，
            // 用来按真机数据继续调门槛（没触发的那一下也能看到差多少）
            private var windowPeak = 0f
            private var lastReportAt = 0L

            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values[0] / SensorManager.GRAVITY_EARTH
                val gy = event.values[1] / SensorManager.GRAVITY_EARTH
                val gz = event.values[2] / SensorManager.GRAVITY_EARTH

                // 低通估重力：首帧直接用采样值当初值
                if (!gravityReady) {
                    gravity[0] = gx
                    gravity[1] = gy
                    gravity[2] = gz
                    gravityReady = true
                } else {
                    gravity[0] += GRAVITY_FILTER_ALPHA * (gx - gravity[0])
                    gravity[1] += GRAVITY_FILTER_ALPHA * (gy - gravity[1])
                    gravity[2] += GRAVITY_FILTER_ALPHA * (gz - gravity[2])
                }

                // 线性加速度幅值 = 晃动本身的力度（与姿态无关）
                val lx = gx - gravity[0]
                val ly = gy - gravity[1]
                val lz = gz - gravity[2]
                val shake = sqrt(lx * lx + ly * ly + lz * lz)

                val now = event.timestamp / 1_000_000L

                // 窗口峰值统计（先算，再判触发——没触发的那一下也要看得见）
                if (shake > windowPeak) windowPeak = shake
                if (now - lastReportAt >= SHAKE_REPORT_MS) {
                    // 固定 Locale.US：德语等地区的默认小数点是逗号，日志解析会串
                    Log.d(
                        TAG,
                        "shake peak=${String.format(Locale.US, "%.2f", windowPeak)}g " +
                            "threshold=${String.format(Locale.US, "%.2f", thresholdG)}g"
                    )
                    windowPeak = 0f
                    lastReportAt = now
                }

                if (shake < thresholdG) return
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

private const val TAG = "RainMusicShake"

/**
 * 晃动判定阈值（**线性加速度**，重力倍数）。
 *
 * 静止时线性加速度恒为 0；抬手看一眼、走路、放桌上约 0.3–1.0g；
 * 手腕发力甩一下 3–4g；真·用力甩 5g 以上。
 * 5.0g 是"得认真甩一下"的量级：日常持握、走路时随手晃都碰不到。
 */
private const val SHAKE_THRESHOLD_G = 5.0f

/**
 * 量程兜底比例：阈值最高取量程的 90%。
 *
 * 加速度计量程小（只有 ±2g）的机器上，5.0g 永远达不到 → 手势直接失效；
 * 按量程下调能保证"至少还能用"，宁可灵敏度差一点。
 */
private const val SHAKE_MAX_RANGE_RATIO = 0.9f

/**
 * 重力低通系数（0~1，越大越跟得快）。
 *
 * 采样 50Hz（SENSOR_DELAY_GAME）时，α = 0.95 约等于 0.4Hz 截止：
 * 只跟缓慢的姿态变化，不跟晃动本身。
 */
private const val GRAVITY_FILTER_ALPHA = 0.95f

/**
 * 两次切歌的最小间隔。
 *
 * 阈值抬高之后能穿过来的峰更少，但一次狠甩仍可能出现两次；
 * 1500ms 保证"一次甩动 = 一首"，代价是连续摇两下要等一秒半。
 */
private const val SHAKE_COOLDOWN_MS = 1500L

/** 力度峰值的上报间隔（毫秒）：只进 logcat，用来按真机数据调门槛 */
private const val SHAKE_REPORT_MS = 1500L
