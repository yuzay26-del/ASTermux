package com.yuzay.tvbekci

import org.json.*
import java.time.*
import java.util.UUID

internal fun obj(vararg pairs: Pair<String,Any>) = JSONObject().apply { pairs.forEach { put(it.first,it.second) } }
internal fun JSONArray.items() = (0 until length()).map { getJSONObject(it) }

class Ugur(val data: JSONObject = JSONObject()) {
    companion object {
        const val WEEK = 604800L
        fun inWindow(now: LocalTime, start: LocalTime, end: LocalTime) =
            if(start < end) now >= start && now < end else start != end && (now >= start || now < end)
        fun key(s:String) = Kurallar.katla(s).replace(Regex("[^a-z0-9]+")," ").trim().ifEmpty { Kurallar.katla(s) }
    }
    init {
        val defaults=obj("mod" to "evde","ip" to "","bekleme_dk" to 15,"aralik" to 30,
            "varsayilan_limit" to 1,"basliklar" to JSONArray(),"izlemeler" to JSONArray(),"paketler" to JSONArray(),
            "uyku" to obj("aktif" to false,"israr" to true,"bas" to "20:30","bit" to "07:00",
                "baslik" to "Uyku saati","mesaj" to "İyi geceler","kapat_dk" to 0))
        defaults.keys().forEach { if(!data.has(it)) data.put(it,defaults.get(it)) }
    }
    val rules get()=data.getJSONArray("basliklar").items()
    val sleep get()=data.getJSONObject("uyku")
    val packages get()=data.getJSONArray("paketler").let { a -> (0 until a.length()).map { a.getString(it) } }
    fun add(text:String,limit:Int=data.getInt("varsayilan_limit")):JSONObject {
        require(text.trim().length in 1..160 && limit in 0..99 && rules.none { key(it.getString("metin"))==key(text) })
        val rule=obj("id" to UUID.randomUUID().toString().replace("-",""),"metin" to text.trim(),"limit" to limit,"aktif" to true,"eylem" to "kapat")
        data.getJSONArray("basliklar").put(rule)
        return rule
    }
    fun history(now:Long)=data.getJSONArray("izlemeler").items().filter { it.getLong("son")>now-WEEK }
    fun away(now:Long)=when(data.getString("mod")){
        "disarida" -> true
        "otomatik" -> now-data.optLong("son")>=60L*data.getInt("bekleme_dk")
        else -> false
    }
    fun sleeping(now:Long):Boolean {
        if(sleep.optLong("atla_bitis")>now)return false
        if(sleep.optLong("elle_bitis")>now)return true
        return sleep.getBoolean("aktif") && inWindow(Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).toLocalTime(),
            LocalTime.parse(sleep.getString("bas")),LocalTime.parse(sleep.getString("bit")))
    }
    fun check(title:String,pkg:String,pos:Long,now:Long):JSONObject? {
        if(data.optLong("duraklat_bitis")>now || title.isBlank())return null
        val k=key(title)
        val rule=rules.filter { it.getBoolean("aktif") && k.contains(key(it.getString("metin"))) }.minByOrNull { it.getInt("limit") } ?:return null
        val limit=rule.getInt("limit")
        val history=history(now)
        val hits=history.filter { it.getString("k")==k }
        val last=hits.lastOrNull { it.getString("pkg")==pkg }
        if(last!=null && limit>0 && hits.size<=limit && now-last.getLong("son")<900 &&
            (pos<0 || last.optLong("poz",-1)<0 || pos>=last.getLong("poz")-60000)){
            last.put("son",now).put("poz",maxOf(pos,last.optLong("poz",-1)))
            return null
        }
        if(hits.size>=limit){
            val event=obj("baslik" to title.take(250),"zaman" to now,"eylem" to rule.getString("eylem"),"kural" to rule.getString("metin"))
            data.put("son_tespit",event)
            return event
        }
        val entry=obj("id" to UUID.randomUUID().toString(),"k" to k,"pkg" to pkg,"baslik" to title.take(250),
            "kural" to rule.getString("metin"),"son" to now,"poz" to pos)
        data.put("izlemeler",JSONArray(history.takeLast(999)+entry))
        return null
    }
    fun grant(id:String,now:Long){
        val entries=history(now)
        val match=entries.first { it.getString("id")==id }
        data.put("izlemeler",JSONArray(entries-match))
    }
    fun summary(now:Long)=JSONArray(history(now).groupBy { it.getString("k") }.values.map { group ->
        val z=group.last()
        obj("id" to z.getString("id"),"baslik" to z.getString("baslik"),"son" to z.getLong("son"),
            "kural" to z.getString("kural"),"sayi" to group.size,
            "limit" to (rules.firstOrNull { it.getString("metin")==z.getString("kural") }?.getInt("limit")?:JSONObject.NULL))
    }.sortedByDescending { it.getLong("son") })
}
