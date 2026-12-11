package de.streamvault.app

import android.app.Activity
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
    private var active=false
    private var generation=0
    private var resumeMs=0L
    private val prefs by lazy { getSharedPreferences("progress",MODE_PRIVATE) }
    private val saver=object:Runnable {
        override fun run() { save(); if(active) handler.postDelayed(this,5000) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id=intent.getStringExtra("id").orEmpty()
        resumeMs=savedInstanceState?.getLong("position") ?: prefs.getLong(id,0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        top.addView(Button(this).apply { text="Zurück"; setOnClickListener { finish() } })
        top.addView(TextView(this).apply { text=intent.getStringExtra("title"); setTextColor(Color.WHITE); textSize=16f; maxLines=2 },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(top)
        view=PlayerView(this).apply { useController=true; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) }
        root.addView(view,LinearLayout.LayoutParams(-1,0,1f))
        status=TextView(this).apply { setTextColor(Color.WHITE); setPadding(16,8,16,8) }
        root.addView(status)
        val controls=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply { text="−30 s"; setOnClickListener { player?.let { it.seekTo((it.currentPosition-30000).coerceAtLeast(0)) } } })
        controls.addView(Button(this).apply { text="+30 s"; setOnClickListener { player?.let { it.seekTo(it.currentPosition+30000) } } })
        controls.addView(Button(this).apply { text="Neustart"; setOnClickListener { player?.seekTo(0); resumeMs=0; prefs.edit().remove(this@PlayerActivity.id).apply() } })
        controls.addView(Button(this).apply { text="Erneut laden"; setOnClickListener { save(); release(); open() } })
        val h=HorizontalScrollView(this); h.addView(controls); root.addView(h)
        setContentView(root)
    }
    override fun onStart() { super.onStart(); active=true; open(); handler.postDelayed(saver,5000) }
    private fun open() {
        val token=++generation
        status.text="Stream wird geladen …"
        val endpoint=intent.getStringExtra("playlist").orEmpty()
        worker.execute {
            val result=runCatching { GronkhApi.resolve(endpoint) }
            runOnUiThread {
                if(!active || token!=generation || isDestroyed) return@runOnUiThread
                result.onSuccess { url ->
                    val factory=OkHttpDataSource.Factory(GronkhApi.client)
                    val p=ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(factory)).build()
                    player=p; view.player=p
                    p.addListener(object:Player.Listener {
                        override fun onPlaybackStateChanged(state:Int) {
                            status.text=when(state) { Player.STATE_BUFFERING -> "Puffert …"; Player.STATE_READY -> ""; Player.STATE_ENDED -> "Video beendet"; else -> "Bereit" }
                            if(state==Player.STATE_ENDED) { resumeMs=0; prefs.edit().remove(id).apply() }
                        }
                        override fun onPlayerError(error:PlaybackException) { status.text="Player: ${error.errorCodeName}. Erneut laden oder Originalseite nutzen." }
                    })
                    p.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                    p.seekTo(resumeMs); p.prepare(); p.playWhenReady=true
                }.onFailure { status.text="Stream nicht verfügbar: ${it.message ?: "Fehler"}" }
            }
        }
    }
    private fun save() {
        val p=player ?: return
        if(p.playbackState==Player.STATE_ENDED) { resumeMs=0; prefs.edit().remove(id).apply(); return }
        if(p.playbackState==Player.STATE_IDLE || p.currentPosition<0) return
        resumeMs=p.currentPosition
        if(id.isNotBlank()) prefs.edit().putLong(id,resumeMs).apply()
    }
    private fun release() { generation++; view.player=null; player?.release(); player=null }
    override fun onSaveInstanceState(outState:Bundle) { save(); outState.putLong("position",resumeMs); super.onSaveInstanceState(outState) }
    override fun onStop() { active=false; handler.removeCallbacks(saver); save(); release(); super.onStop() }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}
