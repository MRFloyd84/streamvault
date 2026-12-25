package de.streamvault.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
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
            snapshot()
            handler.postDelayed(this,5000L)
        }
    }
    private fun command(js:String,result:((String)->Unit)?=null) {
        if(::web.isInitialized && !isDestroyed) web.evaluateJavascript(js) { value ->
            if(!isDestroyed) result?.invoke(value.orEmpty())
        }
    }
    private fun snapshot() {
        command("window.svSnapshot ? window.svSnapshot() : null") { value ->
            val j=runCatching { JSONObject(value) }.getOrNull() ?: return@command
            val error=j.optInt("error",0)
            if(error!=0) { status.text="YouTube-Player: Fehler "+error+" • Bitte in der YouTube-App öffnen."; status.visibility=View.VISIBLE; return@command }
            if(j.optBoolean("ready")) {
                ready=true
                status.visibility=View.GONE
            }
            if(j.optString("id")!=videoId) return@command
            val state=j.optInt("state",-1)
            val seconds=j.optDouble("time",0.0)
            if(state==0) library.progress(videoId,0L)
            else if(state in 1..3 && seconds.isFinite() && seconds>=0.0 && seconds<1_000_000.0)
                library.progress(videoId,(seconds*1000).toLong())
        }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        videoId=intent.getStringExtra("id").orEmpty()
        if(!YtRules.validId(videoId)) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val bar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; setBackgroundColor(Ui.panel); gravity=android.view.Gravity.CENTER_VERTICAL }
        bar.addView(Ui.action(this,"Zurück") { finish() })
        bar.addView(Ui.label(this,intent.getStringExtra("title").orEmpty(),if(Device.isTv(this)) 17f else 14f,Color.WHITE,true).apply { maxLines=2; ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        val playback=Ui.action(this,"Play/Pause") { command("window.svToggle && window.svToggle()") }
        bar.addView(playback)
        bar.addView(Ui.action(this,"YouTube") { snapshot(); command("window.svPause && window.svPause()"); YoutubeOpen.video(this,videoId) }.apply { contentDescription="In offizieller YouTube-App öffnen" })
        content.addView(bar)
        status=Ui.label(this,"Offizieller YouTube-Player wird geladen …",13f,Ui.muted)
        content.addView(status)
        val appOrigin="https://"+packageName
        web=WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable=true; isFocusableInTouchMode=true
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
                    if(request.isForMainFrame) { status.text="YouTube-Player nicht erreichbar • YouTube-App öffnen."; status.visibility=View.VISIBLE }
                }
            }
            webChromeClient=object:WebChromeClient() {
                override fun onShowCustomView(v:View,c:CustomViewCallback) {
                    if(custom!=null) { c.onCustomViewHidden(); return }
                    custom=v; customCallback=c; content.visibility=View.GONE
                    root.addView(v,FrameLayout.LayoutParams(-1,-1)); v.requestFocus()
                }
                override fun onHideCustomView() { exitFullscreen() }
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
var player=null,ready=false,error=0;
function onYouTubeIframeAPIReady(){player=new YT.Player('player',{width:'100%',height:'100%',videoId:'$videoId',
playerVars:{autoplay:0,controls:1,playsinline:1,start:$start,origin:'$appOrigin'},
events:{onReady:function(){ready=true;error=0},onError:function(e){error=e.data}}});}
window.svSnapshot=function(){
 if(!ready||!player)return {ready:ready,error:error};
 try{var u=new URL(player.getVideoUrl());return {ready:true,error:error,id:u.searchParams.get('v')||'',state:player.getPlayerState(),time:player.getCurrentTime()};}
 catch(e){return {ready:true,error:error};}
};
window.svToggle=function(){if(ready&&player){if(player.getPlayerState()===1)player.pauseVideo();else player.playVideo()}};
window.svPause=function(){if(ready&&player)player.pauseVideo()};
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
        web.loadDataWithBaseURL(appOrigin+"/",html,"text/html","UTF-8",null)
        playback.requestFocus()
        handler.postDelayed({ if(active && !ready && !isDestroyed) { status.text="Player noch nicht bereit • alternativ YouTube-App verwenden."; status.visibility=View.VISIBLE } },18000L)
    }
    private fun exitFullscreen() {
        val v=custom ?: return
        root.removeView(v); custom=null; content.visibility=View.VISIBLE
        val cb=customCallback; customCallback=null; cb?.onCustomViewHidden()
        web.requestFocus()
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() { if(custom!=null) exitFullscreen() else finish() }
    override fun onResume() {
        super.onResume()
        if(::web.isInitialized) { active=true; web.onResume(); handler.removeCallbacks(ticker); handler.post(ticker) }
    }
    override fun onPause() {
        active=false; handler.removeCallbacks(ticker)
        if(::web.isInitialized) { snapshot(); command("window.svPause && window.svPause()"); web.onPause() }
        super.onPause()
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(::web.isInitialized) { exitFullscreen(); web.stopLoading(); content.removeView(web); web.destroy() }
        super.onDestroy()
    }
}
