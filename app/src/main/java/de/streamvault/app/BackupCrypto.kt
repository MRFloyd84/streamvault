package de.streamvault.app

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Portable v1 format: SVB1 | random salt(16) | nonce(12) | AES-GCM ciphertext/tag.
 * The header is authenticated. Fixed work factor prevents attacker-selected KDF costs.
 */
object BackupCrypto {
    private val MAGIC="SVB1".toByteArray(Charsets.US_ASCII)
    private const val SALT=16
    private const val NONCE=12
    private const val HEADER=4+SALT+NONCE
    private const val TAG=16
    const val MAX_PLAIN=16*1024*1024
    const val MAX_FILE=MAX_PLAIN+HEADER+TAG
    private val random=SecureRandom()
    fun passwordValid(password:CharArray)=password.size in 12..256 && password.any { !it.isWhitespace() }
    fun hasHeader(bytes:ByteArray)=bytes.size in (HEADER+TAG+1)..MAX_FILE &&
        MAGIC.indices.all { bytes[it]==MAGIC[it] }

    private fun cipher(mode:Int,password:CharArray,header:ByteArray):Cipher {
        val spec=PBEKeySpec(password,header.copyOfRange(4,4+SALT),600_000,256)
        val secret=try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode,SecretKeySpec(secret,"AES"),GCMParameterSpec(128,header.copyOfRange(4+SALT,HEADER)))
                updateAAD(header)
            }
        } finally { secret.fill(0) }
    }
    fun encrypt(plain:ByteArray,password:CharArray):ByteArray {
        require(passwordValid(password)) { "Mindestens 12 Zeichen benötigt." }
        require(plain.size in 1..MAX_PLAIN) { "Sicherung zu groß oder leer." }
        val header=ByteArray(HEADER).also { random.nextBytes(it); MAGIC.copyInto(it) }
        return header+cipher(Cipher.ENCRYPT_MODE,password,header).doFinal(plain)
    }
    fun decrypt(file:ByteArray,password:CharArray):ByteArray {
        require(hasHeader(file)) { "Keine unterstützte StreamVault-Sicherung." }
        require(passwordValid(password)) { "Ungültiges Sicherungspasswort." }
        val header=file.copyOfRange(0,HEADER)
        return cipher(Cipher.DECRYPT_MODE,password,header).doFinal(file,HEADER,file.size-HEADER)
    }
    fun readBounded(input:InputStream):ByteArray {
        val out=ByteArrayOutputStream()
        val block=ByteArray(8192)
        while(true) {
            val n=input.read(block)
            if(n<0) break
            if(n==0) continue
            require(out.size()+n<=MAX_FILE) { "Sicherungsdatei zu groß." }
            out.write(block,0,n)
        }
        return out.toByteArray()
    }
}
