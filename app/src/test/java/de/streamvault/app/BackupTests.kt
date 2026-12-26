package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import javax.crypto.AEADBadTagException
import java.io.ByteArrayInputStream

class BackupTests {
    private val password="a long test-only backup password".toCharArray()
    private val demoKey="TEST_ONLY_KEY_NOT_A_REAL_CREDENTIAL_01234"
    private fun emptySections()=JSONObject().apply { BackupSnapshot.sections.forEach { put(it,JSONObject()) } }
    private fun payload(groups:JSONObject)=JSONObject().put("format",1).put("sections",groups).toString().toByteArray()
    @Test fun encryptedContainerRoundTripAndRandomness() {
        val sections=emptySections()
        sections.getJSONObject("youtube_settings").put("api_key",demoKey).put("external",true)
        val plain=payload(sections)
        val a=BackupCrypto.encrypt(plain,password)
        val b=BackupCrypto.encrypt(plain,password)
        assertTrue(BackupCrypto.hasHeader(a))
        assertFalse(a.contentEquals(b))
        assertFalse(a.toString(Charsets.ISO_8859_1).contains(demoKey))
        assertArrayEquals(plain,BackupCrypto.decrypt(a,password))
        val decrypted=BackupSnapshot.parse(BackupCrypto.decrypt(a,password))
        assertEquals(demoKey,decrypted.getValue("youtube_settings")["api_key"])
        assertEquals(true,decrypted.getValue("youtube_settings")["external"])
    }
    @Test fun wrongPasswordAndTamperingFailAuthentication() {
        val file=BackupCrypto.encrypt("test content".toByteArray(),password)
        assertThrows(AEADBadTagException::class.java) { BackupCrypto.decrypt(file,"a different test password".toCharArray()) }
        val tampered=file.clone(); tampered[tampered.lastIndex]=(tampered.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { BackupCrypto.decrypt(tampered,password) }
        val salt=file.clone(); salt[4]=(salt[4].toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { BackupCrypto.decrypt(salt,password) }
    }
    @Test fun refusesUnrelatedFilesAndShortPasswords() {
        assertFalse(BackupCrypto.passwordValid("short".toCharArray()))
        assertFalse(BackupCrypto.hasHeader("{\"format\":1}".toByteArray()))
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.decrypt(ByteArray(100),password) }
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.readBounded(ByteArrayInputStream(ByteArray(BackupCrypto.MAX_FILE+1))) }
    }
    @Test fun refusesCredentialsOutsideAllowlistAndMalformedFields() {
        val sections=emptySections()
        sections.put("twitch",JSONObject().put("session","not allowed"))
        assertThrows(IllegalArgumentException::class.java) { BackupSnapshot.parse(payload(sections)) }
        sections.remove("twitch")
        sections.getJSONObject("youtube_settings").put("api_key","bad")
        assertThrows(IllegalArgumentException::class.java) { BackupSnapshot.parse(payload(sections)) }
        sections.getJSONObject("youtube_settings").remove("api_key")
        sections.getJSONObject("progress").put("video","not an integer")
        assertThrows(IllegalArgumentException::class.java) { BackupSnapshot.parse(payload(sections)) }
    }
    @Test fun keepsProgressWithoutRefreshingExpiredYoutubeMetadata() {
        val groups=emptySections()
        val now=1_800_000_000_000L
        val row=JSONObject().put("favorite",true).put("position",65000L).put("lastPlayed",now-1000)
            .put("title","Old title").put("metadataAt",now-30L*24*60*60*1000)
        groups.getJSONObject("youtube_library").put("AbcdEF_1234",row.toString())
        val result=BackupSnapshot.parse(payload(groups),now)
        val entry=JSONObject(result.getValue("youtube_library").getValue("AbcdEF_1234") as String)
        assertTrue(entry.getBoolean("favorite")); assertEquals(65000L,entry.getLong("position")); assertFalse(entry.has("title")); assertFalse(entry.has("metadataAt"))
    }
}
