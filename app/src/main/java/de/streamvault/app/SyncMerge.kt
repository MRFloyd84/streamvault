package de.streamvault.app

/** 3-way merge: no implicit last-writer-wins and missing keys represent deletions. */
object SyncMerge {
    fun <T:Any> map(base:Map<String,T>,local:Map<String,T>,remote:Map<String,T>):Map<String,T> {
        val result=linkedMapOf<String,T>()
        var conflicts=0
        for(k in (base.keys+local.keys+remote.keys).sorted()) {
            val b=base[k]; val l=local[k]; val r=remote[k]
            val value=when {
                l==r -> l
                l==b -> r
                r==b -> l
                else -> { conflicts++; null }
            }
            if(value!=null) result[k]=value
        }
        check(conflicts==0) { "$conflicts widersprüchliche Einträge. Keine Daten überschrieben." }
        return result
    }
}
