package com.yuzay.tvbekci

import android.content.*
import org.json.*
import java.time.*
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class UgurPanel(private val s:BekciServisi) {
    private val prefs=s.getSharedPreferences("ugur",0)
    private var u=Ugur(JSONObject(prefs.getString("data","{}")!!))
    private val d get()=u.data
    private fun save(){prefs.edit().putString("data",d.toString()).apply()}
    private fun now()=System.currentTimeMillis()/1000
    private val start=now()
    private var last=0L
    private var lastProbe=0L
    private var current=JSONArray()
    private val probing=AtomicBoolean()
    private var lastBlock=0L
    @Volatile private var foreground=""
    private var bedtime=0L
    private var shown=false

    @Synchronized fun eskiFiltre(title:String):Boolean {
        if(d.optLong("duraklat_bitis")>now())return false
        val k=Ugur.key(title)
        return u.rules.none { k.contains(Ugur.key(it.getString("metin"))) }
    }
    private fun apps():Map<String,String>{
        val pm=s.packageManager
        val homes=pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),0).map { it.activityInfo.packageName }
        val deny=homes+listOf(s.packageName,"com.android.settings","com.android.tv.settings","com.android.systemui","android")
        return listOf(Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER).flatMap {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it),0)
        }.filter { it.activityInfo.packageName !in deny }.associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
    }
    private fun valid(ip:String):Boolean {
        if(!Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}").matches(ip))return false
        return runCatching { InetAddress.getByName(ip).isSiteLocalAddress }.getOrDefault(false)
    }
    private fun probe():JSONObject{
        val ip=synchronized(this){d.getString("ip")}
        require(valid(ip))
        val found=runCatching { InetAddress.getByName(ip).isReachable(1800) }.getOrDefault(false)
        synchronized(this){if(found && d.getString("ip")==ip){d.put("son",now());save()}}
        return obj("bulundu" to found,"kaynak" to "IPv4","ayrinti" to obj("ipv4" to found))
    }
    @Synchronized fun window(pkg:String){
        foreground=pkg
        if(u.away(now()) && pkg in u.packages && now()-lastBlock>=2){
            lastBlock=now()
            s.eveDon(pkg)
            Depo.log(s,"Uygulama engellendi: $pkg")
        }
    }
    @Synchronized fun sleepInfo():JSONObject?=if(u.sleeping(now())) JSONObject(u.sleep.toString()) else null
    @Synchronized fun tick(){
        val t=now()
        if(d.getString("mod")=="otomatik" && t-lastProbe>=30 && probing.compareAndSet(false,true)){
            lastProbe=t
            kotlin.concurrent.thread(isDaemon=true){try{runCatching{probe()}}finally{probing.set(false)}}
        }
        if(!s.ekranAcik()){current=JSONArray();shown=false;bedtime=0;return}
        if(u.sleeping(t)){
            if(bedtime==0L)bedtime=t
            val minutes=u.sleep.getInt("kapat_dk")
            if(minutes>0 && t-bedtime>=minutes*60L && Ekranlar.onde==0){s.kapatSebep("Uyku saati");return}
            if(Ekranlar.onde==0 && !UykuEkrani.visible && (!shown || u.sleep.getBoolean("israr"))){
                s.eveDon("")
                s.startActivity(Intent(s,UykuEkrani::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                shown=true
            }
        }else{shown=false;bedtime=0}
        if(t-last<d.getInt("aralik"))return
        last=t
        window(foreground)
        current=JSONArray()
        val filter=Depo.oku(s).filtreAktif
        for(c in s.medya()){
            val title=s.medyaBaslik(c)
            current.put(obj("ad" to c.packageName,"baslik" to title))
            if(!filter)continue
            val pos=c.playbackState?.let { it.position+if(it.lastPositionUpdateTime>0 && it.position>=0)((android.os.SystemClock.elapsedRealtime()-it.lastPositionUpdateTime)*it.playbackSpeed).toLong() else 0 }?:-1L
            val event=u.check(title,c.packageName,pos,t)
            if(event!=null){
                val msg="Başlık engellendi: "+title.take(150)
                if(event.getString("eylem")=="uyku")s.kapatSebep(msg) else {s.eveDon(c.packageName);Depo.log(s,msg)}
                if(t-d.optLong("bildirim")>120 && d.optBoolean("tg_bildirim",false)){
                    d.put("bildirim",t);Vpn.calisan?.telegram?.duyur(msg)
                }
                break
            }
        }
        if(current.length()>0 && u.rules.isNotEmpty())save()
    }
    fun api(method:String,path:String,b:JSONObject):String{
        if(method=="POST" && path=="telefon_test")return probe().toString()
        val names=if(path in listOf("uygulamalar","durum","aktar"))apps() else emptyMap()
        return synchronized(this){
            val old=d.toString()
            try {
                val result=handle(method,path,b,names).toString()
                if(old!=d.toString())save()
                result
            }catch(e:Exception){u=Ugur(JSONObject(old));throw e}
        }
    }
    private fun handle(method:String,path:String,b:JSONObject,names:Map<String,String>):Any{
        val t=now()
        val night=u.sleep
        fun sleepStatus()=JSONObject(night.toString()).put("simdi_aktif",u.sleeping(t)).apply{
            for(k in listOf("atla_bitis","elle_bitis"))if(optLong(k)<=t)remove(k)
        }
        fun info()=obj("ip" to d.getString("ip"),"bekleme_dk" to d.getInt("bekleme_dk"),"son_gorulme" to d.optLong("son",start),"kaynak" to "IPv4")
        if(method=="GET")return when(path){
            "durum" -> obj("filtre" to Depo.oku(s).filtreAktif,"surum" to BuildConfigSurum.AD,"mod" to d.getString("mod"),"evde" to !u.away(t),"telefon" to info(),
                "askidaki" to JSONArray(u.packages.filter { u.away(t) && it in names }.map { obj("ad" to names.getValue(it)) }),
                "oynayan" to current,"son_tespit" to (d.opt("son_tespit")?:JSONObject.NULL),"baslik_sayisi" to u.rules.count{it.getBoolean("aktif")},
                "duraklat_bitis" to d.optLong("duraklat_bitis").takeIf{it>t}.orZero(),"calisma_sn" to t-start,"son_dongu" to last)
            "basliklar" -> d.getJSONArray("basliklar")
            "uygulamalar" -> JSONArray(names.map { (pkg,name)->obj("pkg" to pkg,"ad" to name,"secili" to (pkg in u.packages),"askida" to (u.away(t)&&pkg in u.packages)) })
            "izlenenler" -> obj("liste" to u.summary(t),"gun" to 7)
            "uyku" -> sleepStatus()
            "log?n=200" -> JSONArray(Depo.sonKayitlar(s,200).reversed())
            "ayarlar" -> obj("evde" to info(),"aralik" to d.getInt("aralik"),"varsayilan_limit" to d.getInt("varsayilan_limit"),"tg_bildirim" to d.optBoolean("tg_bildirim"))
            else -> error("Yol")
        }
        if(path.startsWith("basliklar/")){
            val rule=u.rules.first { it.getString("id")==path.removePrefix("basliklar/") }
            if(method=="DELETE")d.put("basliklar",JSONArray(u.rules-rule))
            else{
                require(method=="POST")
                if(b.has("aktif"))rule.put("aktif",b.getBoolean("aktif"))
                if(b.has("limit"))rule.put("limit",b.getInt("limit").also { require(it in 0..99) })
                if(b.has("eylem"))rule.put("eylem",b.getString("eylem").also { require(it in listOf("kapat","uyku")) })
            }
            return obj("ok" to true)
        }
        require(method=="POST")
        when(path){
            "mod" -> {
                val mode=b.getString("mod")
                require(mode in listOf("evde","disarida","otomatik"))
                if(mode=="otomatik"){require(valid(d.getString("ip")));d.put("son",t)}
                d.put("mod",mode)
                android.os.Handler(s.mainLooper).post{window(foreground)}
            }
            "duraklat" -> d.put("duraklat_bitis",t+60*b.getInt("dk").also{require(it in 0..240)})
            "basliklar" -> u.add(b.getString("metin"))
            "uygulamalar" -> {
                val pkg=b.getString("pkg");require(pkg in names)
                d.put("paketler",JSONArray(if(b.getBoolean("secili"))(u.packages+pkg).distinct() else u.packages-pkg))
            }
            "izlenenler/hak" -> u.grant(b.getString("id"),t)
            "izlenenler/sifirla" -> { val n=u.history(t).size;d.put("izlemeler",JSONArray());return obj("silinen" to n) }
            "uyku" -> {
                for(k in listOf("aktif","israr"))if(b.has(k))night.put(k,b.getBoolean(k))
                for(k in listOf("bas","bit"))if(b.has(k))night.put(k,LocalTime.parse(b.getString(k)).toString())
                require(night.getString("bas")!=night.getString("bit"))
                for(k in listOf("baslik","mesaj"))if(b.has(k))night.put(k,b.getString(k).take(80))
                if(b.has("kapat_dk"))night.put("kapat_dk",b.getInt("kapat_dk").coerceIn(0,720))
                if(!night.getBoolean("aktif"))night.remove("elle_bitis")
                return sleepStatus()
            }
            "uyku/simdi","uyku/atla" -> {
                val z=ZonedDateTime.now()
                val end=z.with(LocalTime.parse(night.getString("bit")))
                night.remove("elle_bitis");night.remove("atla_bitis")
                night.put(if(path.endsWith("simdi"))"elle_bitis" else "atla_bitis",(if(end<=z)end.plusDays(1) else end).toEpochSecond())
            }
            "ayarlar" -> {
                if(b.has("tg_bildirim"))d.put("tg_bildirim",b.getBoolean("tg_bildirim"))
                b.optJSONObject("evde")?.let {
                    val ip=it.getString("ip").trim()
                    require(valid(ip)||ip.isEmpty() && d.getString("mod")!="otomatik")
                    d.put("ip",ip).put("bekleme_dk",it.getInt("bekleme_dk").coerceIn(1,240))
                    d.put("aralik",b.getInt("aralik").coerceIn(10,600)).put("varsayilan_limit",b.getInt("varsayilan_limit").coerceIn(0,99))
                }
            }
            "aktar" -> {
                require(!d.optBoolean("aktarildi") && u.rules.isEmpty())
                b.getJSONArray("basliklar").items().forEach{
                    u.add(it.getString("metin"),it.optInt("limit",b.optInt("varsayilan_limit",1)))
                        .put("aktif",it.optBoolean("aktif",true)).put("eylem",if(it.optString("eylem")=="uyku")"uyku" else "kapat")
                }
                val pkgs=b.getJSONArray("hesap_uygulamalari")
                d.put("paketler",JSONArray((0 until pkgs.length()).map{pkgs.getString(it)}.filter{it in names}.distinct()))
                b.optJSONArray("izlemeler")?.items()?.takeLast(1000)?.forEach{
                    val title=it.getString("baslik")
                    d.getJSONArray("izlemeler").put(obj("id" to java.util.UUID.randomUUID().toString(),"baslik" to title,"pkg" to it.getString("pkg"),
                        "k" to Ugur.key(title),"kural" to it.optString("kural"),"son" to it.getLong("son"),"poz" to it.optLong("poz",-1)))
                }
                handle("POST","ayarlar",b,names)
                b.optJSONObject("uyku")?.let { handle("POST","uyku",it.put("aktif",false),names) }
                d.put("aktarildi",true)
            }
            else -> error("Yol")
        }
        return obj("ok" to true,"mesaj" to "Kaydedildi")
    }
    private fun Long?.orZero()=this?:0L
}

class UykuEkrani:android.app.Activity(){
    companion object { var visible=false }
    private val h=android.os.Handler(android.os.Looper.getMainLooper())
    private val check=object:Runnable{
        override fun run(){
            val o=BekciServisi.calisan?.ugur?.sleepInfo()
            if(o==null){finish();return}
            (findViewById<android.widget.TextView>(android.R.id.text1)).text=o.getString("baslik")+"\n\n"+o.getString("mesaj")
            h.postDelayed(this,3000)
        }
    }
    override fun onCreate(b:android.os.Bundle?){
        super.onCreate(b)
        setContentView(android.widget.TextView(this).apply{
            id=android.R.id.text1;gravity=android.view.Gravity.CENTER;textSize=32f
            setBackgroundColor(0xff101726.toInt());setTextColor(0xffe6edff.toInt())
        })
    }
    override fun onResume(){super.onResume();visible=true;h.post(check)}
    override fun onPause(){visible=false;h.removeCallbacks(check);super.onPause()}
}
