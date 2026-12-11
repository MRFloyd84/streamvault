package de.streamvault.app

import android.app.Activity
import android.content.Intent
import android.widget.Toast

object BackupTools {
    fun pick(activity:Activity,restore:Boolean) {
        val intent=Intent(if(restore) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/json").addCategory(Intent.CATEGORY_OPENABLE)
        if(!restore) intent.putExtra(Intent.EXTRA_TITLE,"streamvault-backup.json")
        runCatching { activity.startActivityForResult(intent,if(restore) 202 else 201) }.onFailure {
            Toast.makeText(activity,"Kein Android-Dateidialog verfügbar. Alternativ die HTTPS-Synchronisation verwenden.",Toast.LENGTH_LONG).show()
        }
    }
    fun result(activity:Activity,request:Int,result:Int,data:Intent?,refresh:()->Unit):Boolean {
        if(request!=201 && request!=202) return false
        if(result!=Activity.RESULT_OK) return true
        val uri=data?.data ?: return true
        val lib=Library(activity)
        val r=runCatching {
            if(request==201) {
                val out=activity.contentResolver.openOutputStream(uri) ?: error("Datei nicht verfügbar")
                out.use { it.write(lib.export().toByteArray(Charsets.UTF_8)) }
            } else {
                val input=activity.contentResolver.openInputStream(uri) ?: error("Datei nicht verfügbar")
                val bytes=input.use { stream ->
                    val buffer=java.io.ByteArrayOutputStream()
                    val block=ByteArray(8192)
                    while(true) { val n=stream.read(block); if(n<0) break; buffer.write(block,0,n); require(buffer.size()<=4*1024*1024) }
                    buffer.toByteArray()
                }
                lib.restore(bytes.toString(Charsets.UTF_8))
            }
        }
        Toast.makeText(activity,if(r.isSuccess) "Bibliothek erfolgreich verarbeitet" else "Fehler: "+r.exceptionOrNull()?.message,Toast.LENGTH_LONG).show()
        if(r.isSuccess) refresh()
        return true
    }
}
