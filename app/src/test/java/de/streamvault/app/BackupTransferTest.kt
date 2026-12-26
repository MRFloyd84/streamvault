package de.streamvault.app

import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class BackupTransferTest {
    private fun connection(url:String)= (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
        connectTimeout=3000; readTimeout=5000; instanceFollowRedirects=false
    }
    @Test fun protectedLocalDownloadAndUploadOnlyTransferCiphertext() {
        val address=BackupLanTransfer.localAddress()
        assumeNotNull(address)
        val file=BackupCrypto.encrypt("private backup test".toByteArray(),"long test password only".toCharArray())
        val download=BackupLanTransfer.create(address!!,file) {}
        download.use {
            it.start()
            val denied=connection(it.url.substringBeforeLast("/")+"/wrong-token/download")
            try { assertEquals(404,denied.responseCode) } finally { denied.disconnect() }
            val valid=connection(it.url+"/download")
            try { assertEquals(200,valid.responseCode); assertArrayEquals(file,valid.inputStream.use { stream -> stream.readBytes() }) }
            finally { valid.disconnect() }
        }
        val latch=CountDownLatch(1)
        val result=AtomicReference<ByteArray?>()
        val upload=BackupLanTransfer.create(address,null) { data -> result.set(data); latch.countDown() }
        upload.use {
            it.start()
            val url=URL(it.url+"/upload")
            java.net.Socket().use { socket ->
                socket.connect(java.net.InetSocketAddress(address,url.port),3000); socket.soTimeout=5000
                val header="POST "+url.path+" HTTP/1.1\r\nHost: "+url.authority+"\r\nOrigin: "+it.url.substringBeforeLast("/")+
                    "\r\nContent-Type: application/octet-stream\r\nContent-Length: "+file.size+"\r\nConnection: close\r\n\r\n"
                socket.getOutputStream().apply { write(header.toByteArray(Charsets.US_ASCII)); write(file); flush() }
                assertTrue(socket.getInputStream().readBytes().toString(Charsets.UTF_8).startsWith("HTTP/1.1 200"))
            }
            assertTrue(latch.await(5,TimeUnit.SECONDS))
            assertArrayEquals(file,result.get())
        }
    }
}
