package cn.neeto.stockpot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * AI 跑着的时候挂一个前台服务。
 *
 * 不是为了「常驻」，是为了**别被系统冻住**：应用退到后台变成 cached 进程之后，
 * Android 会把它冻起来——正在读的那条流不会断，但也没人推进，等回来时全超时，
 * 看起来就是「一进后台对话就挂了」。前台服务能让这段时间里进程照常跑。
 *
 * 只在一次问答期间存在：开始跑就起，跑完就停。通知也是一句话，不点、不响。
 */
class AiRunService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFY_ID, buildNotification())
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager?.getNotificationChannel(CHANNEL) == null) {
                manager?.createNotificationChannel(
                    NotificationChannel(CHANNEL, "AI 正在查账", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "AI 回答问题时挂的一个安静通知，跑完就消失"
                        setShowBadge(false)
                    },
                )
            }
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("AI 正在查账")
            .setContentText("正在翻账本或上网查，跑完就停")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setPriority(Notification.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL = "ai_run"
        private const val NOTIFY_ID = 4321

        /** 开跑时叫它。已经在跑就再叫一次也没关系 */
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, AiRunService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, AiRunService::class.java)) }
        }
    }
}
