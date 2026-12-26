package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.time.LocalDate
import java.util.concurrent.Executors

/** Password protected backup & restore. No plaintext temporary files. */
class SecureBackupActivity:Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private var transfer:BackupLanTransfer?=null
    private var pendingExport:ByteArray?=null
    private var busy=false
    private var transferSession=0
    private lateinit var body:LinearLayout
    private val tv by lazy { Device.isTv(this) }
    private fun dp(n:Int)=Ui.dp(this,n)
    private fun alive()=!isFinishing && !isDestroyed
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        menu()
    }
    private fun screen(title:String) {
        body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(if(tv) 40 else 18),dp(20),dp(if(tv) 40 else 18),dp(16))
            setBackgroundColor(Ui.bg)
        }
        val scroll=ScrollView(this).apply { isFillViewport=true; setBackgroundColor(Ui.bg); addView(body) }
        setContentView(scroll)
        body.addView(Ui.label(this,title,23f,Ui.gold,true))
    }
    private fun note(text:String,color:Int=Ui.muted) {
        body.addView(Ui.label(this,text,if(tv) 16f else 14f,color).apply { setPadding(0,dp(9),0,dp(9)) })
    }
    private fun button(text:String,primary:Boolean=false,action:()->Unit):TextView {
        val b=Ui.action(this,text,primary,action).apply { textSize=if(tv) 18f else 15f; isFocusableInTouchMode=true }
        body.addView(b,LinearLayout.LayoutParams(-1,dp(54)).apply { topMargin=dp(8) })
        return b
    }
    private fun menu(message:String?=null) {
        if(!alive()) return
        busy=false; pendingExport=null
        screen("Datensicherung")
        note("Passwortgeschützte Sicherung von YouTube-API-Schlüssel, Favoriten, Verlauf, Fortschritt, persönlichen Listen, Warteschlange und Einstellungen.")
        note("Twitch-Anmeldung, Sync-Zugangsdaten und Gerätefreigaben werden nicht übertragen.")
        if(message!=null) note(message,Ui.gold)
        val first=button("Sicherung erstellen",true) { passwordDialog(true) { p -> makeBackup(p) } }
        button("Sicherung wiederherstellen") { chooseRestore() }
        button("Zurück") { finish() }
        if(tv) first.requestFocus()
    }
    private fun progress(text:String) {
        busy=true
        screen("Datensicherung")
        note(text)
        val bar=ProgressBar(this)
        body.addView(bar,LinearLayout.LayoutParams(dp(54),dp(54)).apply { gravity=Gravity.CENTER_HORIZONTAL })
    }
    private fun passwordDialog(creating:Boolean,done:(CharArray)->Unit) {
        fun input(h:String)=EditText(this).apply {
            setSingleLine(); hint=h
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters=arrayOf(android.text.InputFilter.LengthFilter(256))
            importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val first=input("Sicherungspasswort")
        val second=input("Passwort wiederholen")
        val layout=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(8),dp(18),dp(8))
            addView(Ui.label(this@SecureBackupActivity,if(creating) "Mindestens 12 Zeichen. Verwende eine lange, einzigartige Passphrase. Ohne sie kann niemand die Datei wiederherstellen." else "Passwort der ursprünglichen Sicherung eingeben.",14f,Ui.muted))
            addView(first)
            if(creating) addView(second)
        }
        val d=AlertDialog.Builder(this).setTitle(if(creating) "Sicherung verschlüsseln" else "Sicherung entschlüsseln")
            .setView(layout).setPositiveButton(if(creating) "Erstellen" else "Prüfen",null)
            .setNegativeButton("Abbrechen") { _,_ -> first.text.clear(); second.text.clear(); menu() }.create()
        d.setOnCancelListener { first.text.clear(); second.text.clear(); menu() }
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p=CharArray(first.text.length) { first.text[it] }
                val again=CharArray(second.text.length) { second.text[it] }
                val acceptable=BackupCrypto.passwordValid(p)
                val matches=!creating || p.contentEquals(again)
                again.fill('\u0000')
                if(!acceptable || !matches) {
                    p.fill('\u0000')
                    if(!acceptable) first.error="12 bis 256 Zeichen erforderlich" else second.error="Passwörter stimmen nicht überein"
                    return@setOnClickListener
                }
                first.text.clear(); second.text.clear(); d.dismiss()
                done(p)
            }
        }
        d.show()
    }
    private fun makeBackup(password:CharArray) {
        progress("Sicherung wird verschlüsselt …")
        worker.execute {
            val result=runCatching {
                val plain=BackupSnapshot.capture(applicationContext)
                try { BackupCrypto.encrypt(plain,password) } finally { plain.fill(0) }
            }
            password.fill('\u0000')
            runOnUiThread {
                if(!alive()) return@runOnUiThread
                result.onSuccess { chooseExport(it) }.onFailure { menu("Sicherung konnte nicht erstellt werden. Keine vorhandenen Daten wurden verändert.") }
            }
        }
    }
    private fun chooseExport(data:ByteArray) {
        busy=false
        pendingExport=data
        screen("Sicherung speichern")
        note("Die verschlüsselte .svb-Datei außerhalb von StreamVault aufbewahren. Bei einer Deinstallation wird der App-Speicher gelöscht.")
        val wlan=button("Auf Smartphone oder PC herunterladen (WLAN)",tv) { startLan(data) }
        val file=button("Als Datei speichern",!tv) {
            val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE,"StreamVault-"+LocalDate.now()+".svb")
            if(runCatching { startActivityForResult(intent,601) }.isFailure)
                note("Kein Dateidialog verfügbar. Nutze den WLAN-Transfer.",Ui.gold)
        }
        button("Abbrechen") { menu() }
        if(tv) wlan.requestFocus() else file.requestFocus()
    }
    private fun chooseRestore() {
        screen("Sicherung auswählen")
        note("Öffne eine verschlüsselte StreamVault-Datei (.svb). Der Inhalt wird vor der Wiederherstellung vollständig geprüft.")
        val wlan=button("Vom Smartphone oder PC übertragen (WLAN)",tv) { startLan(null) }
        val file=button("Sicherungsdatei öffnen",!tv) {
            val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            if(runCatching { startActivityForResult(intent,602) }.isFailure)
                note("Kein Dateidialog verfügbar. Nutze den WLAN-Transfer.",Ui.gold)
        }
        button("Abbrechen") { menu() }
        if(tv) wlan.requestFocus() else file.requestFocus()
    }
    private fun closeTransfer() {
        transferSession++
        transfer?.close(); transfer=null
        handler.removeCallbacksAndMessages(null)
    }
    private fun startLan(export:ByteArray?) {
        closeTransfer()
        val address=BackupLanTransfer.localAddress()
        if(address==null) { note("Keine private IPv4-Netzwerkadresse gefunden. Gerät mit dem Heimnetz verbinden oder Dateidialog verwenden.",Ui.gold); return }
        val session=transferSession
        val t=runCatching {
            BackupLanTransfer.create(address,export) { data ->
                runOnUiThread {
                    if(!alive() || transferSession!=session) return@runOnUiThread
                    closeTransfer()
                    if(data!=null) openEncrypted(data)
                    else if(export!=null) chooseExport(export) else menu("WLAN-Transfer beendet.")
                }
            }
        }.getOrNull()
        if(t==null) { note("Der lokale Transfer konnte nicht gestartet werden.",Ui.gold); return }
        transfer=t
        screen(if(export!=null) "Sicherung herunterladen" else "Sicherung übertragen")
        note("Smartphone und TV müssen im selben vertrauenswürdigen Heimnetz sein. QR-Code mit der Smartphone-Kamera scannen.")
        val qr=runCatching {
            val matrix=QRCodeWriter().encode(t.url,BarcodeFormat.QR_CODE,360,360)
            val colors=IntArray(matrix.width*matrix.height) { p -> if(matrix.get(p%matrix.width,p/matrix.width)) Color.BLACK else Color.WHITE }
            Bitmap.createBitmap(colors,matrix.width,matrix.height,Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if(qr!=null) body.addView(ImageView(this).apply {
            setImageBitmap(qr); scaleType=ImageView.ScaleType.FIT_CENTER; contentDescription="QR-Code zum lokalen Sicherungstransfer"
        },LinearLayout.LayoutParams(dp(if(tv) 200 else 220),dp(if(tv) 200 else 220)).apply { gravity=Gravity.CENTER_HORIZONTAL })
        note(t.url)
        note("Nur verschlüsselte Datei. Das Passwort bleibt am TV. Link endet spätestens nach fünf Minuten.")
        val end=button(if(export!=null) "Transfer beenden" else "Abbrechen") {
            closeTransfer()
            if(export!=null) menu("Transfer beendet. Prüfe, ob die .svb-Datei auf deinem Smartphone gespeichert ist.") else menu()
        }
        end.requestFocus()
        t.start()
        handler.postDelayed({
            if(transferSession==session && alive()) {
                closeTransfer()
                if(export!=null) chooseExport(export) else menu("WLAN-Transfer abgelaufen.")
            }
        },300_000L)
    }
    @Deprecated("Android document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=601 && requestCode!=602) return
        if(resultCode!=RESULT_OK) { menu(); return }
        val uri=data?.data ?: run { menu("Keine Datei ausgewählt."); return }
        if(requestCode==601) {
            val bytes=pendingExport ?: run { menu("Sicherung bitte erneut erstellen."); return }
            progress("Verschlüsselte Datei wird gespeichert …")
            worker.execute {
                val result=runCatching { contentResolver.openOutputStream(uri,"wt")?.use { it.write(bytes) } ?: error("Datei nicht verfügbar") }
                runOnUiThread { if(alive()) { if(result.isSuccess) menu("Sicherung gespeichert. Passwort und Datei sicher verwahren.") else chooseExport(bytes) } }
            }
        } else {
            progress("Sicherungsdatei wird gelesen …")
            worker.execute {
                val result=runCatching { contentResolver.openInputStream(uri)?.use { BackupCrypto.readBounded(it) } ?: error("Datei nicht verfügbar") }
                runOnUiThread { if(alive()) result.onSuccess { openEncrypted(it) }.onFailure { menu("Sicherungsdatei konnte nicht gelesen werden.") } }
            }
        }
    }
    private fun openEncrypted(bytes:ByteArray) {
        if(!BackupCrypto.hasHeader(bytes)) { menu("Keine unterstützte StreamVault-Sicherung (.svb)."); return }
        busy=false
        passwordDialog(false) { pass ->
            progress("Passwort und Sicherung werden geprüft …")
            worker.execute {
                val result=runCatching {
                    val plain=BackupCrypto.decrypt(bytes,pass)
                    try { BackupSnapshot.parse(plain) } finally { plain.fill(0) }
                }
                pass.fill('\u0000')
                runOnUiThread {
                    if(!alive()) return@runOnUiThread
                    result.onSuccess { confirmRestore(it) }.onFailure {
                        busy=false
                        AlertDialog.Builder(this).setTitle("Sicherung nicht lesbar")
                            .setMessage("Falsches Passwort oder beschädigte bzw. nicht unterstützte Datei. Deine aktuellen Daten wurden nicht verändert.")
                            .setPositiveButton("Erneut versuchen") { _,_ -> openEncrypted(bytes) }
                            .setNegativeButton("Abbrechen") { _,_ -> menu() }.setOnCancelListener { menu() }.show()
                    }
                }
            }
        }
    }
    private fun confirmRestore(snapshot:Map<String,Map<String,Any>>) {
        busy=false
        val key=if(snapshot.getValue("youtube_settings").containsKey("api_key")) "enthalten" else "nicht enthalten"
        val current=BackupSnapshot.sections.sumOf { getSharedPreferences(it,MODE_PRIVATE).all.size }
        AlertDialog.Builder(this).setTitle("Sicherung übernehmen?")
            .setMessage("YouTube-API-Schlüssel: "+key+"\nGronkh.tv-Videos: "+snapshot.getValue("library").size+"\nYouTube-Einträge: "+snapshot.getValue("youtube_library").size+
                "\n\n"+(if(current>0) "Vorhandene Daten in den gesicherten Bereichen werden durch den Sicherungsstand ersetzt. " else "")+
                "Twitch-Anmeldung und bestehende Sync-Zugangsdaten bleiben unverändert. Automatischer Sync wird pausiert.")
            .setPositiveButton("Wiederherstellen") { _,_ ->
                if(SyncTools.syncInProgress()) { menu("Der Bibliotheksabgleich läuft noch. Bitte danach erneut versuchen."); return@setPositiveButton }
                progress("Sicherung wird wiederhergestellt …")
                worker.execute {
                    val result=runCatching {
                        // Pause auto-sync before resuming the parent activity, but preserve credentials/baseline.
                        val settings=getSharedPreferences("sync",MODE_PRIVATE)
                        if(settings.getBoolean("auto",false)) check(settings.edit().putBoolean("auto",false).commit())
                        BackupSnapshot.restore(applicationContext,snapshot)
                    }
                    runOnUiThread { if(alive()) menu(if(result.isSuccess) "Wiederherstellung erfolgreich. Du kannst StreamVault jetzt wie gewohnt nutzen." else "Wiederherstellung fehlgeschlagen. Prüfe den Gerätespeicher und versuche es erneut.") }
                }
            }.setNegativeButton("Abbrechen") { _,_ -> menu() }.setOnCancelListener { menu() }.show()
    }
    @Deprecated("Legacy Back")
    override fun onBackPressed() {
        if(busy) return
        if(transfer!=null) { closeTransfer(); menu(); return }
        finish()
    }
    override fun onStop() {
        if(transfer!=null) { closeTransfer(); menu("WLAN-Transfer beendet.") }
        super.onStop()
    }
    override fun onDestroy() {
        closeTransfer(); worker.shutdown(); pendingExport=null
        super.onDestroy()
    }
}
