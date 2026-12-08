package com.chargewatch.app.data

import android.content.Context
import com.chargewatch.app.service.ChargeMonitorService

/** 应用级依赖容器（单进程、轻量，不引入 DI 框架）。 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val settings = SettingsStore(appContext)
    val sysfsProbe = SysfsProbe()
    val batteryReader = BatteryReader(appContext, settings, sysfsProbe)
    val live = LiveTelemetryStore()
    val store = SessionStore(appContext)
    val repository = SessionRepository(store)
    val dischargeStore = DischargeStore(appContext)
    val dischargeRepository = DischargeRepository(dischargeStore)
    val deepBridge = DeepBridgeRepository(appContext)
    val usageStats = UsageStatsReader(appContext)
    val notifications = NotificationHelper(appContext)
    val exporter = ExportManager(appContext, store, dischargeStore)

    fun startMonitoring() {
        settings.setServiceEnabled(true)
        ChargeMonitorService.start(appContext)
    }

    fun stopMonitoring() {
        settings.setServiceEnabled(false)
        ChargeMonitorService.stop(appContext)
    }

    fun finishDischargeRecord() {
        ChargeMonitorService.sendAction(appContext, ChargeMonitorService.ACTION_FINISH_DISCHARGE)
    }

    fun startDischargeRecord() {
        ChargeMonitorService.sendAction(appContext, ChargeMonitorService.ACTION_START_DISCHARGE)
    }
}
