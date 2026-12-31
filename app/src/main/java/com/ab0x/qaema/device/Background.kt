package com.ab0x.qaema.device

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.ab0x.qaema.MainActivity
import com.ab0x.qaema.QaemaApp
import com.ab0x.qaema.R
import com.ab0x.qaema.core.News
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/** Looks for changes about every 15 minutes while the app is closed, and sends changes that were made without a connection. */
class Check(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val e = (applicationContext as QaemaApp).engine; if (!e.store.shared || !e.store.internet) return Result.success()
        val tag = "check-$id"; e.hold(tag)
        try { repeat(80) { if (e.caughtUp()) return Result.success(); delay(500) } } finally { e.release(tag) }
        return if (runAttemptCount < 4) Result.retry() else Result.success()
    }
    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun plan(c: Context, s: Store) {
            val w = WorkManager.getInstance(c)
            if (s.shared && s.internet) w.enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Check>(15, TimeUnit.MINUTES).setConstraints(online).build()) else w.cancelUniqueWork("check")
        }
        fun soon(c: Context) { WorkManager.getInstance(c).enqueueUniqueWork("send", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<Check>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()) }
    }
}

object Notes {
    private const val NEWS = "news"; const val LIVE = "live"
    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(NEWS, c.getString(R.string.channel_news), NotificationManager.IMPORTANCE_DEFAULT))
        m.createNotificationChannel(NotificationChannel(LIVE, c.getString(R.string.channel_live), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
    }
    fun open(c: Context, list: String?): PendingIntent = PendingIntent.getActivity(c, list?.hashCode() ?: 0, Intent(c, MainActivity::class.java).setAction("open").putExtra("list", list).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** One notification per person and list. Later additions join the ones not yet looked at. */
    fun added(c: Context, news: List<News>, name: (String) -> String) {
        if (Access.tell.any { !c.has(it) }) return; val m = c.getSystemService(NotificationManager::class.java)
        for (n in news) {
            val tag = "${n.list} ${n.dev}"; val before = runCatching { m.activeNotifications.find { it.tag == tag }?.notification?.extras?.getStringArrayList("texts") }.getOrNull().orEmpty()
            val all = (before + n.texts).distinct(); val text = all.joinToString(c.getString(R.string.comma))
            val b = NotificationCompat.Builder(c, NEWS).setSmallIcon(R.drawable.ic_mark).setColor(0xFF2347D9.toInt()).setContentTitle(c.getString(R.string.added_to, name(n.dev), n.listName)).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setOnlyAlertOnce(false).setContentIntent(open(c, n.list))
            b.extras.putStringArrayList("texts", ArrayList(all.takeLast(60))); runCatching { m.notify(tag, 2, b.build()) }
        }
    }
    fun clear(c: Context) { val m = c.getSystemService(NotificationManager::class.java); runCatching { m.activeNotifications.filter { it.id == 2 }.forEach { m.cancel(it.tag, it.id) } } }
}

/** Optional: stays connected so that changes arrive within seconds while the app is closed. Shows a quiet notification, as Android requires. */
class KeepService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val e = (application as QaemaApp).engine
        val n: Notification = NotificationCompat.Builder(this, Notes.LIVE).setSmallIcon(R.drawable.ic_mark).setColor(0xFF2347D9.toInt()).setContentTitle(getString(R.string.live_title)).setOngoing(true).setSilent(true).setContentIntent(Notes.open(this, null)).build()
        val ok = runCatching { ServiceCompat.startForeground(this, 1, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0) }.isSuccess
        if (!ok || !e.store.instant || !e.store.shared) { stopSelf(); return START_NOT_STICKY }
        e.hold("service"); return START_STICKY
    }
    override fun onDestroy() { (application as QaemaApp).engine.release("service"); super.onDestroy() }
    companion object {
        fun follow(c: Context, e: Engine) { val i = Intent(c, KeepService::class.java); runCatching { if (e.store.instant && e.store.shared) ContextCompat.startForegroundService(c, i) else c.stopService(i) } }
    }
}

/** After a restart or an update of the app, goes back to staying connected if that was on. */
class Wake : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) { val e = (c.applicationContext as QaemaApp).engine; if (e.store.instant) KeepService.follow(c, e) } }
}
