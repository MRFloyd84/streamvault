package de.streamvault.app

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Temporary private-network handoff. HTTP carries only password-encrypted .svb
 * files; the password never leaves the TV. No arbitrary routes or filesystem access. */
class BackupLanTransfer private constructor(
    private val listener:ServerSocket,
    private val encrypted:ByteArray?,
    private val finished:(ByteArray?)->Unit
):AutoCloseable {
    private val token=ByteArray(18).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
    private val authority=listener.inetAddress.hostAddress+":"+listener.localPort
    private val origin="http://"+authority
    private val path="/"+token
    val url=origin+path
    private val closed=AtomicBoolean(false)
    private val deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(5)
    @Volatile private var active:Socket?=null
    private val worker=Thread({
        var received:ByteArray?=null
        try {
            while(!closed.get() && System.nanoTime()<deadline && received==null) {
                val s=try { listener.accept() } catch(_:SocketTimeoutException) { continue }
                active=s
                try { s.use { sock -> received=handle(sock) } } catch(_:Exception) { /* No request content logged. */ }
                finally { active=null }
            }
        } catch(_:Exception) { /* Closed or unavailable. */ }
        finally {
            val cancelled=closed.get()
            close()
            if(!cancelled) finished(received)
        }
    },"streamvault-backup-lan").apply { isDaemon=true }
    fun start() { worker.start() }
    override fun close() {
        if(closed.compareAndSet(false,true)) {
            runCatching { listener.close() }
            runCatching { active?.close() }
        }
    }
    private fun checkDeadline() { require(!closed.get() && System.nanoTime()<deadline) }
    private fun line(input:InputStream,max:Int):String {
        val out=ByteArrayOutputStream()
        while(out.size()<=max) {
            checkDeadline()
            val n=input.read(); require(n>=0)
            if(n==10) {
                val raw=out.toByteArray()
                require(raw.isNotEmpty() && raw.last()==13.toByte())
                return String(raw,0,raw.size-1,Charsets.US_ASCII)
            }
            require(n==13 || n in 32..126)
            out.write(n)
        }
        error("Request too large")
    }
    private fun response(s:Socket,code:String,type:String,body:ByteArray,attachment:Boolean=false) {
        val extra=if(attachment) "Content-Disposition: attachment; filename=\"streamvault-backup.svb\"\r\n" else ""
        val header="HTTP/1.1 "+code+"\r\nContent-Type: "+type+"\r\nContent-Length: "+body.size+
            "\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"+
            "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n"+extra+"\r\n"
        s.getOutputStream().apply { write(header.toByteArray(Charsets.US_ASCII)); write(body); flush() }
    }
    private fun handle(s:Socket):ByteArray? {
        require(s.inetAddress is Inet4Address && s.inetAddress.isSiteLocalAddress)
        s.soTimeout=5000
        val input=BufferedInputStream(s.getInputStream())
        val request=line(input,2048).split(" ")
        require(request.size==3 && request[2] in listOf("HTTP/1.0","HTTP/1.1"))
        val headers=linkedMapOf<String,String>()
        var count=0
        while(true) {
            val l=line(input,2048); count+=l.length+2; require(count<=8192)
            if(l.isEmpty()) break
            val split=l.indexOf(':'); require(split>0)
            val key=l.substring(0,split).lowercase(java.util.Locale.ROOT)
            require(key.matches(Regex("[a-z0-9-]+")) && !headers.containsKey(key))
            headers[key]=l.substring(split+1).trim()
        }
        if(headers["host"]!=authority || headers.containsKey("transfer-encoding")) {
            response(s,"403 Forbidden","text/plain","Nicht erlaubt".toByteArray()); return null
        }
        val method=request[0]; val target=request[1]
        if(method=="GET" && target==path) {
            response(s,"200 OK","text/html; charset=utf-8",page().toByteArray(Charsets.UTF_8)); return null
        }
        if(method=="GET" && target==path+"/download" && encrypted!=null) {
            response(s,"200 OK","application/octet-stream",encrypted,true); return null
        }
        if(method=="POST" && target==path+"/upload" && encrypted==null &&
            headers["origin"]==origin && headers["content-type"]=="application/octet-stream") {
            val size=headers["content-length"]?.toIntOrNull() ?: 0
            if(size !in 49..BackupCrypto.MAX_FILE) {
                response(s,"400 Bad Request","text/plain","Ungültige Dateigröße".toByteArray(Charsets.UTF_8)); return null
            }
            val file=ByteArray(size); var offset=0
            while(offset<size) {
                checkDeadline()
                val n=input.read(file,offset,minOf(8192,size-offset)); require(n>0); offset+=n
            }
            if(!BackupCrypto.hasHeader(file)) {
                response(s,"400 Bad Request","text/plain","Keine StreamVault-Sicherung (.svb)".toByteArray(Charsets.UTF_8)); return null
            }
            response(s,"200 OK","text/plain; charset=utf-8","Datei übertragen. Passwort jetzt am Fernseher eingeben.".toByteArray(Charsets.UTF_8))
            return file
        }
        response(s,"404 Not Found","text/plain","Nicht verfügbar".toByteArray(Charsets.UTF_8)); return null
    }
    private fun page():String {
        val content=if(encrypted!=null) """
            <p>Speichere die verschlüsselte Datei auf deinem Gerät. Das Passwort brauchst du später zur Wiederherstellung.</p>
            <a class="button" href="$path/download" download="streamvault-backup.svb">Sicherung herunterladen</a>
            <p>Kontrolliere, dass die Datei in deinen Downloads liegt. Danach kannst du den Transfer am TV beenden.</p>
        """ else """
            <p>Wähle deine verschlüsselte StreamVault-Sicherung (.svb). Gib das Passwort danach ausschließlich am Fernseher ein.</p>
            <input id="file" type="file" accept=".svb,application/octet-stream">
            <button id="send">Datei übertragen</button><p id="status" role="status"></p>
            <script>
            const file=document.getElementById('file'),send=document.getElementById('send'),status=document.getElementById('status');
            send.onclick=async()=>{
              const f=file.files[0]; if(!f){status.textContent='Bitte Sicherungsdatei auswählen.';return;}
              if(f.size<49||f.size>${BackupCrypto.MAX_FILE}){status.textContent='Dateigröße ungültig.';return;}
              send.disabled=true; status.textContent='Übertrage…';
              try{
                const r=await fetch('$path/upload',{method:'POST',headers:{'Content-Type':'application/octet-stream'},body:f});
                status.textContent=await r.text(); if(!r.ok)send.disabled=false;
              }catch(e){status.textContent='Transfer fehlgeschlagen. Prüfe die Verbindung.';send.disabled=false;}
            };
            </script>
        """
        return """<!doctype html><html lang="de"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>StreamVault Sicherung</title><style>body{background:#101820;color:#eee;font:18px system-ui;margin:0;padding:24px;max-width:640px;margin-inline:auto}h1{color:#deb979;font-size:26px}p{line-height:1.55}.button,button{display:block;color:#101820;background:#deb979;border:0;border-radius:12px;padding:15px;text-align:center;text-decoration:none;font:bold 17px system-ui;margin:16px 0;width:100%;box-sizing:border-box}input{width:100%;margin:12px 0}#status{color:#deb979}</style>
            <h1>StreamVault Sicherung</h1>$content</html>""".trimIndent()
    }
    companion object {
        fun localAddress():InetAddress? = runCatching {
            val interfaces=NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            interfaces.filter { it.isUp && !it.isLoopback && !it.isVirtual &&
                !it.name.startsWith("tun") && !it.name.startsWith("ppp") }
                .sortedBy { if(it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()
        fun create(address:InetAddress,encrypted:ByteArray?,finished:(ByteArray?)->Unit):BackupLanTransfer {
            require(address is Inet4Address && address.isSiteLocalAddress)
            require(encrypted==null || BackupCrypto.hasHeader(encrypted))
            val listener=ServerSocket()
            try { listener.bind(InetSocketAddress(address,0),4); listener.soTimeout=1000 }
            catch(e:Exception) { listener.close(); throw e }
            return BackupLanTransfer(listener,encrypted,finished)
        }
    }
}
