package com.chargewatch.app.data

import android.content.Context
import android.content.SharedPreferences
import com.chargewatch.app.core.model.ThemeMode
import com.chargewatch.app.core.power.PowerMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val targetLevel: Int = 95,
    val sampleIntervalSec: Int = 5,
    val tempThresholdC: Double = 40.0,
    val savePartialSessions: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val systemLoadW: Double = PowerMath.DEFAULT_SYSTEM_LOAD_W,
    val batteryCapacityMah: Double = PowerMath.DEFAULT_BATTERY_CAPACITY_MAH,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sysfsEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = true,
    val keepScreenOn: Boolean = false,
    val autoDischargeRecord: Boolean = true,
    val dischargeSampleIntervalSec: Int = 60,
    val autoLearnSystemLoad: Boolean = true,
    val autoLearnCapacity: Boolean = true,
    val learnedCapacityMah: Double = 0.0,
    val setupDone: Boolean = false,
    val serviceEnabled: Boolean = true,
) {
    /** 充满时学到的实际容量优先；未学习时使用标称容量。 */
    val effectiveCapacityMah: Double
        get() = if (learnedCapacityMah in 500.0..30000.0) learnedCapacityMah else batteryCapacityMah
}

/** SharedPreferences 封装，所有页面通过 StateFlow 观察设置变化。 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("chargewatch_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_settings.value).normalized()
        save(next)
        _settings.value = next
    }

    fun setTargetLevel(level: Int) = update { it.copy(targetLevel = level) }
    fun setSampleInterval(sec: Int) = update { it.copy(sampleIntervalSec = sec) }
    fun setTempThreshold(c: Double) = update { it.copy(tempThresholdC = c) }
    fun setSavePartial(v: Boolean) = update { it.copy(savePartialSessions = v) }
    fun setNotifications(v: Boolean) = update { it.copy(notificationsEnabled = v) }
    fun setNotificationsEnabled(v: Boolean) = setNotifications(v)
    fun setSystemLoad(w: Double) = update { it.copy(systemLoadW = w) }
    fun setBatteryCapacity(mah: Double) {
        prefs.edit().putBoolean(KEY_CAPACITY_USER_SET, true).apply()
        update { it.copy(batteryCapacityMah = mah) }
    }
    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setSysfsEnabled(v: Boolean) = update { it.copy(sysfsEnabled = v) }
    fun setAutoStartOnBoot(v: Boolean) = update { it.copy(autoStartOnBoot = v) }
    fun setKeepScreenOn(v: Boolean) = update { it.copy(keepScreenOn = v) }
    fun setAutoDischargeRecord(v: Boolean) = update { it.copy(autoDischargeRecord = v) }
    fun setDischargeSampleInterval(sec: Int) = update { it.copy(dischargeSampleIntervalSec = sec) }
    fun setAutoLearnSystemLoad(v: Boolean) = update { it.copy(autoLearnSystemLoad = v) }
    fun setAutoLearnCapacity(v: Boolean) = update { it.copy(autoLearnCapacity = v) }
    fun resetLearnedCapacity() = update { it.copy(learnedCapacityMah = 0.0) }

    /** 满电时根据电量计学习实际容量；用 EWMA 平滑，避免单次跳变。 */
    fun learnCapacity(fullCapacityMah: Double) {
        if (!current.autoLearnCapacity) return
        if (!fullCapacityMah.isFinite() || fullCapacityMah !in 500.0..30000.0) return
        val previous = current.learnedCapacityMah
        val next = if (previous in 500.0..30000.0) {
            previous * 0.7 + fullCapacityMah * 0.3
        } else {
            fullCapacityMah
        }
        if (previous <= 0.0 || kotlin.math.abs(next - previous) > previous * 0.005) {
            update { it.copy(learnedCapacityMah = next) }
        }
    }

    fun markSetupDone() = update { it.copy(setupDone = true) }
    fun setServiceEnabled(v: Boolean) = update { it.copy(serviceEnabled = v) }

    private fun load(): AppSettings {
        // 小米 15 Ultra 是 6000mAh 电池；不同机型使用不同默认值可减少估算误差
        val defaults = AppSettings(
            batteryCapacityMah = DeviceProfile.defaultBatteryCapacityMah(),
            systemLoadW = DeviceProfile.defaultSystemLoadW(),
        )
        val savedCapacity = prefs.getFloat(KEY_CAPACITY, defaults.batteryCapacityMah.toFloat()).toDouble()
        val capacityUserSet = prefs.getBoolean(KEY_CAPACITY_USER_SET, false)
        // 老版本默认 5000mAh，升级到 15U 机型配置时自动迁移；用户手动改过则不动
        val initialCapacity = if (!capacityUserSet &&
            DeviceProfile.isXiaomi15Ultra() &&
            kotlin.math.abs(savedCapacity - 5000.0) < 1.0
        ) {
            defaults.batteryCapacityMah
        } else {
            savedCapacity
        }
        return AppSettings(
            targetLevel = prefs.getInt(KEY_TARGET, defaults.targetLevel),
            sampleIntervalSec = prefs.getInt(KEY_INTERVAL, defaults.sampleIntervalSec),
            tempThresholdC = prefs.getFloat(KEY_TEMP, defaults.tempThresholdC.toFloat()).toDouble(),
            savePartialSessions = prefs.getBoolean(KEY_SAVE_PARTIAL, defaults.savePartialSessions),
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFY, defaults.notificationsEnabled),
            systemLoadW = prefs.getFloat(KEY_SYSTEM_LOAD, defaults.systemLoadW.toFloat()).toDouble(),
            batteryCapacityMah = initialCapacity,
            themeMode = runCatching {
                ThemeMode.valueOf(prefs.getString(KEY_THEME, defaults.themeMode.name)!!)
            }.getOrDefault(defaults.themeMode),
            sysfsEnabled = prefs.getBoolean(KEY_SYSFS, defaults.sysfsEnabled),
            autoStartOnBoot = prefs.getBoolean(KEY_BOOT, defaults.autoStartOnBoot),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN, defaults.keepScreenOn),
            autoDischargeRecord = prefs.getBoolean(KEY_AUTO_DISCHARGE, defaults.autoDischargeRecord),
            dischargeSampleIntervalSec = prefs.getInt(KEY_DISCHARGE_INTERVAL, defaults.dischargeSampleIntervalSec),
            autoLearnSystemLoad = prefs.getBoolean(KEY_AUTO_LEARN_LOAD, defaults.autoLearnSystemLoad),
            autoLearnCapacity = prefs.getBoolean(KEY_AUTO_LEARN_CAPACITY, defaults.autoLearnCapacity),
            learnedCapacityMah = prefs.getFloat(KEY_LEARNED_CAPACITY, 0f).toDouble(),
            setupDone = prefs.getBoolean(KEY_SETUP_DONE, defaults.setupDone),
            serviceEnabled = prefs.getBoolean(KEY_SERVICE_ENABLED, defaults.serviceEnabled),
        ).normalized()
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putInt(KEY_TARGET, s.targetLevel)
            .putInt(KEY_INTERVAL, s.sampleIntervalSec)
            .putFloat(KEY_TEMP, s.tempThresholdC.toFloat())
            .putBoolean(KEY_SAVE_PARTIAL, s.savePartialSessions)
            .putBoolean(KEY_NOTIFY, s.notificationsEnabled)
            .putFloat(KEY_SYSTEM_LOAD, s.systemLoadW.toFloat())
            .putFloat(KEY_CAPACITY, s.batteryCapacityMah.toFloat())
            .putString(KEY_THEME, s.themeMode.name)
            .putBoolean(KEY_SYSFS, s.sysfsEnabled)
            .putBoolean(KEY_BOOT, s.autoStartOnBoot)
            .putBoolean(KEY_KEEP_SCREEN, s.keepScreenOn)
            .putBoolean(KEY_AUTO_DISCHARGE, s.autoDischargeRecord)
            .putInt(KEY_DISCHARGE_INTERVAL, s.dischargeSampleIntervalSec)
            .putBoolean(KEY_AUTO_LEARN_LOAD, s.autoLearnSystemLoad)
            .putBoolean(KEY_AUTO_LEARN_CAPACITY, s.autoLearnCapacity)
            .putFloat(KEY_LEARNED_CAPACITY, s.learnedCapacityMah.toFloat())
            .putBoolean(KEY_SETUP_DONE, s.setupDone)
            .putBoolean(KEY_SERVICE_ENABLED, s.serviceEnabled)
            .apply()
    }

    private fun AppSettings.normalized(): AppSettings = copy(
        targetLevel = targetLevel.coerceIn(50, 100),
        sampleIntervalSec = sampleIntervalSec.coerceIn(2, 60),
        tempThresholdC = tempThresholdC.coerceIn(30.0, 55.0),
        systemLoadW = systemLoadW.coerceIn(0.0, 20.0),
        batteryCapacityMah = batteryCapacityMah.coerceIn(500.0, 30000.0),
        dischargeSampleIntervalSec = dischargeSampleIntervalSec.coerceIn(15, 300),
        learnedCapacityMah = if (learnedCapacityMah in 500.0..30000.0) learnedCapacityMah else 0.0,
    )

    private companion object {
        const val KEY_TARGET = "target_level"
        const val KEY_INTERVAL = "sample_interval"
        const val KEY_TEMP = "temp_threshold"
        const val KEY_SAVE_PARTIAL = "save_partial"
        const val KEY_NOTIFY = "notifications"
        const val KEY_SYSTEM_LOAD = "system_load"
        const val KEY_CAPACITY = "battery_capacity"
        const val KEY_CAPACITY_USER_SET = "battery_capacity_user_set"
        const val KEY_THEME = "theme_mode"
        const val KEY_SYSFS = "sysfs_enabled"
        const val KEY_BOOT = "auto_start_boot"
        const val KEY_KEEP_SCREEN = "keep_screen_on"
        const val KEY_AUTO_DISCHARGE = "auto_discharge_record"
        const val KEY_DISCHARGE_INTERVAL = "discharge_sample_interval"
        const val KEY_AUTO_LEARN_LOAD = "auto_learn_system_load"
        const val KEY_AUTO_LEARN_CAPACITY = "auto_learn_capacity"
        const val KEY_LEARNED_CAPACITY = "learned_capacity_mah"
        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_SERVICE_ENABLED = "service_enabled"
    }
}
