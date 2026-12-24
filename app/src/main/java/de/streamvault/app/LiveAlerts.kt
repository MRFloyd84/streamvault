package de.streamvault.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.work.*
import java.util.concurrent.TimeUnit

object LiveAlerts {
    private const val work="gronkh-live"
    const val channel="gronkh-live"
    fun prefs(c:Context)=c.getSharedPreferences("liveAlerts",Context.MODE_PRIVATE)
    fun menu(a:Activity) {
        val p=prefs(a); val enabled=p.getBoolean("enabled",false)
        val mgr=a.getSystemService(NotificationManager::class.java)
        val state=if(!enabled) "Aus" else if(mgr.areNotificationsEnabled()) "Aktiv" else "Aktiv, Systembenachrichtigungen blockiert"
        AlertDialog.Builder(a).setTitle("Gronkh live • $state")
            .setMessage("Prüft Gronkhs Live-Status über die offizielle Twitch-API, ungefähr alle 15 Minuten oder später. Internet und ein verbundenes Twitch-Konto sind erforderlich. Android kann Prüfungen verschieben.")
            .setPositiveButton(if(enabled) "Deaktivieren" else "Aktivieren") { _,_ ->
                if(enabled) {
                    p.edit().putBoolean("enabled",false).apply()
                    WorkManager.getInstance(a).cancelUniqueWork(work); mgr.cancel(723)
                } else {
                    if(!TwitchApi(a).connected()) { Toast.makeText(a,"Bitte zuerst mit Twitch verbinden.",Toast.LENGTH_LONG).show(); return@setPositiveButton }
                    mgr.createNotificationChannel(NotificationChannel(channel,"Gronkh live",NotificationManager.IMPORTANCE_DEFAULT))
                    if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                        a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),731)
                    p.edit().putBoolean("enabled",true).apply()
                    val req=PeriodicWorkRequest.Builder(LiveAlertWorker::class.java,15,TimeUnit.MINUTES)
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
                    WorkManager.getInstance(a).enqueueUniquePeriodicWork(work,ExistingPeriodicWorkPolicy.KEEP,req)
                    Toast.makeText(a,"Live-Prüfung eingerichtet",Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("Schließen",null).show()
    }
}

class LiveAlertWorker(context:Context,params:WorkerParameters):Worker(context,params) {
    override fun doWork():Result {
        val c=applicationContext
        val p=LiveAlerts.prefs(c)
        if(!p.getBoolean("enabled",false)) return Result.success()
        val manager=c.getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled()) return Result.success()
        val api=TwitchApi(c)
        if(!api.connected()) return Result.success()
        return try {
            val (stream,id)=api.liveChannel("gronkh") ?: return Result.success()
            if(id.isBlank() || id==p.getString("lastStream","")) return Result.success()
            if(!p.getBoolean("enabled",false)) return Result.success()
            manager.createNotificationChannel(NotificationChannel(LiveAlerts.channel,"Gronkh live",NotificationManager.IMPORTANCE_DEFAULT))
            val intent=Intent(c,TwitchPlayerActivity::class.java).putExtra("channel","gronkh")
            val pending=PendingIntent.getActivity(c,723,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n=Notification.Builder(c,LiveAlerts.channel).setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Gronkh ist live").setContentText(listOf(stream.game,stream.title).filter { it.isNotBlank() }.joinToString(" • "))
                .setStyle(Notification.BigTextStyle().bigText(stream.title)).setContentIntent(pending).setAutoCancel(true).build()
            manager.notify(723,n)
            p.edit().putString("lastStream",id).apply()
            Result.success()
        } catch(e:TwitchAuthRequired) { Result.success() } catch(e:Exception) {
            if(runAttemptCount<2) Result.retry() else Result.success()
        }
    }
}
