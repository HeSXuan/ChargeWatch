package com.chargewatch.app.data

import com.chargewatch.app.core.model.SysfsNodeInfo
import com.chargewatch.app.core.model.SysfsSnapshot
import java.io.File
import kotlin.math.abs

/**
 * 无 root 的 sysfs 探测。
 *
 * Android 9 以后，普通应用读取 /sys/class/power_supply 通常会被 SELinux 拒绝；
 * 部分小米/红米机型与系统版本会放开部分节点。这里只读、只探测、绝不写入：
 * - 能读到充电器侧 voltage/current 时，用实测值显示充电器输出功率；
 * - 读不到时返回空值，界面改用电量计 + 系统负载估算，并明确标注“估算”。
 */
class SysfsProbe {

    private enum class Kind { VOLTAGE, CURRENT, CHARGE, TEMP, OTHER }

    private data class NodeSpec(val path: String, val label: String, val kind: Kind)

    private val specs: List<NodeSpec> = listOf(
        // 电池侧（最常可读）
        NodeSpec("/sys/class/power_supply/battery/voltage_now", "电池电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/battery/current_now", "电池电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/battery/charge_counter", "剩余电量计", Kind.CHARGE),
        NodeSpec("/sys/class/power_supply/battery/charge_full", "满电电量计", Kind.CHARGE),
        NodeSpec("/sys/class/power_supply/battery/charge_full_design", "设计容量", Kind.CHARGE),
        NodeSpec("/sys/class/power_supply/battery/temp", "电池温度节点", Kind.TEMP),
        NodeSpec("/sys/class/power_supply/battery/input_current_now", "电池输入电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/battery/constant_charge_current", "恒流充电电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/battery/current_avg", "电池平均电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/battery/cycle_count", "循环次数", Kind.OTHER),
        NodeSpec("/sys/class/power_supply/battery/health", "电池健康节点", Kind.OTHER),
        // USB / 充电器输入侧（可读时价值最高）
        NodeSpec("/sys/class/power_supply/usb/voltage_now", "USB 输入电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/usb/current_now", "USB 电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/input_current_now", "USB 输入电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/voltage_max", "USB 协商电压上限", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/usb/current_max", "USB 协商电流上限", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/input_current_limit", "USB 输入限流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/pd_voltage", "PD 电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/usb/pd_current", "PD 电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/typec_voltage", "Type-C 电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/usb/typec_current", "Type-C 电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/usb/online", "USB 在线状态", Kind.OTHER),
        NodeSpec("/sys/class/power_supply/main/voltage_now", "主通路电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/main/current_now", "主通路电流", Kind.CURRENT),
        // 其他充电通路
        NodeSpec("/sys/class/power_supply/charger/voltage_now", "充电器电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/charger/current_now", "充电器电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/pc_port/voltage_now", "PC 口电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/pc_port/current_now", "PC 口电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/wireless/voltage_now", "无线充电电压", Kind.VOLTAGE),
        NodeSpec("/sys/class/power_supply/wireless/current_now", "无线充电电流", Kind.CURRENT),
        NodeSpec("/sys/class/power_supply/wireless/input_current_now", "无线输入电流", Kind.CURRENT),
    )

    @Volatile
    private var cached: SysfsSnapshot? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    private val cacheTtlMs = 15_000L

    fun probe(force: Boolean = false): SysfsSnapshot {
        val now = System.currentTimeMillis()
        val snapshot = cached
        if (!force && snapshot != null && now - cachedAtMs in 0 until cacheTtlMs) {
            return snapshot
        }
        val fresh = doProbe(now)
        cached = fresh
        cachedAtMs = now
        return fresh
    }

    fun peek(): SysfsSnapshot? = cached

