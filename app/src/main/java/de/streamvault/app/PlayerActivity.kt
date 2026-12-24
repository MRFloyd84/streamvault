package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.util.Rational
import android.view.View
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.view.WindowManager
import android.widget.*
import androidx.media3.common.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.Executors

@UnstableApi
class PlayerActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private var player: ExoPlayer?=null
    private lateinit var view: PlayerView
    private lateinit var status: TextView
    private lateinit var id: String
    private lateinit var top:LinearLayout
    private lateinit var controls:HorizontalScrollView
    private lateinit var video:Video
    private val library by lazy { Library(this) }
    private val watch by lazy { WatchTools(this) }
    private lateinit var diagnostics:TextView
    private var lastTick=0L
    private var autoplayDialog:AlertDialog?=null
    private var endedHandled=false
    private var fullscreen=false
    private val tv by lazy { Device.isTv(this) }
    private var tvOptionsOpen=false
    private var sleepAt=0L
    private var speed=1f
    private var quality=Int.MAX_VALUE
    private var marked=false
    private var active=false
    private var generation=0
    private var resumeMs=0L
    private var retries=0
    private var readyAt=0L
    private var shouldPlay=true
    private var lastError=""
    private var retryTask:Runnable?=null
    private fun cancelRetry() { retryTask?.let { handler.removeCallbacks(it) }; retryTask=null }
    private fun retryNow() { cancelRetry(); save(); shouldPlay=player?.playWhenReady ?: true; retries=0; lastError=""; release(); open() }
    private fun reconnect(message:String,eligible:Boolean) {
        lastError=message
        if(readyAt>0L && android.os.SystemClock.elapsedRealtime()-readyAt>60000L) retries=0
        readyAt=0L
        if(!active || !eligible || retries>=3) {
            status.visibility=View.VISIBLE; status.text=message+" • Erneut laden oder Originalseite nutzen."; return
        }
        shouldPlay=player?.playWhenReady ?: shouldPlay
        save(); release()
        val delay=listOf(2000L,5000L,10000L)[retries++]
        status.visibility=View.VISIBLE; status.text="Verbindung unterbrochen • Versuch $retries/3 in "+(delay/1000)+" s"
        val token=generation
        cancelRetry()
        val task=Runnable { retryTask=null; if(active && !isDestroyed && generation==token) open() }
        retryTask=task; handler.postDelayed(task,delay)
    }
    private fun retryable(error:PlaybackException):Boolean {
        if(error.errorCode in listOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)) return true
        var cause:Throwable?=error
        while(cause!=null) {
            if(cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) return cause.responseCode in 500..599
            cause=cause.cause
        }
        return false
    }
    private val prefs by lazy { getSharedPreferences("progress",MODE_PRIVATE) }
    private val saver=object:Runnable {
        override fun run() {
            recordTime()
            save()
            updateDiagnostics()
            if(sleepAt>0 && android.os.SystemClock.elapsedRealtime()>=sleepAt) {
                sleepAt=0; shouldPlay=false; player?.pause()
                if(!isInPictureInPictureMode) Toast.makeText(this@PlayerActivity,"Sleep-Timer abgelaufen",Toast.LENGTH_SHORT).show()
            }
            if(active) handler.postDelayed(this,5000)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id=intent.getStringExtra("id").orEmpty()
        video=Video(id,intent.getStringExtra("title").orEmpty(),intent.getStringExtra("thumbnail").orEmpty(),intent.getStringExtra("playlist").orEmpty(),intent.getLongExtra("seconds",0L),intent.getStringExtra("game").orEmpty(),intent.getStringExtra("archiveDate").orEmpty())
        speed=savedInstanceState?.getFloat("speed",1f) ?: 1f
        quality=savedInstanceState?.getInt("quality",Int.MAX_VALUE) ?: Int.MAX_VALUE
        sleepAt=savedInstanceState?.getLong("sleep",0L) ?: 0L
        resumeMs=savedInstanceState?.getLong("position") ?: prefs.getLong(id,0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        top.addView(Button(this).apply { text="Zurück"; setOnClickListener { finish() } })
        top.addView(TextView(this).apply { text=intent.getStringExtra("title"); setTextColor(Color.WHITE); textSize=16f; maxLines=2 },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(top)
        view=PlayerView(this).apply { useController=true; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) }
        val frame=FrameLayout(this)
        frame.addView(view,FrameLayout.LayoutParams(-1,-1))
        diagnostics=TextView(this).apply {
            setTextColor(Color.WHITE); textSize=12f; setPadding(16,12,16,12); setBackgroundColor(0xDD10151D.toInt())
            visibility=View.GONE
        }
        frame.addView(diagnostics,FrameLayout.LayoutParams(-2,-2,android.view.Gravity.TOP or android.view.Gravity.START))
        root.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        status=TextView(this).apply { setTextColor(Color.WHITE); setPadding(16,8,16,8) }
        root.addView(status)
        val buttons=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply { text="−30 s"; setOnClickListener { player?.let { it.seekTo((it.currentPosition-30000).coerceAtLeast(0)) } } })
        buttons.addView(Button(this).apply { text="+30 s"; setOnClickListener { player?.let { it.seekTo(it.currentPosition+30000) } } })
        buttons.addView(Button(this).apply { text="Neustart"; setOnClickListener { player?.seekTo(0); resumeMs=0; prefs.edit().remove(this@PlayerActivity.id).apply() } })
        buttons.addView(Button(this).apply { text="Erneut laden"; setOnClickListener { retryNow() } })
        buttons.addView(Ui.action(this,"Vollbild") { toggleFullscreen() })
        buttons.addView(Ui.action(this,"Tempo") { chooseSpeed() })
        buttons.addView(Ui.action(this,"Qualität") { chooseQuality() })
        buttons.addView(Ui.action(this,"Kapitel") { chooseChapters() })
        buttons.addView(Ui.action(this,"Timer") { chooseTimer() })
        buttons.addView(Ui.action(this,"PiP") { pip() })
        buttons.addView(Ui.action(this,"Statistik") { toggleDiagnostics() })
        controls=HorizontalScrollView(this); controls.addView(buttons); root.addView(controls)
        setContentView(root)
        view.setFullscreenButtonClickListener { if(tv) tvOptions() else toggleFullscreen() }
        if(tv) { fullscreen=true; chrome(); view.isFocusable=true; view.requestFocus() }
    }
    private fun toggleFullscreen() {
        if(tv) { tvOptions(); return }
        fullscreen=!fullscreen
        requestedOrientation=if(fullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        chrome()
    }
    private fun chrome() {
        val pip=isInPictureInPictureMode
        top.visibility=if(fullscreen || pip) View.GONE else View.VISIBLE
        controls.visibility=if(pip || tv) View.GONE else View.VISIBLE
        status.visibility=if((fullscreen && !tv) || pip) View.GONE else View.VISIBLE
        view.useController=!pip
        if(android.os.Build.VERSION.SDK_INT>=30) {
            window.insetsController?.let { controller ->
                if(fullscreen) {
                    controller.systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsets.Type.systemBars())
                } else controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility=if(fullscreen) 5894 else 0
        }
    }
    override fun onConfigurationChanged(config:Configuration) { super.onConfigurationChanged(config); chrome() }
    override fun onPictureInPictureModeChanged(inPip:Boolean,config:Configuration) {
        super.onPictureInPictureModeChanged(inPip,config); chrome()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(tv && event.action==KeyEvent.ACTION_DOWN && !tvOptionsOpen) {
            when(event.keyCode) {
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DPAD_UP -> { if(event.repeatCount==0) tvOptions(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { player?.let { if(it.isPlaying) it.pause() else it.play() }; view.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { player?.let { it.seekTo(it.currentPosition+30000) }; view.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { player?.let { it.seekTo((it.currentPosition-30000).coerceAtLeast(0)) }; view.showController(); return true }
                KeyEvent.KEYCODE_BACK -> { if(event.repeatCount==0) finish(); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if(!view.isControllerFullyVisible) { view.showController(); return true }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
    private fun tvOptions() {
        if(tvOptionsOpen || isFinishing) return
        tvOptionsOpen=true
        val entries=arrayOf("Wiedergabe / Pause","30 Sekunden zurück","30 Sekunden vor","Kapitel","Videoqualität","Geschwindigkeit","Sleep-Timer","Von Anfang an","Erneut laden","Zurück zum Archiv","Player-Statistik","Warteschlange")
        val dialog=AlertDialog.Builder(this).setTitle("StreamVault • Wiedergabe").setItems(entries) { _,i ->
            when(i) {
                0 -> player?.let { if(it.isPlaying) it.pause() else it.play() }
                1 -> player?.let { it.seekTo((it.currentPosition-30000).coerceAtLeast(0)) }
                2 -> player?.let { it.seekTo(it.currentPosition+30000) }
                3 -> chooseChapters()
                4 -> chooseQuality()
                5 -> chooseSpeed()
                6 -> chooseTimer()
                7 -> { resumeMs=0; player?.seekTo(0); prefs.edit().remove(id).apply() }
                8 -> retryNow()
                9 -> finish()
                10 -> toggleDiagnostics()
                11 -> watch.showQueue(this) { }
            }
        }.setNegativeButton("Schließen",null).create()
        dialog.setOnDismissListener { tvOptionsOpen=false; view.requestFocus() }
        dialog.show()
    }
    private fun pip() {
        if(!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) || player==null) {
            Toast.makeText(this,"Bild-in-Bild nicht verfügbar",Toast.LENGTH_SHORT).show(); return
        }
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16,9)).build()) }
            .onFailure { Toast.makeText(this,"Bild-in-Bild konnte nicht gestartet werden",Toast.LENGTH_SHORT).show() }
    }
    private fun chooseSpeed() {
        val values=floatArrayOf(0.5f,0.75f,1f,1.25f,1.5f,1.75f,2f)
        AlertDialog.Builder(this).setTitle("Wiedergabegeschwindigkeit")
            .setSingleChoiceItems(values.map { it.toString()+"×" }.toTypedArray(),values.indexOfFirst { it == speed }) { d,i ->
                speed=values[i]; player?.setPlaybackSpeed(speed); d.dismiss()
            }.setNegativeButton("Abbrechen",null).show()
    }
    private fun chooseQuality() {
        val heights=intArrayOf(Int.MAX_VALUE,1080,720,480,360)
        AlertDialog.Builder(this).setTitle("Maximale Videoqualität")
            .setSingleChoiceItems(arrayOf("Automatisch","1080p","720p","480p","360p"),heights.indexOf(quality)) { d,i ->
                quality=heights[i]; applyQuality(); d.dismiss()
            }.setNegativeButton("Abbrechen",null).show()
    }
    private fun applyQuality() {
        player?.let { p ->
            p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE,quality).build()
        }
    }
    private fun chooseTimer() {
        val minutes=intArrayOf(0,15,30,45,60,90,120)
        val remaining=if(sleepAt>0) ((sleepAt-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)/60000).toString()+" min verbleibend" else "Aus"
        AlertDialog.Builder(this).setTitle("Sleep-Timer • "+remaining)
            .setItems(minutes.map { if(it==0) "Deaktivieren" else it.toString()+" Minuten" }.toTypedArray()) { _,i ->
                sleepAt=if(minutes[i]==0) 0 else android.os.SystemClock.elapsedRealtime()+minutes[i]*60000L
            }.show()
    }
    private fun chooseChapters() {
        Toast.makeText(this,"Kapitel werden geladen …",Toast.LENGTH_SHORT).show()
        worker.execute {
            val result=runCatching { Chapters.load(id) }
            runOnUiThread {
                if(isDestroyed || !active) return@runOnUiThread
                val chapters=result.getOrNull().orEmpty()
                if(chapters.isEmpty()) {
                    Toast.makeText(this,if(result.isFailure) "Kapitel konnten nicht geladen werden" else "Keine Kapitel verfügbar",Toast.LENGTH_LONG).show()
                } else {
                    val labels=chapters.map { chapter ->
                        val sec=chapter.seconds.toLong()
                        String.format(java.util.Locale.GERMANY,"%02d:%02d:%02d  %s",sec/3600,(sec/60)%60,sec%60,chapter.title)
                    }
                    AlertDialog.Builder(this).setTitle("Kapitel").setItems(labels.toTypedArray()) { _,i ->
                        player?.seekTo((chapters[i].seconds*1000).toLong())
                    }.setNegativeButton("Schließen",null).show()
                }
            }
        }
    }
    override fun onStart() { super.onStart(); active=true; lastTick=android.os.SystemClock.elapsedRealtime(); open(); handler.postDelayed(saver,5000) }
    private fun open() {
        val token=++generation
        status.text="Stream wird geladen …"
        if(tv) status.visibility=View.VISIBLE
        val endpoint=intent.getStringExtra("playlist").orEmpty()
        worker.execute {
            val result=runCatching { GronkhApi.resolve(endpoint) }
            runOnUiThread {
                if(!active || token!=generation || isDestroyed) return@runOnUiThread
                result.onSuccess { url ->
                    val factory=OkHttpDataSource.Factory(GronkhApi.client)
                    val p=ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(factory)).build()
                    player=p; view.player=p
                    p.setPlaybackSpeed(speed); applyQuality()
                    p.addListener(object:Player.Listener {
                        override fun onPlaybackStateChanged(state:Int) {
                            status.text=when(state) { Player.STATE_BUFFERING -> "Puffert …"; Player.STATE_READY -> ""; Player.STATE_ENDED -> "Video beendet"; else -> "Bereit" }
                            if(tv) status.visibility=if(state==Player.STATE_READY) View.GONE else View.VISIBLE
                            if(state==Player.STATE_READY) {
                                if(readyAt==0L) readyAt=android.os.SystemClock.elapsedRealtime()
                                if(!marked) { library.played(video); marked=true }
                            }
                            if(state==Player.STATE_ENDED) { resumeMs=0; prefs.edit().remove(id).apply(); if(!endedHandled) { endedHandled=true; watch.finish(video); TvWatchNext.update(this@PlayerActivity,video,0L); if(sleepAt==0L) offerNext() } }
                        }
                        override fun onPlayerError(error:PlaybackException) {
                            if(player!==p || token!=generation) return
                            reconnect("Player: "+error.errorCodeName,retryable(error))
                        }
                    })
                    p.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                    p.seekTo(resumeMs); p.playWhenReady=shouldPlay && (sleepAt==0L || android.os.SystemClock.elapsedRealtime()<sleepAt); p.prepare()
                }.onFailure {
                    val transient=it is java.net.SocketTimeoutException || it is java.net.ConnectException || it is java.net.UnknownHostException ||
                        it.message?.matches(Regex(".*HTTP 5[0-9][0-9].*"))==true
                    reconnect("Stream nicht verfügbar: "+(it.message ?: "Fehler"),transient)
                }
            }
        }
    }
    private fun recordTime() {
        val now=android.os.SystemClock.elapsedRealtime()
        val elapsed=now-lastTick
        lastTick=now
        if(player?.isPlaying==true) watch.addTime(video,elapsed)
    }
    private fun toggleDiagnostics() {
        diagnostics.visibility=if(diagnostics.visibility==View.VISIBLE) View.GONE else View.VISIBLE
        updateDiagnostics()
    }
    private fun updateDiagnostics() {
        if(diagnostics.visibility!=View.VISIBLE) return
        val p=player
        if(p==null) { diagnostics.text="Player nicht verbunden • "+lastError; return }
        val v=p.videoFormat; val a=p.audioFormat
        diagnostics.text=buildString {
            append("STREAMVAULT • PLAYER\n")
            append("Auflösung: "+(v?.let { it.width.toString()+" × "+it.height } ?: "–")+"\n")
            append("Bildrate: "+(v?.frameRate?.takeIf { it>0 }?.toString() ?: "–")+" fps\n")
            append("Video-Bitrate (Format): "+(v?.bitrate?.takeIf { it>0 }?.let { String.format(java.util.Locale.US,"%.2f",it/1000000.0) } ?: "–")+" Mbit/s\n")
            append("Video: "+(v?.sampleMimeType ?: "–")+"\nAudio: "+(a?.sampleMimeType ?: "–")+"\n")
            append("Puffer: "+String.format(java.util.Locale.US,"%.1f",p.totalBufferedDuration/1000.0)+" s\n")
            append("Dropped Frames: "+(p.videoDecoderCounters?.droppedBufferCount ?: 0)+"\n")
            append("Tempo: "+p.playbackParameters.speed+"×\n")
            append("Neuversuche: "+retries+"/3"+if(lastError.isBlank()) "" else "\nLetzter Fehler: "+lastError)
        }
    }
    private fun offerNext() {
        if(!watch.auto() || !active || isInPictureInPictureMode || isFinishing) return
        val queued=watch.queue().firstOrNull { it.id!=id }
        if(queued!=null) { showNext(queued); return }
        worker.execute {
            val next=runCatching { ArchiveIndex.get(this).nextEpisode(video) { key -> if(watch.completed(key)) -1L else library.position(key) } }.getOrNull()
            runOnUiThread { if(active && !isDestroyed && !isFinishing && !isInPictureInPictureMode && next!=null && watch.auto()) showNext(next) }
        }
    }
    private fun showNext(next:Video) {
        val dialog=AlertDialog.Builder(this).setTitle("Als Nächstes").setMessage(next.title+"\nStart in 10 Sekunden")
            .setPositiveButton("Jetzt abspielen") { _,_ -> playNext(next) }
            .setNegativeButton("Abbrechen",null).create()
        autoplayDialog=dialog
        dialog.setOnDismissListener { if(autoplayDialog==dialog) autoplayDialog=null }
        dialog.show()
        handler.postDelayed({ if(active && dialog.isShowing && !isFinishing && !isInPictureInPictureMode) { dialog.dismiss(); playNext(next) } },10000)
    }
    private fun playNext(next:Video) {
        watch.remove(next.id)
        startActivity(WatchTools.intent(this,next))
        finish()
    }
    private fun save() {
        val p=player ?: return
        if(p.playbackState==Player.STATE_ENDED) { resumeMs=0; prefs.edit().remove(id).apply(); return }
        if(p.playbackState==Player.STATE_IDLE || p.currentPosition<0) return
        resumeMs=p.currentPosition
        if(id.isNotBlank()) prefs.edit().putLong(id,resumeMs).apply()
    }
    private fun release() { generation++; view.player=null; player?.release(); player=null }
    override fun onSaveInstanceState(outState:Bundle) { save(); outState.putLong("position",resumeMs); outState.putFloat("speed",speed); outState.putInt("quality",quality); outState.putLong("sleep",sleepAt); super.onSaveInstanceState(outState) }
    override fun onStop() { recordTime(); active=false; cancelRetry(); autoplayDialog?.dismiss(); handler.removeCallbacks(saver); save(); TvWatchNext.update(this,video,resumeMs); shouldPlay=player?.playWhenReady ?: shouldPlay; release(); super.onStop() }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}
