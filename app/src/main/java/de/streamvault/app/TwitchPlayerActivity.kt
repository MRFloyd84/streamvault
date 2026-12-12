package de.streamvault.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.*

class TwitchPlayerActivity:Activity() {
    companion object {
        private const val host="mrfloyd84.github.io"
        private const val page="https://mrfloyd84.github.io/streamvault/twitch-player/"
    }
    private lateinit var root:FrameLayout
    private lateinit var layout:LinearLayout
    private lateinit var web:WebView
    private lateinit var status:TextView
    private var custom:View?=null
    private var callback:WebChromeClient.CustomViewCallback?=null
    private var channel=""
    private fun external(uri:Uri) {
        if(uri.scheme!="https") return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW,uri)) }.onFailure {
            status.text="Kein geeigneter Browser oder Twitch-Client vorhanden."
        }
    }
    private fun twitchHost(uri:Uri):Boolean {
        val h=uri.host.orEmpty().lowercase()
        return uri.scheme=="https" && (h=="twitch.tv" || h.endsWith(".twitch.tv"))
    }
    private fun allowedPage(uri:Uri)=uri.scheme=="https" && uri.host==host &&
        (uri.path=="/streamvault/twitch-player/" || uri.path=="/streamvault/twitch-player/index.html")
    private fun load() {
        status.text="Twitch-Player wird geladen …"
        web.loadUrl(page+"?channel="+Uri.encode(channel))
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        channel=intent.getStringExtra("channel").orEmpty()
        if(!channel.matches(Regex("[A-Za-z0-9_]{1,25}"))) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        layout=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        val bar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        bar.addView(Ui.action(this,"Zurück") { finish() })
        bar.addView(Ui.label(this,channel,18f,Color.WHITE,true),LinearLayout.LayoutParams(0,-2,1f))
        bar.addView(Ui.action(this,"Neu laden") { load() })
        bar.addView(Ui.action(this,"Twitch öffnen") { external(Uri.parse("https://www.twitch.tv/"+channel)) })
        layout.addView(bar)
        status=Ui.label(this,"",13f,Ui.muted)
        layout.addView(status)
        web=WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable=true; isFocusableInTouchMode=true
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=true
            settings.mediaPlaybackRequiresUserGesture=false
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.setSupportMultipleWindows(false)
            webViewClient=object:WebViewClient() {
                override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean {
                    if(!request.isForMainFrame) return false
                    if(allowedPage(request.url)) return false
                    if(request.hasGesture() && twitchHost(request.url)) external(request.url)
                    return true
                }
                override fun onPageFinished(view:WebView,url:String) {
                    if(allowedPage(Uri.parse(url)) && status.text.startsWith("Twitch-Player wird")) status.text=""
                }
                override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError) {
                    if(request.isForMainFrame) status.text="Player-Seite nicht erreichbar. GitHub Pages und Internet prüfen."
                }
                override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,response:WebResourceResponse) {
                    if(request.isForMainFrame) status.text="Player-Seite: HTTP "+response.statusCode+". GitHub Pages prüfen."
                }
            }
            webChromeClient=object:WebChromeClient() {
                override fun onShowCustomView(v:View,c:CustomViewCallback) {
                    if(custom!=null) { c.onCustomViewHidden(); return }
                    custom=v; callback=c; layout.visibility=View.GONE
                    root.addView(v,FrameLayout.LayoutParams(-1,-1))
                    v.requestFocus()
                }
                override fun onHideCustomView() { exitFullscreen() }
            }
        }
        layout.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(layout,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        load()
        web.requestFocus()
    }
    private fun exitFullscreen() {
        val v=custom ?: return
        root.removeView(v); custom=null
        layout.visibility=View.VISIBLE
        val c=callback; callback=null; c?.onCustomViewHidden()
        web.requestFocus()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(::web.isInitialized && event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) {
            when(event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { web.evaluateJavascript("window.streamVaultToggle && window.streamVaultToggle()",null); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { web.evaluateJavascript("window.streamVaultPause && window.streamVaultPause()",null); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Legacy back navigation")
    override fun onBackPressed() { if(custom!=null) exitFullscreen() else finish() }
    override fun onResume() { super.onResume(); if(::web.isInitialized) web.onResume() }
    override fun onPause() {
        if(::web.isInitialized) { web.evaluateJavascript("window.streamVaultPause && window.streamVaultPause()",null); web.onPause() }
        super.onPause()
    }
    override fun onDestroy() {
        if(::web.isInitialized) {
            exitFullscreen()
            web.stopLoading(); layout.removeView(web); web.destroy()
        }
        super.onDestroy()
    }
}
