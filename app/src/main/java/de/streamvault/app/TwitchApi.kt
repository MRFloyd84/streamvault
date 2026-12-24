package de.streamvault.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class TwitchChannel(val id:String,val login:String,val name:String,val title:String="",val game:String="",val live:Boolean=false,val viewers:Int=-1)
data class TwitchDevice(val code:String,val userCode:String,val expiresAt:Long,val interval:Int)
class TwitchAuthRequired:IOException("Bitte Twitch-Konto verbinden.")

class TwitchApi(context:Context) {
    companion object {
        private val http=OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
            .callTimeout(30,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
        private const val scope="user:read:follows"
        private const val defaultClientId="f5tm7zf377lc6ufbripc722vx9jht8"
        private const val keyAlias="streamvault.twitch.v1"
        private val lock=Any()
    }
    private val prefs=context.applicationContext.getSharedPreferences("twitch",Context.MODE_PRIVATE)
    fun clientId()=prefs.getString("client",null).orEmpty().ifBlank { defaultClientId }
    fun configured()=clientId().matches(Regex("[A-Za-z0-9]{20,64}"))
    fun connected()=prefs.contains("session")
    fun configure(id:String)=synchronized(lock) {
        require(id.matches(Regex("[A-Za-z0-9]{20,64}"))) { "Ungültige Client-ID." }
        if(id!=clientId()) prefs.edit().remove("session").putString("client",id).commit()
        Unit
    }
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    private fun encode(b:ByteArray)=Base64.encodeToString(b,Base64.NO_WRAP)
    private fun decode(s:String)=Base64.decode(s,Base64.NO_WRAP)
    private fun save(j:JSONObject) {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val payload=cipher.doFinal(j.toString().toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("session",encode(cipher.iv)+":"+encode(payload)).commit()) { "Sitzung konnte nicht gespeichert werden." }
    }
    private fun session():JSONObject {
        val raw=prefs.getString("session",null) ?: throw TwitchAuthRequired()
        return try {
            val parts=raw.split(":")
            val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,decode(parts[0]))) }
            JSONObject(String(c.doFinal(decode(parts[1])),Charsets.UTF_8))
        } catch(e:Exception) { prefs.edit().remove("session").commit(); throw TwitchAuthRequired() }
    }
    private data class Reply(val code:Int,val json:JSONObject)
    private fun request(r:Request):Reply = http.newCall(r).execute().use { resp ->
        val raw=resp.body?.string().orEmpty()
        Reply(resp.code,runCatching { JSONObject(raw) }.getOrElse { JSONObject() })
    }
    private fun post(path:String,vararg fields:Pair<String,String>):Reply {
        val form=FormBody.Builder().apply { fields.forEach { add(it.first,it.second) } }.build()
        return request(Request.Builder().url("https://id.twitch.tv/oauth2/"+path).post(form).build())
    }
    fun begin():TwitchDevice = synchronized(lock) {
        check(configured()) { "Zuerst eigene Twitch-Client-ID eintragen." }
        val r=post("device","client_id" to clientId(),"scopes" to scope)
        if(r.code !in 200..299) throw IOException("Gerätecode nicht verfügbar (HTTP "+r.code+"). Client-Typ Public prüfen.")
        TwitchDevice(r.json.getString("device_code"),r.json.getString("user_code"),
            android.os.SystemClock.elapsedRealtime()+r.json.getLong("expires_in")*1000,r.json.optInt("interval",5).coerceIn(5,60))
    }
    private fun validate(s:JSONObject):Reply=request(Request.Builder().url("https://id.twitch.tv/oauth2/validate")
        .header("Authorization","OAuth "+s.getString("access_token")).build())
    private fun token(j:JSONObject):JSONObject {
        val s=JSONObject().put("access_token",j.getString("access_token")).put("refresh_token",j.getString("refresh_token"))
            .put("expires",System.currentTimeMillis()+j.getLong("expires_in")*1000).put("validated",0L)
        save(s)
        return s
    }
    // null = pending, -1 = slow_down, 0 = success
    fun poll(d:TwitchDevice):Int?=synchronized(lock) {
        val r=post("token","client_id" to clientId(),"scopes" to scope,"device_code" to d.code,
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code")
        if(r.code in 200..299) { token(r.json); ensure(); return@synchronized 0 }
        when(r.json.optString("message")) {
            "authorization_pending" -> null
            "slow_down" -> -1
            "access_denied" -> throw IOException("Anmeldung abgelehnt.")
            else -> if(r.code==429) -1 else throw IOException("Gerätecode abgelaufen oder Anmeldung fehlgeschlagen (HTTP "+r.code+").")
        }
    }
    private fun refresh(s:JSONObject):JSONObject {
        val r=post("token","client_id" to clientId(),"grant_type" to "refresh_token","refresh_token" to s.getString("refresh_token"))
        if(r.code==400 || r.code==401) { prefs.edit().remove("session").commit(); throw TwitchAuthRequired() }
        if(r.code !in 200..299) throw IOException("Twitch-Token konnte nicht erneuert werden (HTTP "+r.code+").")
        return token(r.json)
    }
    private fun ensure(force:Boolean=false):JSONObject {
        var s=session()
        val now=System.currentTimeMillis()
        if(force || s.optLong("expires")<=now+60000) s=refresh(s)
        if(now-s.optLong("validated")>=3600000 || s.optString("user_id").isBlank()) {
            var v=validate(s)
            if(v.code==401) { s=refresh(s); v=validate(s) }
            if(v.code==401) { prefs.edit().remove("session").commit(); throw TwitchAuthRequired() }
            if(v.code !in 200..299) throw IOException("Twitch-Sitzung nicht prüfbar (HTTP "+v.code+").")
            val scopes=v.json.optJSONArray("scopes")
            if(v.json.optString("client_id")!=clientId() || v.json.optString("user_id").isBlank() ||
                scopes==null || (0 until scopes.length()).none { scopes.optString(it)==scope }) {
                prefs.edit().remove("session").commit(); throw TwitchAuthRequired()
            }
            s.put("user_id",v.json.getString("user_id")).put("login",v.json.optString("login")).put("validated",now)
                .put("expires",now+v.json.optLong("expires_in",3600)*1000)
            save(s)
        }
        return s
    }
    fun account():String=synchronized(lock) { ensure().optString("login") }
    private fun helix(path:String,fields:List<Pair<String,String>>):JSONObject {
        val url=("https://api.twitch.tv/helix/"+path).toHttpUrl().newBuilder().apply {
            fields.forEach { addQueryParameter(it.first,it.second) }
        }.build()
        fun call(s:JSONObject)=request(Request.Builder().url(url).header("Client-Id",clientId())
            .header("Authorization","Bearer "+s.getString("access_token")).build())
        var r=call(ensure())
        if(r.code==401) r=call(ensure(true))
        if(r.code==401) { prefs.edit().remove("session").commit(); throw TwitchAuthRequired() }
        if(r.code !in 200..299) throw IOException("Twitch API: HTTP "+r.code)
        return r.json
    }
    private fun rows(j:JSONObject):List<JSONObject> {
        val a=j.optJSONArray("data") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    private fun pages(path:String,params:List<Pair<String,String>>):List<JSONObject> {
        val out=mutableListOf<JSONObject>(); var after=""
        repeat(5) {
            val j=helix(path,params+listOf("first" to "100")+(if(after.isNotBlank()) listOf("after" to after) else emptyList()))
            out.addAll(rows(j))
            val next=j.optJSONObject("pagination")?.optString("cursor").orEmpty()
            if(next.isBlank() || next==after) return out
            after=next
        }
        return out
    }
    fun followed():List<TwitchChannel> = synchronized(lock) {
        val user=ensure().getString("user_id")
        val params=listOf("user_id" to user)
        val live=pages("streams/followed",params).map { stream(it) }
        val ids=live.map { it.id }.toSet()
        val offline=pages("channels/followed",params).filter { it.optString("broadcaster_id") !in ids }.map {
            TwitchChannel(it.optString("broadcaster_id"),it.optString("broadcaster_login"),it.optString("broadcaster_name"))
        }
        live.sortedByDescending { it.viewers }+offline.sortedBy { it.name.lowercase() }
    }
    private fun stream(j:JSONObject)=TwitchChannel(j.optString("user_id"),j.optString("user_login"),j.optString("user_name"),
        j.optString("title"),j.optString("game_name"),true,j.optInt("viewer_count",-1))
    fun liveChannel(login:String):Pair<TwitchChannel,String>?=synchronized(lock) {
        require(login.matches(Regex("[A-Za-z0-9_]{1,25}")))
        val row=rows(helix("streams",listOf("user_login" to login))).firstOrNull() ?: return@synchronized null
        stream(row) to row.optString("id")
    }
    fun search(query:String):List<TwitchChannel> = synchronized(lock) {
        val found=rows(helix("search/channels",listOf("query" to query,"first" to "50")))
        val ids=found.map { it.optString("id") }.filter { it.isNotBlank() }
        val live=if(ids.isEmpty()) emptyMap() else rows(helix("streams",ids.map { "user_id" to it }+listOf("first" to "100"))).map { stream(it) }.associateBy { it.id }
        found.map {
            live[it.optString("id")] ?: TwitchChannel(it.optString("id"),it.optString("broadcaster_login"),it.optString("display_name"),
                it.optString("title"),it.optString("game_name"),it.optBoolean("is_live"))
        }.sortedByDescending { it.live }
    }
    fun logout()=synchronized(lock) {
        val s=runCatching { session() }.getOrNull()
        prefs.edit().remove("session").commit()
        if(s!=null) runCatching { post("revoke","client_id" to clientId(),"token" to s.getString("access_token")) }
        Unit
    }
}
