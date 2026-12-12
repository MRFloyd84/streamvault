package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import org.json.JSONObject
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.InputDevice
import android.os.SystemClock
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
    private lateinit var bar:LinearLayout
    private lateinit var fullscreenButton:TextView
    private lateinit var chatButton:TextView
    private lateinit var menuButton:TextView
    private val tv by lazy { Device.isTv(this) }
    private var fullscreen=false
    private var chat=false
    private var menuOpen=false
    private var pointerMode=false
    private var pointerX=0f
    private var pointerY=0f
    private lateinit var pointerLayer:View
    private val playerPrefs by lazy { getSharedPreferences("twitch_player",MODE_PRIVATE) }
    private var chatWidth=22
    private fun setPointer(on:Boolean) {
        if(!::pointerLayer.isInitialized) return
        if(on && custom!=null) exitFullscreen()
        if(on && (web.width<2 || web.height<2)) { message("Player noch nicht bereit."); return }
        pointerMode=on
        pointerLayer.visibility=if(on) View.VISIBLE else View.GONE
        if(on) {
            pointerX=web.width*(if(chat && !fullscreen) 0.88f else 0.5f)
            pointerY=web.height*0.68f
            web.requestFocus()
            pointerLayer.invalidate()
            message("Zeiger: Pfeiltasten bewegen • OK klickt • Zurück beendet")
        } else if(!fullscreen) menuButton.requestFocus() else web.requestFocus()
    }
    private fun movePointer(dx:Float,dy:Float,repeat:Int) {
        val step=Ui.dp(this,if(repeat>8) 32 else if(repeat>2) 20 else 10).toFloat()
        pointerX=(pointerX+dx*step).coerceIn(0f,(web.width-1).coerceAtLeast(0).toFloat())
        pointerY=(pointerY+dy*step).coerceIn(0f,(web.height-1).coerceAtLeast(0).toFloat())
        pointerLayer.invalidate()
    }
    private fun clickPointer() {
        if(web.width<2 || web.height<2) return
        val x=pointerX.coerceIn(0f,(web.width-1).toFloat())
        val y=pointerY.coerceIn(0f,(web.height-1).toFloat())
        val now=SystemClock.uptimeMillis()
        for(action in intArrayOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val ev=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,x,y,0)
            ev.source=InputDevice.SOURCE_TOUCHSCREEN
            try { web.dispatchTouchEvent(ev) } finally { ev.recycle() }
        }
        pointerLayer.invalidate()
    }
    private fun chooseChatWidth() {
        val widths=intArrayOf(22,27,33)
        val d=AlertDialog.Builder(this).setTitle("Chat-Breite")
            .setSingleChoiceItems(arrayOf("Schmal (22 %)","Normal (27 %)","Breit (33 %)"),widths.indexOf(chatWidth)) { dialog,i ->
                chatWidth=widths[i]
                playerPrefs.edit().putInt("chat_width",chatWidth).apply()
                command("window.streamVaultChatWidth ? window.streamVaultChatWidth("+chatWidth+") : false")
                dialog.dismiss()
            }.setNegativeButton("Schließen",null).create()
        menuOpen=true
        d.setOnDismissListener { menuOpen=false }
        d.show()
    }
    private fun command(js:String,done:((String)->Unit)?=null) {
        if(!::web.isInitialized || isFinishing || isDestroyed) return
        if(!allowedPage(Uri.parse(web.url.orEmpty()))) {
            Toast.makeText(this,"Player wird noch geladen.",Toast.LENGTH_SHORT).show()
            return
        }
        web.evaluateJavascript(js) { value -> if(!isFinishing && !isDestroyed) done?.invoke(value.orEmpty()) }
    }
    private fun message(text:String) { Toast.makeText(this,text,Toast.LENGTH_SHORT).show() }
    private fun syncChat(notify:Boolean=false) {
        command("window.streamVaultChatWidth && window.streamVaultChatWidth("+chatWidth+"); window.streamVaultChat ? window.streamVaultChat("+ (chat && !fullscreen) +") : null") { value ->
            if(notify && value!="true") message("Chat noch nicht verfügbar. Player neu laden.")
        }
        chatButton.text=if(chat) "Chat aus" else "Chat an"
    }
    private fun toggleChat() {
        chat=!chat
        if(chat && fullscreen) setFullscreen(false) else syncChat(true)
    }
    @Suppress("DEPRECATION")
    private fun setFullscreen(on:Boolean) {
        if(pointerMode) setPointer(false)
        if(custom!=null) exitFullscreen()
        fullscreen=on
        bar.visibility=if(on) View.GONE else View.VISIBLE
        status.visibility=if(on || status.text.isBlank()) View.GONE else View.VISIBLE
        fullscreenButton.text=if(on) "Vollbild aus" else "Vollbild"
        window.decorView.systemUiVisibility=if(on)
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            else 0
        syncChat()
        if(on) web.requestFocus() else menuButton.requestFocus()
        if(on && tv) message("Oben oder OK: Player-Menü • Zurück: Vollbild verlassen")
    }
    private fun showQuality() {
        command("window.streamVaultQualities ? window.streamVaultQualities() : null") { raw ->
            val data=runCatching { JSONObject(raw) }.getOrNull()
            val options=data?.optJSONArray("options")
            if(options==null || options.length()==0) { message("Videoqualität noch nicht verfügbar."); return@command }
            val ids=mutableListOf<String>()
            val labels=mutableListOf<String>()
            for(i in 0 until options.length()) {
                val item=options.optJSONObject(i) ?: continue
                val id=item.optString("id")
                if(id.isBlank() || id in ids) continue
                ids.add(id)
                val label=item.optString("label",id)
                labels.add(when(id.lowercase()) { "auto" -> "Automatisch"; "chunked" -> "Originalqualität (Quelle)"; else -> label })
            }
            if(ids.isEmpty()) { message("Keine Qualitätsstufen verfügbar."); return@command }
            val dialog=AlertDialog.Builder(this).setTitle("Twitch • Videoqualität")
                .setSingleChoiceItems(labels.toTypedArray(),ids.indexOf(data?.optString("current").orEmpty())) { d,i ->
                    command("window.streamVaultQuality ? window.streamVaultQuality("+JSONObject.quote(ids[i])+") : false") { result ->
                        message(if(result=="true") "Qualität angefordert: "+labels[i] else "Qualität nicht verfügbar.")
                    }
                    d.dismiss()
                }.setNegativeButton("Schließen",null).create()
            menuOpen=true
            dialog.setOnDismissListener { menuOpen=false }
            dialog.show()
        }
    }
    private fun showChatWidthAfterMenu() { root.post { if(!isFinishing && !isDestroyed) chooseChatWidth() } }
    private fun playerMenu() {
        if(menuOpen || isFinishing) return
        if(pointerMode) setPointer(false)
        if(custom!=null) exitFullscreen()
        val entries=arrayOf("Play / Pause",if(fullscreen) "Vollbild verlassen" else "Vollbild", "Videoqualität",
            if(chat) "Chat ausblenden" else "Chat einblenden", "Ton an / aus", "Neu laden", "Extern auf Twitch öffnen", "Mauszeiger aktivieren", "Chat-Breite")
        val d=AlertDialog.Builder(this).setTitle(channel+" • Player-Menü").setItems(entries) { _,i ->
            when(i) {
                0 -> command("window.streamVaultToggle && window.streamVaultToggle()")
                1 -> setFullscreen(!fullscreen)
                2 -> showQuality()
                3 -> toggleChat()
                4 -> command("window.streamVaultMute ? window.streamVaultMute() : null") { v ->
                    message(when(v) {"true" -> "Ton aus"; "false" -> "Ton an"; else -> "Player noch nicht bereit"})
                }
                5 -> load()
                6 -> external(Uri.parse("https://www.twitch.tv/"+channel))
                7 -> setPointer(true)
                8 -> showChatWidthAfterMenu()
            }
        }.setNegativeButton("Schließen",null).create()
        menuOpen=true
        d.setOnDismissListener { menuOpen=false }
        d.show()
    }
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
        if(!fullscreen) status.visibility=View.VISIBLE
        web.loadUrl(page+"?channel="+Uri.encode(channel)+"&ui=app&v=064")
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        chatWidth=playerPrefs.getInt("chat_width",22).let { if(it in listOf(22,27,33)) it else 22 }
        channel=intent.getStringExtra("channel").orEmpty()
        if(!channel.matches(Regex("[A-Za-z0-9_]{1,25}"))) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        layout=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.bg) }
        bar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL }
        bar.addView(Ui.action(this,"Zurück") { finish() })
        bar.addView(Ui.label(this,channel,18f,Color.WHITE,true),LinearLayout.LayoutParams(0,-2,1f))
        fullscreenButton=Ui.action(this,"Vollbild") { setFullscreen(!fullscreen) }
        chatButton=Ui.action(this,"Chat an") { toggleChat() }
        menuButton=Ui.action(this,"Menü ⚙") { playerMenu() }
        bar.addView(fullscreenButton); bar.addView(chatButton); bar.addView(menuButton)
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
                    if(allowedPage(Uri.parse(url))) {
                        if(status.text.startsWith("Twitch-Player wird")) { status.text=""; status.visibility=View.GONE }
                        syncChat()
                    }
                }
                override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError) {
                    if(request.isForMainFrame) { status.text="Player-Seite nicht erreichbar. GitHub Pages und Internet prüfen."; if(!fullscreen) status.visibility=View.VISIBLE }
                }
                override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,response:WebResourceResponse) {
                    if(request.isForMainFrame) { status.text="Player-Seite: HTTP "+response.statusCode+". GitHub Pages prüfen."; if(!fullscreen) status.visibility=View.VISIBLE }
                }
            }
            webChromeClient=object:WebChromeClient() {
                override fun onShowCustomView(v:View,c:CustomViewCallback) {
                    if(custom!=null) { c.onCustomViewHidden(); return }
                    if(pointerMode) setPointer(false)
                    custom=v; callback=c; layout.visibility=View.GONE
                    root.addView(v,FrameLayout.LayoutParams(-1,-1))
                    v.requestFocus()
                }
                override fun onHideCustomView() { exitFullscreen() }
            }
        }
        layout.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(layout,FrameLayout.LayoutParams(-1,-1))
        pointerLayer=object:View(this) {
            private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas:Canvas) {
                super.onDraw(canvas)
                if(!pointerMode || web.width<2 || web.height<2) return
                val wp=IntArray(2); val lp=IntArray(2)
                web.getLocationInWindow(wp); getLocationInWindow(lp)
                val x=(wp[0]-lp[0])+pointerX.coerceIn(0f,(web.width-1).toFloat())
                val y=(wp[1]-lp[1])+pointerY.coerceIn(0f,(web.height-1).toFloat())
                val size=Ui.dp(this@TwitchPlayerActivity,23).toFloat()
                val path=Path().apply {
                    moveTo(x,y); lineTo(x+size*0.20f,y+size)
                    lineTo(x+size*0.43f,y+size*0.67f); lineTo(x+size*0.74f,y+size*0.91f)
                    lineTo(x+size*0.90f,y+size*0.71f); lineTo(x+size*0.57f,y+size*0.45f)
                    lineTo(x+size,y+size*0.31f); close()
                }
                paint.style=Paint.Style.FILL; paint.color=Color.WHITE; canvas.drawPath(path,paint)
                paint.style=Paint.Style.STROKE; paint.color=Color.BLACK; paint.strokeWidth=Ui.dp(this@TwitchPlayerActivity,2).toFloat()
                canvas.drawPath(path,paint)
            }
        }.apply {
            isClickable=false; isFocusable=false
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility=View.GONE
        }
        root.addView(pointerLayer,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        load()
        if(tv) menuButton.requestFocus() else web.requestFocus()
    }
    private fun exitFullscreen() {
        val v=custom ?: return
        root.removeView(v); custom=null
        layout.visibility=View.VISIBLE
        val c=callback; callback=null; c?.onCustomViewHidden()
        web.requestFocus()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(pointerMode && !menuOpen) {
            val key=event.keyCode
            if(key in intArrayOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_MENU)) {
                if(event.action==KeyEvent.ACTION_UP && (key==KeyEvent.KEYCODE_BACK || key==KeyEvent.KEYCODE_MENU)) { setPointer(false); return true }
                if(event.action==KeyEvent.ACTION_DOWN) {
                    when(key) {
                        KeyEvent.KEYCODE_DPAD_UP -> movePointer(0f,-1f,event.repeatCount)
                        KeyEvent.KEYCODE_DPAD_DOWN -> movePointer(0f,1f,event.repeatCount)
                        KeyEvent.KEYCODE_DPAD_LEFT -> movePointer(-1f,0f,event.repeatCount)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> movePointer(1f,0f,event.repeatCount)
                        KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER -> if(event.repeatCount==0) clickPointer()
                        KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_MENU -> Unit
                    }
                }
                return true
            }
        }
        if(::web.isInitialized && !menuOpen && event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) {
            when(event.keyCode) {
                KeyEvent.KEYCODE_MENU -> { playerMenu(); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { if(tv) { playerMenu(); return true } }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if(tv && fullscreen && custom==null) { playerMenu(); return true } }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { command("window.streamVaultPlay && window.streamVaultPlay()"); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { web.evaluateJavascript("window.streamVaultToggle && window.streamVaultToggle()",null); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { web.evaluateJavascript("window.streamVaultPause && window.streamVaultPause()",null); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Legacy back navigation")
    override fun onBackPressed() { if(pointerMode) setPointer(false) else if(custom!=null) exitFullscreen() else if(fullscreen) setFullscreen(false) else finish() }
    override fun onResume() { super.onResume(); if(::web.isInitialized) web.onResume() }
    override fun onPause() {
        if(pointerMode) setPointer(false)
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
