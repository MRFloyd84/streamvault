package de.streamvault.app

import okhttp3.Request
import org.json.*
import java.io.IOException

data class Chapter(val title:String,val seconds:Double)

object Chapters {
    private fun find(node:Any?,direct:Boolean=false):List<Chapter> {
        if(node is JSONArray) {
            val items=(0 until node.length()).mapNotNull { node.optJSONObject(it) }
            val chapters=items.mapNotNull { j ->
                val offset=if(j.has("offset")) j.optDouble("offset",Double.NaN) else j.optDouble("start_offset",Double.NaN)
                if(!offset.isFinite() || offset<0) null else Chapter(j.optString("title").ifBlank { j.optJSONObject("category")?.optString("title").orEmpty().ifBlank { "Kapitel" } },offset)
            }
            if(chapters.isNotEmpty()) return chapters.sortedBy { it.seconds }
        }
        if(node is JSONObject) {
            for(key in listOf("chapters","data","video","stream","item","result")) {
                val r=find(node.opt(key),key=="chapters"); if(r.isNotEmpty()) return r
            }
        }
        return emptyList()
    }
    fun load(id:String):List<Chapter> {
        if(!id.matches(Regex("[A-Za-z0-9_-]+"))) return emptyList()
        for(path in listOf("videos/"+id+"/chapters","videos/"+id)) {
            val request=Request.Builder().url("https://backend.gronkh.tv/v3/"+path).header("Accept","application/json").build()
            val data=GronkhApi.client.newCall(request).execute().use { r ->
                if(r.code==404) return@use null
                if(!r.isSuccessful) throw IOException("Kapitel: HTTP "+r.code)
                JSONTokener(r.body?.string().orEmpty()).nextValue()
            }
            val found=find(data); if(found.isNotEmpty()) return found
        }
        return emptyList()
    }
}
