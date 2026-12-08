package com.chargewatch.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.chargewatch.app.ChargeWatchApp
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.data.DischargeRecorder
import com.chargewatch.app.data.SessionEvents
import com.chargewatch.app.data.SessionRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 前台监测服务：
 * - 每秒读取一次电池数据（未充电时降为 5 秒）；
 * - 驱动 SessionRecorder 记录会话、在 95% 时生成报告；
 * - 更新常驻通知；充电时持有 PARTIAL_WAKE_LOCK，保证熄屏采样连续。
 */
class ChargeMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private lateinit var container: AppContainer
    private lateinit var recorder: SessionRecorder
    private lateinit var dischargeRecorder: DischargeRecorder

    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotificationAt = 0L
    private var lastTempAlertAt = 0L
    private var lastSnapshot: BatterySnapshot? = null
    private var pendingDischargeAction: String? = null
    private var lastCapacityLearnAt = 0L

    override fun onCreate() {
        super.onCreate()
        container = (application as ChargeWatchApp).container
        container.notifications.createChannels()
        recorder = SessionRecorder(
            settingsStore = container.settings,
            store = container.store,
            repository = container.repository,
            live = container.live,
        ).apply {
            events = object : SessionEvents {
                override fun onTargetReached(session: ChargingSession) {
                    if (container.settings.current.notificationsEnabled) {
                        container.notifications.notifyReport(session)
                    }
                    updateNotification(force = true)
                }

                override fun onSessionFinished(session: ChargingSession) {
                    updateNotification(force = true)
                }
            }
        }
        dischargeRecorder = DischargeRecorder(
            settingsStore = container.settings,
            store = container.dischargeStore,
            repository = container.dischargeRepository,
            live = container.live,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        startAsForeground()
        container.live.setServiceRunning(true)
        when (intent?.action) {
            ACTION_FINISH_DISCHARGE, ACTION_START_DISCHARGE -> {
                // 等第一次采样后再执行：服务可能刚从后台启动，尚无 lastSnapshot
                pendingDischargeAction = intent.action
                if (loopJob?.isActive != true) {
                    loopJob = scope.launch { runLoop() }
                }
                return START_STICKY
            }
        }
        if (loopJob?.isActive != true) {
            loopJob = scope.launch { runLoop() }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loopJob?.cancel()
        runCatching { recorder.finishOnServiceStop() }
        runCatching { dischargeRecorder.finishOnServiceStop() }
        releaseWakeLock()
        container.live.setServiceRunning(false)
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runLoop() {
        val first = readSnapshot()
        if (first != null) {
            lastSnapshot = first
            container.live.pushSnapshot(first)
            runCatching { recorder.restore(first) }
            runCatching { dischargeRecorder.restore(first) }
            processPendingDischargeAction()
            updateWakeLock(first)
            updateNotification(force = true)
            checkTemperature(first)
            learnCapacityIfFull(first)
        }
        while (currentCoroutineContext().isActive) {
            val previous = lastSnapshot
            // 充电时 1 秒刷新；放电时 10 秒一次，降低长期使用记录的电量消耗
            val interval = if (previous?.isPlugged == true) 1_000L else 10_000L
            delay(interval)
            val snapshot = readSnapshot() ?: continue
            lastSnapshot = snapshot
            container.live.pushSnapshot(snapshot)
            runCatching { recorder.onSnapshot(snapshot) }
            runCatching { dischargeRecorder.onSnapshot(snapshot) }
            processPendingDischargeAction()
            updateWakeLock(snapshot)
            updateNotification(force = false)
            checkTemperature(snapshot)
            learnCapacityIfFull(snapshot)
        }
    }

    private fun readSnapshot(): BatterySnapshot? =
        runCatching { container.batteryReader.read() }.getOrNull()

    private fun processPendingDischargeAction() {
        val action = pendingDischargeAction ?: return
        pendingDischargeAction = null
        when (action) {
            ACTION_FINISH_DISCHARGE -> dischargeRecorder.finishManually()
            ACTION_START_DISCHARGE -> dischargeRecorder.startManually()
        }
        updateNotification(force = true)
    }

    private fun startAsForeground() {
        val notification = container.notifications.buildOngoing(
            snapshot = null,
            session = null,
            dischargeSession = null,
            settings = container.settings.current,
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    ONGOING_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(ONGOING_ID, notification)
            }
        } catch (_: Exception) {
            // 极少数系统会拒绝特殊用途前台服务，退化为普通前台服务
            runCatching { startForeground(ONGOING_ID, notification) }
        }
    }

    private fun updateNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationAt < 5_000L) return
        lastNotificationAt = now
        val snapshot = lastSnapshot ?: container.live.state.value.snapshot
        val notification = container.notifications.buildOngoing(
            snapshot = snapshot,
            session = recorder.activeSession(),
            dischargeSession = dischargeRecorder.activeSession(),
            settings = container.settings.current,
        )
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.notify(ONGOING_ID, notification)
        }
    }

    private fun updateWakeLock(snapshot: BatterySnapshot) {
        if (snapshot.isPlugged) {
            if (wakeLock?.isHeld != true) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "ChargeWatch::ChargingMonitor",
                ).apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    /**
     * 100% 时用电量计反向学习实际满电容量。
     * 小米 15 Ultra 标称 6000mAh，但系统电量计/电池健康可能只有 5280~5380mAh，
     * 以实际满电值估算 mAh 与 ETA 会明显更准。
     */
    private fun learnCapacityIfFull(snapshot: BatterySnapshot) {
        if (!container.settings.current.autoLearnCapacity) return
        if (snapshot.level < 100) return
        val counter = snapshot.chargeCounterUAh ?: return
        val now = System.currentTimeMillis()
        if (now - lastCapacityLearnAt < 6 * 60 * 60_000L) return
        val mah = counter / 1000.0
        if (mah in 500.0..30000.0) {
            container.settings.learnCapacity(mah)
            lastCapacityLearnAt = now
        }
    }

    private fun checkTemperature(snapshot: BatterySnapshot) {        if (!snapshot.isPlugged || snapshot.tempC <= 0.0) return
        val threshold = container.settings.current.tempThresholdC
        if (snapshot.tempC < threshold - 1.0) {
            lastTempAlertAt = 0L
            return
        }
        if (snapshot.tempC >= threshold && container.settings.current.notificationsEnabled) {
            val now = System.currentTimeMillis()
            if (now - lastTempAlertAt >= 10 * 60_000L) {
                lastTempAlertAt = now
                container.notifications.notifyTemperature(snapshot.tempC, threshold)
            }
        }
    }

    private fun stopMonitoring() {
        container.settings.setServiceEnabled(false)
        runCatching { recorder.finishOnServiceStop() }
        runCatching { dischargeRecorder.finishOnServiceStop() }
        container.live.setServiceRunning(false)
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_STOP = "com.chargewatch.app.action.STOP_MONITOR"
        const val ACTION_FINISH_DISCHARGE = "com.chargewatch.app.action.FINISH_DISCHARGE"
        const val ACTION_START_DISCHARGE = "com.chargewatch.app.action.START_DISCHARGE"
        private const val ONGOING_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, ChargeMonitorService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                runCatching { context.startService(intent) }
            }
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, ChargeMonitorService::class.java).apply { this.action = action }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ChargeMonitorService::class.java))
            }
        }

        fun buildStopIntent(context: Context): Intent =
            Intent(context, ChargeMonitorService::class.java).apply { action = ACTION_STOP }
    }
}
