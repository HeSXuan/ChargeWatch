package com.chargewatch.app.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64

/**
 * 接收电脑 ADB 桥接脚本发来的深度数据（Base64 JSON）。
 *
 * 只接受固定 action + token，写入 App 内部文件；不执行任何命令。
 */
class DeepBridgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DeepBridgeRepository.ACTION_DEEP_DATA) return
        val b64 = intent.getStringExtra(DeepBridgeRepository.EXTRA_B64) ?: return
        val token = intent.getStringExtra(DeepBridgeRepository.EXTRA_TOKEN)
        val json = try {
            val bytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            return
        }
        val repository = (context.applicationContext as? com.chargewatch.app.ChargeWatchApp)
            ?.container?.deepBridge
            ?: DeepBridgeRepository(context)
        repository.saveFromBridge(json, token)
    }
}
