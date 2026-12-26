package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

/** One shared setup screen; the QR contains only a public help URL, never a secret. */
object YoutubeKeyDialog {
    private const val GUIDE="https://github.com/MRFloyd84/streamvault/blob/main/API-SETUP.md"
    fun show(activity:Activity, library:YoutubeLibrary, changed:()->Unit) {
        fun dp(n:Int)=Ui.dp(activity,n)
        val tv=Device.isTv(activity)
        val input=EditText(activity).apply {
            setSingleLine()
            hint="API-Schlüssel (AIza…)"
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val message=Ui.label(activity,"",13f,Ui.muted)
        val body=LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),dp(8),dp(20),dp(10))
            addView(Ui.label(activity,"Einmalig einrichten: öffne die Anleitung, erstelle deinen Google-Schlüssel und füge ihn hier ein.",15f))
            if(tv) {
                val qr=ImageView(activity).apply {
                    setImageResource(R.drawable.youtube_api_setup_qr)
                    contentDescription="QR-Code zur StreamVault-Einrichtungsanleitung"
                    scaleType=ImageView.ScaleType.FIT_CENTER
                }
                addView(qr,LinearLayout.LayoutParams(dp(160),dp(160)).apply { gravity=Gravity.CENTER_HORIZONTAL; topMargin=dp(8) })
                addView(Ui.label(activity,"Mit der Smartphone-Kamera scannen. Den Schlüssel mit der Google-TV-Fernbedienungs-App einfügen.",13f,Ui.muted))
            }
            addView(Ui.action(activity,"Anleitung öffnen") {
                if(runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(GUIDE))) }.isFailure)
                    Toast.makeText(activity,"Anleitung am Smartphone öffnen (QR-Code).",Toast.LENGTH_LONG).show()
            },LinearLayout.LayoutParams(-1,dp(48)).apply { topMargin=dp(6) })
            addView(input)
            addView(message)
            addView(Ui.label(activity,"Der Schlüssel wird erst nach erfolgreicher Prüfung lokal gespeichert.",12f,Ui.muted))
        }
        val scroll=ScrollView(activity).apply { addView(body); isFillViewport=true }
        val dialog=AlertDialog.Builder(activity).setTitle("Playlists & Archiv freischalten").setView(scroll)
            .setPositiveButton("Prüfen & speichern",null)
            .setNegativeButton("Abbrechen",null)
            .apply { if(library.apiKey().isNotBlank()) setNeutralButton("Entfernen") { _,_ -> library.setApiKey(""); changed() } }
            .create()
        dialog.setOnShowListener {
            val save=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            save.setOnClickListener {
                val key=input.text.toString().trim()
                if(!YoutubeApi.validKeyFormat(key)) {
                    input.error="Bitte den vollständigen API-Schlüssel einfügen."
                    input.requestFocus()
                    return@setOnClickListener
                }
                save.isEnabled=false; input.isEnabled=false
                message.text="Google-Schlüssel wird geprüft …"
                Thread({
                    val result=runCatching { YoutubeApi.validateKey(key) }
                    activity.runOnUiThread {
                        if(activity.isDestroyed || activity.isFinishing || !dialog.isShowing) return@runOnUiThread
                        save.isEnabled=true; input.isEnabled=true
                        if(result.isSuccess) {
                            library.setApiKey(key)
                            dialog.dismiss()
                            Toast.makeText(activity,"YouTube-Verbindung erfolgreich.",Toast.LENGTH_SHORT).show()
                            changed()
                        } else {
                            message.text=result.exceptionOrNull()?.message ?: "Schlüssel konnte nicht geprüft werden."
                            input.requestFocus()
                        }
                    }
                },"youtube-api-key-check").start()
            }
        }
        dialog.show()
    }
}
