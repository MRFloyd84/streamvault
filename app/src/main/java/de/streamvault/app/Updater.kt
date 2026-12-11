package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class Updater(private val activity:Activity) {
    companion object {
        private val executor=Executors.newSingleThreadExecutor()
        private val client=OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS)
            .readTimeout(45,TimeUnit.SECONDS).callTimeout(180,TimeUnit.SECONDS)
            .followSslRedirects(false).build()
        private const val repo="MRFloyd84/streamvault"
        private const val maxBytes=100L*1024*1024
    }
    private data class Release(val tag:String,val notes:String,val url:String,val sha:String,val size:Long)
    private var busy=false
    private var checked=false
    private var pending:File?=null
    private val preferences by lazy { activity.getSharedPreferences("updates",Activity.MODE_PRIVATE) }
    private fun alive()=!activity.isFinishing && !activity.isDestroyed
    private fun toast(text:String) { if(alive()) Toast.makeText(activity,text,Toast.LENGTH_LONG).show() }
    private fun version(tag:String):List<Int>? {
        val match=Regex("^v?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})$").matchEntire(tag) ?: return null
        return match.groupValues.drop(1).map { it.toInt() }
    }
    private fun newer(tag:String,current:String):Boolean {
        val a=version(tag) ?: return false
        val b=version(current) ?: return false
        for(i in 0..2) if(a[i]!=b[i]) return a[i]>b[i]
        return false
    }
    @Suppress("DEPRECATION")
    private fun installed():PackageInfo = activity.packageManager.getPackageInfo(activity.packageName,signatureFlag())
    private fun signatureFlag()=if(Build.VERSION.SDK_INT>=28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    private fun certs(p:PackageInfo):Set<String> {
        val sigs=if(Build.VERSION.SDK_INT>=28) p.signingInfo?.apkContentsSigners else p.signatures
        return sigs.orEmpty().map { sha(it.toByteArray()) }.toSet()
    }
    @Suppress("DEPRECATION")
    private fun code(p:PackageInfo)=if(Build.VERSION.SDK_INT>=28) p.longVersionCode else p.versionCode.toLong()
    private fun sha(bytes:ByteArray)=hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes:ByteArray)=bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun latest():Release? {
        val request=Request.Builder().url("https://api.github.com/repos/"+repo+"/releases/latest")
            .header("Accept","application/vnd.github+json").header("User-Agent","StreamVault-Updater").build()
        return client.newCall(request).execute().use { r ->
            if(r.code==404) throw IOException("Noch kein öffentliches Release verfügbar.")
            if(!r.isSuccessful) throw IOException("GitHub: HTTP "+r.code)
            val root=JSONObject(r.body?.string().orEmpty())
            if(root.optBoolean("draft") || root.optBoolean("prerelease")) return@use null
            val tag=root.getString("tag_name")
            if(!newer(tag,installed().versionName.orEmpty())) return@use null
            val assets=root.getJSONArray("assets")
            for(i in 0 until assets.length()) {
                val asset=assets.getJSONObject(i)
                if(asset.optString("name")!="streamvault.apk" || asset.optString("state")!="uploaded") continue
                val url="https://github.com/"+repo+"/releases/download/"+tag+"/streamvault.apk"
                val hash=asset.optString("digest").removePrefix("sha256:").lowercase()
                val size=asset.optLong("size")
                if(asset.optString("browser_download_url")!=url || !hash.matches(Regex("[a-f0-9]{64}")) || size !in 1..maxBytes)
                    throw IOException("Release enthält keine gültigen Prüfdaten.")
                return@use Release(tag,root.optString("body").take(4000),url,hash,size)
            }
            throw IOException("Signierte Release-APK fehlt.")
        }
    }
    fun onResume() {
        val file=pending
        if(file!=null) {
            pending=null
            if(activity.packageManager.canRequestPackageInstalls()) install(file)
            else toast("Installation nicht erlaubt. Du kannst es erneut versuchen.")
            return
        }
        if(!checked) {
            checked=true
            val last=preferences.getLong("last",0)
            if(System.currentTimeMillis()-last>=12*60*60*1000L) check(false)
        }
    }
    fun check(manual:Boolean=true) {
        if(busy) { if(manual) toast("Update-Prüfung läuft bereits."); return }
        busy=true
        if(manual) toast("Prüfe GitHub Releases …")
        executor.execute {
            val result=runCatching { latest() }
            activity.runOnUiThread {
                busy=false
                if(!alive()) return@runOnUiThread
                preferences.edit().putLong("last",System.currentTimeMillis()).apply()
                result.onSuccess { release ->
                    if(release==null) { if(manual) toast("Du hast die aktuelle Version."); return@onSuccess }
                    if(!activity.hasWindowFocus() && !manual) {
                        preferences.edit().remove("last").apply()
                        return@onSuccess
                    }
                    val notes=release.notes.ifBlank { "Neue Version verfügbar." }
                    AlertDialog.Builder(activity).setTitle("StreamVault "+release.tag)
                        .setMessage(notes+"\n\nDownload: "+(release.size/1024/1024)+" MB\nInstallation wird von Android bestätigt.")
                        .setPositiveButton("Download & installieren") { _,_ -> download(release) }
                        .setNegativeButton("Später",null).show()
                }.onFailure { if(manual) toast(it.message ?: "Update-Prüfung fehlgeschlagen.") }
            }
        }
    }
    private fun download(release:Release) {
        if(busy) return
        busy=true
        toast("Update wird heruntergeladen und geprüft …")
        executor.execute {
            val result=runCatching {
                val dir=File(activity.cacheDir,"updates").apply { mkdirs() }
                val temp=File(dir,"download-part.apk")
                val dest=File(dir,"streamvault.apk")
                temp.delete()
                try {
                    val digest=MessageDigest.getInstance("SHA-256")
                    var total=0L
                    client.newCall(Request.Builder().url(release.url).build()).execute().use { r ->
                        if(!r.isSuccessful || !r.request.url.isHttps) throw IOException("Download: HTTP "+r.code)
                        val body=r.body ?: throw IOException("Leere APK")
                        body.byteStream().use { input ->
                            temp.outputStream().use { output ->
                                val buffer=ByteArray(32768)
                                while(true) {
                                    val count=input.read(buffer)
                                    if(count<0) break
                                    total+=count
                                    if(total>release.size || total>maxBytes) throw IOException("Datei zu groß")
                                    digest.update(buffer,0,count); output.write(buffer,0,count)
                                }
                            }
                        }
                    }
                    if(total!=release.size || hex(digest.digest())!=release.sha) throw IOException("SHA-256-Prüfung fehlgeschlagen")
                    val info=activity.packageManager.getPackageArchiveInfo(temp.absolutePath,signatureFlag()) ?: throw IOException("Ungültige APK")
                    val current=installed()
                    if(info.packageName!=activity.packageName || code(info)<=code(current) || info.versionName!=release.tag.removePrefix("v"))
                        throw IOException("Paket oder Version stimmt nicht")
                    val installedCerts=certs(current).ifEmpty {
                        @Suppress("DEPRECATION")
                        activity.packageManager.getPackageInfo(activity.packageName,PackageManager.GET_SIGNATURES)
                            .signatures.orEmpty().map { sha(it.toByteArray()) }.toSet()
                    }
                    val archiveCerts=certs(info).ifEmpty {
                        @Suppress("DEPRECATION")
                        activity.packageManager.getPackageArchiveInfo(temp.absolutePath,PackageManager.GET_SIGNATURES)
                            ?.signatures.orEmpty().map { sha(it.toByteArray()) }.toSet()
                    }
                    // Some Android versions return no signing information for APK archives.
                    // Never treat unavailable information as a proven mismatch.
                    // Android's package installer always verifies the APK and update signer.
                    if(installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() && archiveCerts!=installedCerts)
                        throw IOException("APK-Signatur stimmt nicht mit der installierten App überein. Update abgebrochen.")
                    if(installedCerts.isEmpty() || archiveCerts.isEmpty())
                        android.util.Log.i("StreamVaultUpdater","Archive signing metadata unavailable; Android installer will verify the signature.")
                    dest.delete()
                    if(!temp.renameTo(dest)) throw IOException("APK konnte nicht gespeichert werden")
                    dest
                } finally { temp.delete() }
            }
            activity.runOnUiThread {
                busy=false
                if(!alive()) return@runOnUiThread
                result.onSuccess { install(it) }.onFailure { toast(it.message ?: "Download fehlgeschlagen.") }
            }
        }
    }
    private fun install(file:File) {
        if(!activity.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(activity).setTitle("Installation erlauben")
                .setMessage("Android benötigt die Erlaubnis, Updates aus StreamVault zu installieren.")
                .setPositiveButton("Einstellungen") { _,_ ->
                    pending=file
                    runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.packageName))) }
                        .onFailure { pending=null; toast("Bitte erlaube die Installation in den Android-Einstellungen.") }
                }.setNegativeButton("Abbrechen",null).show()
            return
        }
        runCatching {
            val uri=FileProvider.getUriForFile(activity,activity.packageName+".updates",file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { toast("Paketinstaller nicht verfügbar: "+it.message) }
    }
}
