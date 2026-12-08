package com.chargewatch.app.data

import android.os.Build

/**
 * 常见机型默认参数。
 *
 * 小米 15 Ultra 为 6000mAh 电池、90W 有线 / 80W 无线；默认容量与系统负载
 * 与通用 5000mAh 机型不同，直接影响 mAh 与充电器输出估算的准确度。
 */
object DeviceProfile {

    fun isXiaomi15Ultra(): Boolean {
        val model = (Build.MODEL ?: "").uppercase()
        val device = (Build.DEVICE ?: "").lowercase()
        val product = (Build.PRODUCT ?: "").lowercase()
        return device.contains("xuanyuan") ||
            product.contains("xuanyuan") ||
            model.contains("15 ULTRA") ||
            model.startsWith("25010") ||
            model.startsWith("25019")
    }

    fun isXiaomi(): Boolean =
        (Build.MANUFACTURER ?: "").lowercase().contains("xiaomi") || isXiaomi15Ultra()

    fun defaultBatteryCapacityMah(): Double {
        if (!isXiaomi15Ultra()) return 5000.0
        // 25019* 为海外/部分版本 5410mAh；国内 25010* 为 6000mAh。
        // 实际容量还会在 100% 时由电量计自动学习并覆盖。
        val model = (Build.MODEL ?: "").uppercase()
        return if (model.startsWith("25019")) 5410.0 else 6000.0
    }

    fun defaultSystemLoadW(): Double = if (isXiaomi15Ultra()) 2.0 else 1.5

    /** 页面展示用的机型提示。 */
    fun modelHint(): String = when {
        isXiaomi15Ultra() -> "小米 15 Ultra · 6000mAh · 已启用专属默认值"
        isXiaomi() -> "小米 / 红米机型"
        else -> "Android 设备"
    }

    fun deviceName(): String {
        val manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: ""
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: ""
        return listOf(manufacturer, model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Android 设备" }
    }
}