    private fun doProbe(now: Long): SysfsSnapshot {
        val nodes = ArrayList<SysfsNodeInfo>(specs.size)
        val values = HashMap<String, Double>()
        specs.forEach { spec ->
            val file = File(spec.path)
            val exists = try {
                file.exists()
            } catch (_: Exception) {
                false
            }
            val raw = try {
                if (exists) file.readText().trim().take(48) else null
            } catch (_: Exception) {
                null
            }
            val parsedRaw = raw?.toDoubleOrNull()
            val converted = parsedRaw?.let { convert(it, spec.kind) }
            if (raw != null && converted != null) values[spec.path] = converted
            val unit = when (spec.kind) {
                Kind.VOLTAGE -> "V"
                Kind.CURRENT -> "A"
                Kind.CHARGE -> "mAh"
                Kind.TEMP -> "°C"
                Kind.OTHER -> ""
            }
            val error = when {
                !exists -> "节点不存在"
                raw == null -> "权限不足（未 root）"
                parsedRaw == null -> "非数值"
                converted == null -> "数值超出合理范围"
                else -> null
            }
            nodes += SysfsNodeInfo(
                path = spec.path,
                label = spec.label,
                rawValue = raw,
                parsedValue = converted,
                unit = unit,
                readable = raw != null,
                error = error,
            )
        }

        val chargerVoltage = firstValue(
            values,
            "/sys/class/power_supply/usb/voltage_now",
            "/sys/class/power_supply/usb/pd_voltage",
            "/sys/class/power_supply/usb/typec_voltage",
            "/sys/class/power_supply/charger/voltage_now",
            "/sys/class/power_supply/pc_port/voltage_now",
            "/sys/class/power_supply/wireless/voltage_now",
        )
        val chargerCurrent = firstValue(
            values,
            "/sys/class/power_supply/usb/input_current_now",
            "/sys/class/power_supply/usb/current_now",
            "/sys/class/power_supply/usb/pd_current",
            "/sys/class/power_supply/usb/typec_current",
            "/sys/class/power_supply/charger/current_now",
            "/sys/class/power_supply/pc_port/current_now",
            "/sys/class/power_supply/wireless/input_current_now",
            "/sys/class/power_supply/wireless/current_now",
        )
        return SysfsSnapshot(
            chargerVoltageV = chargerVoltage,
            chargerCurrentA = chargerCurrent,
            batteryVoltageV = firstValue(
                values,
                "/sys/class/power_supply/battery/voltage_now",
            ),
            batteryCurrentA = firstValue(
                values,
                "/sys/class/power_supply/battery/current_now",
            ),
            nodes = nodes,
            probedAtMs = now,
        )
    }

    private fun firstValue(map: Map<String, Double>, vararg paths: String): Double? {
        for (path in paths) {
            map[path]?.let { if (it.isFinite()) return it }
        }
        return null
    }

    private fun convert(raw: Double, kind: Kind): Double? {
        if (!raw.isFinite()) return null
        val value = when (kind) {
            Kind.VOLTAGE -> when {
                abs(raw) > 100_000.0 -> raw / 1_000_000.0
                abs(raw) > 1_000.0 -> raw / 1_000.0
                else -> raw
            }
            Kind.CURRENT -> when {
                abs(raw) > 100_000.0 -> raw / 1_000_000.0
                abs(raw) > 100.0 -> raw / 1_000.0
                else -> raw
            }
            Kind.CHARGE -> when {
                abs(raw) > 100_000.0 -> raw / 1_000.0
                else -> raw
            }
            Kind.TEMP -> if (abs(raw) > 200.0) raw / 10.0 else raw
            Kind.OTHER -> raw
        }
        if (!value.isFinite() || value < -1000.0 || value > 1_000_000.0) return null
        if (kind == Kind.VOLTAGE && (value < 0.0 || value > 60.0)) return null
        if (kind == Kind.CURRENT && abs(value) > 30.0) return null
        if (kind == Kind.TEMP && (value < -30.0 || value > 120.0)) return null
        return value
    }
}
