package de.streamvault.app

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import coil.load
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var more: Button
    private lateinit var scroll: ScrollView
    private var page = 1
    private var query = ""
    private var loading = false
    private val bg = Color.rgb(16,21,29)
    private val gold = Color.rgb(216,180,119)
    private val prefs by lazy { getSharedPreferences("progress",MODE_PRIVATE) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun label(text: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(16),dp(12),dp(16),0) }
        root.addView(label("STREAMVAULT",26f,gold).apply { setTypeface(null,Typeface.BOLD) })
        root.addView(label("Gronkh.tv • Inoffizieller Client",12f,Color.LTGRAY))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        search = EditText(this).apply { hint = "Streams durchsuchen"; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH; textSize = 16f }
        bar.addView(search,LinearLayout.LayoutParams(0,dp(52),1f))
        val go = Button(this).apply { text = "Suchen"; setOnClickListener { startSearch() } }
        bar.addView(go); root.addView(bar)
        search.setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_SEARCH) { startSearch(); true } else false }
        val archive = Button(this).apply { text = "Neueste Streams / Aktualisieren"; setOnClickListener { if (!loading) { search.setText(""); query=""; load(true) } } }
        root.addView(archive)
        status = label("Archiv wird geladen …",14f,Color.LTGRAY); root.addView(status)
        scroll = ScrollView(this).apply { isFillViewport = true }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        more = Button(this).apply { text = "Weitere Videos"; visibility = View.GONE; setOnClickListener { load(false) } }
        root.addView(more)
        setContentView(root)
        load(true)
    }
    private fun startSearch() {
        if (loading) return
        query = search.text.toString().trim()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken,0)
        search.clearFocus()
        load(true)
    }
    private fun load(reset: Boolean) {
        if (loading) return
        if (reset) { page=1; list.removeAllViews(); scroll.scrollTo(0,0) }
        loading=true; more.isEnabled=false; status.text="Lade Seite ${page} …"
        val requestedPage = page
        val term = query
        worker.execute {
            val result = runCatching { GronkhApi.archive(term,requestedPage) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                loading=false; more.isEnabled=true
                result.onSuccess { data ->
                    data.videos.forEach { addVideo(it) }
                    status.text = if (list.childCount==0) "Keine Videos gefunden." else "${list.childCount} Videos • " + if (term.isBlank()) "Archiv" else term
                    more.visibility = if (data.hasNext && data.videos.isNotEmpty()) View.VISIBLE else View.GONE
                    page=requestedPage+1
                }.onFailure { error ->
                    status.text="Laden fehlgeschlagen: ${error.message ?: "Unbekannter Fehler"}. Bitte erneut versuchen."
                    more.text="Erneut versuchen"; more.visibility=View.VISIBLE
                }
                if (result.isSuccess) more.text="Weitere Videos"
            }
        }
    }
    private fun addVideo(video: Video) {
        val card = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(12),dp(12),dp(12)); setBackgroundColor(Color.rgb(28,36,47))
            isFocusable=true; isClickable=true
            setOnClickListener {
                startActivity(Intent(this@MainActivity,PlayerActivity::class.java).putExtra("id",video.id).putExtra("title",video.title).putExtra("playlist",video.playlist))
            }
        }
        val image = ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.DKGRAY); contentDescription=null }
        if (video.thumbnail.isNotBlank()) image.load(video.thumbnail) { crossfade(true) }
        card.addView(image,LinearLayout.LayoutParams(-1,dp(180)))
        card.addView(label(video.title,18f).apply { setPadding(0,dp(8),0,dp(4)); setTypeface(null,Typeface.BOLD) })
        val resume = prefs.getLong(video.id,0L)
        val mins=video.seconds/60
        val info = if (mins>0) "${mins/60} h ${mins%60} min" else "Video"
        card.addView(label(info + if(resume>10000) "  •  Fortsetzen bei ${resume/60000} min" else "  •  Ansehen",13f,gold))
        list.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(12) })
    }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}
