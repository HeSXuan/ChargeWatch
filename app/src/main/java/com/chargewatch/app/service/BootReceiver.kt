package com.chargewatch.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chargewatch.app.ChargeWatchApp

/** 开机 / 应用更新后恢复后台监测（受设置开关控制）。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext as? ChargeWatchApp ?: return
        val settings = app.container.settings.current
        if (settings.autoStartOnBoot && settings.serviceEnabled) {
            ChargeMonitorService.start(context)
        }
    }
}
