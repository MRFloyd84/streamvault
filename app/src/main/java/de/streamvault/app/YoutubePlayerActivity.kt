package de.streamvault.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import org.json.JSONObject

/** Standard YouTube IFrame player. No extracted streams, overlays, injected credentials or ad filtering. */
class YoutubePlayerActivity:Activity() {
    private lateinit var root:FrameLayout
    private lateinit var content:LinearLayout
    private lateinit var web:WebView
    private lateinit var status:TextView
    private lateinit var playback:TextView
    private lateinit var controls:TextView
    private lateinit var bar:LinearLayout
    private lateinit var fullscreenButton:TextView
    private var appFullscreen=false
    private var normalSystemUi=0
    private val tv by lazy { Device.isTv(this) }
    private var webControls=false
    private var loadTimedOut=false
    private var lastError=0
    private var autoplayBlocked=false
    private var pendingPlay=false
    private var sampleCount=0
    private var custom:View?=null
    private var customCallback:WebChromeClient.CustomViewCallback?=null
    private lateinit var videoId:String
    private val library by lazy { YoutubeLibrary(this) }
    private val handler=Handler(Looper.getMainLooper())
    private var active=false
    private var ready=false
    private val ticker=object:Runnable {
        override fun run() {
            if(!active || isDestroyed) return
            snapshot(saveProgress=sampleCount++%5==0)
            handler.postDelayed(this,1000L)
        }
    }
    private fun command(js:String,result:((String)->Unit)?=null) {
        if(::web.isInitialized && !isDestroyed) web.evaluateJavascript(js) { value ->
            if(!isDestroyed) result?.invoke(value.orEmpty())
        }
    }
    private fun snapshot(saveProgress:Boolean=true) {
        command("window.svSnapshot ? window.svSnapshot() : null") { value ->
            val j=runCatching { JSONObject(value) }.getOrNull() ?: return@command
            lastError=j.optInt("error",0)
            if(lastError!=0) { if(appFullscreen) exitAppFullscreen(); showStatus(); return@command }
            ready=j.optBoolean("ready")
            autoplayBlocked=j.optBoolean("blocked")
            if(ready) {
                val state=j.optInt("state",-1)
                playback.text=if(state==1) "❚❚ Pause" else "▶ Abspielen"
                playback.contentDescription=if(state==1) "Video pausieren" else "Video abspielen"
                if(pendingPlay && playerVisible()) {
                    pendingPlay=false
                    if(state!=1) command("window.svPlay && window.svPlay()")
                }
            }
            showStatus()
            if(!saveProgress || j.optString("id")!=videoId) return@command
            val state=j.optInt("state",-1)
            val seconds=j.optDouble("time",0.0)
            if(state==0) library.progress(videoId,0L)
            else if(state in 1..3 && seconds.isFinite() && seconds>=0.0 && seconds<1_000_000.0)
                library.progress(videoId,(seconds*1000).toLong())
        }
    }
    private fun showStatus() {
        val text=when {
            lastError!=0 -> "YouTube-Player: Fehler "+lastError+" • In YouTube öffnen"
            !ready && loadTimedOut -> "Player noch nicht bereit • In YouTube öffnen"
            !ready -> "YouTube-Player wird geladen …"
            webControls && tv -> "Original-Player: ZURÜCK oder MENÜ bringt dich zu den einfachen Tasten."
            autoplayBlocked -> "Automatischer Start blockiert • Abspielen wählen oder YouTube öffnen"
            else -> ""
        }
        status.text=text
        status.visibility=if(!appFullscreen && text.isNotEmpty()) View.VISIBLE else View.GONE
    }
    private fun playerVisible():Boolean {
        if(!active || !web.isShown || !hasWindowFocus() || web.width<=0 || web.height<=0) return false
        val rect=android.graphics.Rect()
        return web.getGlobalVisibleRect(rect) && rect.width().toLong()*rect.height()*2L>=web.width.toLong()*web.height
    }
    private fun togglePlayback() {
        if(!ready) { pendingPlay=true; return }
        pendingPlay=false
        command("window.svToggle && window.svToggle()") { handler.postDelayed({ if(active) snapshot(false) },250L) }
    }
    private fun enterWebControls() {
        if(!tv || !::web.isInitialized) return
        webControls=true
        web.descendantFocusability=ViewGroup.FOCUS_AFTER_DESCENDANTS
        web.isFocusable=true; web.isFocusableInTouchMode=true
        web.requestFocus()
        controls.text="TV-Tasten"
        showStatus()
    }
    private fun leaveWebControls(focus:Boolean=true) {
        if(!tv || !::web.isInitialized) return
        webControls=false
        web.clearFocus()
        web.descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS
        web.isFocusableInTouchMode=false; web.isFocusable=false
        controls.text="Original-Player"
        if(focus && ::playback.isInitialized) playback.requestFocus()
        showStatus()
    }
    /** Enlarge the unchanged official iframe, without covering its controls or reloading it. */
    @Suppress("DEPRECATION")
    private fun enterAppFullscreen() {
        if(!tv || appFullscreen || custom!=null) return
        leaveWebControls(false)
        appFullscreen=true
        normalSystemUi=window.decorView.systemUiVisibility
        window.decorView.systemUiVisibility=normalSystemUi or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        bar.visibility=View.GONE
        status.visibility=View.GONE
        content.isFocusableInTouchMode=true
        content.requestFocus()
    }
    @Suppress("DEPRECATION")
    private fun exitAppFullscreen(focus:Boolean=true) {
        if(!appFullscreen) return
        appFullscreen=false
        window.decorView.systemUiVisibility=normalSystemUi
        bar.visibility=View.VISIBLE
        content.isFocusableInTouchMode=false
        content.isFocusable=false
        showStatus()
        if(focus) fullscreenButton.requestFocus()
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        videoId=intent.getStringExtra("id").orEmpty()
        if(!YtRules.validId(videoId)) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        bar=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL; setBackgroundColor(Ui.panel); gravity=android.view.Gravity.CENTER_VERTICAL
            val pad=Ui.dp(this@YoutubePlayerActivity,if(tv) 24 else 4)
            setPadding(pad,Ui.dp(this@YoutubePlayerActivity,4),pad,Ui.dp(this@YoutubePlayerActivity,4))
        }
        playback=Ui.action(this,"▶ Abspielen",true) { togglePlayback() }.apply {
            id=View.generateViewId()
            textSize=if(tv) 18f else 14f
            minHeight=Ui.dp(this@YoutubePlayerActivity,52)
        }
        val close=Ui.action(this,"Zurück") { finish() }.apply { id=View.generateViewId() }
        controls=Ui.action(this,"Original-Player") { if(webControls) leaveWebControls() else enterWebControls() }.apply { id=View.generateViewId() }
        fullscreenButton=Ui.action(this,"Vollbild") { enterAppFullscreen() }.apply {
            id=View.generateViewId(); contentDescription="Vollbild öffnen. Zurück oder Pfeil nach oben verlässt Vollbild."
        }
        val external=Ui.action(this,"YouTube") { snapshot(); command("window.svPause && window.svPause()"); YoutubeOpen.video(this,videoId) }
            .apply { id=View.generateViewId(); contentDescription="In offizieller YouTube-App öffnen" }
        if(tv) {
            // Explicit horizontal focus chain; the iframe is not a D-pad target until requested.
            val buttons=listOf(playback,fullscreenButton,controls,external,close)
            buttons.forEachIndexed { index,item ->
                item.isFocusableInTouchMode=true
                item.nextFocusLeftId=buttons[(index+buttons.size-1)%buttons.size].id
                item.nextFocusRightId=buttons[(index+1)%buttons.size].id
                item.nextFocusUpId=item.id; item.nextFocusDownId=item.id
                bar.addView(item,LinearLayout.LayoutParams(0,Ui.dp(this,54),if(index==0) 1.4f else 1f).apply { if(index>0) leftMargin=Ui.dp(this@YoutubePlayerActivity,6) })
            }
        } else {
            bar.addView(close)
            bar.addView(playback,LinearLayout.LayoutParams(0,-2,1f))
            bar.addView(external)
        }
        content.addView(bar)
        status=Ui.label(this,"YouTube-Player wird geladen …",13f,Ui.muted)
        content.addView(status)
        val appOrigin="https://"+packageName
        web=WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable=!tv; isFocusableInTouchMode=!tv
            descendantFocusability=if(tv) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=true
            settings.mediaPlaybackRequiresUserGesture=false
            settings.allowFileAccess=false; settings.allowContentAccess=false
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.setSupportMultipleWindows(false)
            webViewClient=object:WebViewClient() {
                override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean {
                    if(!request.isForMainFrame) return false
                    if(request.url.toString()==appOrigin+"/") return false
                    if(request.hasGesture() && request.url.scheme=="https") {
                        val h=request.url.host.orEmpty()
                        if(h=="youtube.com" || h.endsWith(".youtube.com") || h=="youtu.be")
                            YoutubeOpen.external(this@YoutubePlayerActivity,request.url.toString())
                        else runCatching { startActivity(Intent(Intent.ACTION_VIEW,request.url)) }
                    }
                    return true
                }
                override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError) {
                    if(request.isForMainFrame) { if(appFullscreen) exitAppFullscreen(); status.text="YouTube-Player nicht erreichbar • YouTube-App öffnen."; status.visibility=View.VISIBLE }
                }
            }
            webChromeClient=object:WebChromeClient() {
                override fun onShowCustomView(v:View,c:CustomViewCallback) {
                    if(custom!=null) { c.onCustomViewHidden(); return }
                    if(appFullscreen) exitAppFullscreen(false)
                    custom=v; customCallback=c; content.visibility=View.GONE
                    root.addView(v,FrameLayout.LayoutParams(-1,-1)); v.requestFocus()
                }
                override fun onHideCustomView() { exitCustomFullscreen() }
            }
        }
        // No change to Twitch's separately opted-in cookie policy.
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
        content.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(content,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        val start=(library.position(videoId)/1000).coerceIn(0L,999999L)
        val html="""<!doctype html>
<html><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#player{margin:0;width:100%;height:100%;background:#000;overflow:hidden}iframe{display:block;width:100%;height:100%;border:0}</style></head>
<body><div id="player"></div><script>
var player=null,ready=false,error=0,blocked=false;
function onYouTubeIframeAPIReady(){player=new YT.Player('player',{width:'100%',height:'100%',videoId:'$videoId',
playerVars:{autoplay:0,controls:1,playsinline:1,start:$start,origin:'$appOrigin'},
events:{onReady:function(){ready=true;error=0},onStateChange:function(e){if(e.data===1)blocked=false},onAutoplayBlocked:function(){blocked=true},onError:function(e){error=e.data}}});}
window.svSnapshot=function(){
 if(!ready||!player)return {ready:ready,error:error,blocked:blocked};
 try{var u=new URL(player.getVideoUrl());return {ready:true,error:error,blocked:blocked,id:u.searchParams.get('v')||'',state:player.getPlayerState(),time:player.getCurrentTime()};}
 catch(e){return {ready:true,error:error,blocked:blocked};}
};
window.svToggle=function(){if(ready&&player){if(player.getPlayerState()===1)player.pauseVideo();else player.playVideo()}};
window.svPlay=function(){if(ready&&player)player.playVideo()};
window.svPause=function(){if(ready&&player)player.pauseVideo()};
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
        web.loadDataWithBaseURL(appOrigin+"/",html,"text/html","UTF-8",null)
        if(tv) leaveWebControls() else playback.requestFocus()
        // Selecting a video is a play request; execute only when the official player is actually visible.
        pendingPlay=tv
        handler.postDelayed({ if(active && !ready && !isDestroyed) { loadTimedOut=true; showStatus() } },18000L)
    }
    private fun exitCustomFullscreen() {
        val v=custom ?: return
        root.removeView(v); custom=null; content.visibility=View.VISIBLE
        val cb=customCallback; customCallback=null; cb?.onCustomViewHidden()
        if(tv) leaveWebControls() else web.requestFocus()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(tv && ::web.isInitialized) {
            val key=event.keyCode
            if(key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_PLAY,KeyEvent.KEYCODE_MEDIA_PAUSE)) {
                if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) when(key) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePlayback()
                    KeyEvent.KEYCODE_MEDIA_PLAY -> if(ready) { pendingPlay=false; command("window.svPlay && window.svPlay()") } else { pendingPlay=true }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> { pendingPlay=false; command("window.svPause && window.svPause()") }
                }
                return true
            }
            if(appFullscreen && custom==null) {
                val action=YoutubeTvFocusRules.appFullscreenAction(key)
                if(action!=YoutubeTvFocusRules.FullscreenAction.NONE) {
                    if(action==YoutubeTvFocusRules.FullscreenAction.EXIT && event.action==KeyEvent.ACTION_UP) exitAppFullscreen()
                    if(action==YoutubeTvFocusRules.FullscreenAction.TOGGLE && event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) togglePlayback()
                    return true
                }
            }
            if(key in listOf(KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_BACK) && YoutubeTvFocusRules.returnToNative(tv,webControls,custom!=null)) {
                if(event.action==KeyEvent.ACTION_UP) { if(custom!=null) exitCustomFullscreen() else leaveWebControls() }
                return true
            }
            val recover=YoutubeTvFocusRules.recoverPlay(tv,webControls,custom!=null,currentFocus==null,web.hasFocus())
            if(recover && key in listOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if(event.action==KeyEvent.ACTION_DOWN) playback.requestFocus()
                return true
            }
            if(recover && key in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) { playback.requestFocus(); togglePlayback() }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() { if(custom!=null) exitCustomFullscreen() else if(appFullscreen) exitAppFullscreen() else if(tv && webControls) leaveWebControls() else finish() }
    override fun onResume() {
        super.onResume()
        if(::web.isInitialized) { active=true; web.onResume(); if(tv && appFullscreen) content.requestFocus() else if(tv && !webControls && custom==null) playback.requestFocus(); handler.removeCallbacks(ticker); handler.post(ticker) }
    }
    override fun onPause() {
        active=false; pendingPlay=false; handler.removeCallbacks(ticker)
        if(::web.isInitialized) { snapshot(); command("window.svPause && window.svPause()"); web.onPause() }
        super.onPause()
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(::web.isInitialized) { exitCustomFullscreen(); exitAppFullscreen(false); web.stopLoading(); content.removeView(web); web.destroy() }
        super.onDestroy()
    }
}

