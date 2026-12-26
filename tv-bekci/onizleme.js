// Paneli TV olmadan, örnek veriyle açar: node tv-bekci/onizleme.js [port]
// Hiçbir şey TV'ye gitmez; değişiklikler bellekte kalır, sunucu kapanınca silinir.
const http=require("http"),fs=require("fs"),path=require("path");
const SAYFA=path.join(__dirname,"android/app/src/main/assets/panel.html"),PORT=+process.argv[2]||18843;
const t=()=>Date.now()/1000,basla=t();
const tv={surum:"önizleme",uzak:false,tv_acik:true,saat_aktif:true,filtre_aktif:true,aralik:60,ek:0,
  araliklar:[[30,"30 saniye"],[60,"1 dakika"],[120,"2 dakika"],[300,"5 dakika"],[600,"10 dakika"]].map(([sn,ad])=>({sn,ad})),
  anahtarlar:["Örnek kelime","Korku"],gunler:Array.from({length:7},(_,i)=>({ac:"08:00",kapat:i>4?"21:30":"20:30"}))};
const u={mod:"evde",ip:"192.168.1.20",bekleme_dk:15,aralik:30,limit:1,bil:true,ara:0,
  basliklar:[{id:"a1",metin:"Pepe",limit:1,aktif:true,eylem:"kapat"},{id:"a2",metin:"Örnek çizgi film",limit:3,aktif:true,eylem:"uyku"}],
  uyg:[["YouTube","yt",1],["Prime Video","pv",1],["Disney+","dp",0],["VLC","vlc",0]].map(([ad,pkg,s])=>({ad,pkg,secili:!!s})),
  iz:[{id:"z1",baslik:"Pepe 12. bölüm",kural:"Pepe",sayi:1,limit:1,son:t()-5400},{id:"z2",baslik:"Örnek çizgi film 3. bölüm",kural:"Örnek çizgi film",sayi:2,limit:3,son:t()-90000}],
  uyku:{aktif:true,israr:true,bas:"21:00",bit:"07:00",baslik:"Uyku saati",mesaj:"İyi geceler",kapat_dk:30}};
const v={acik:true,kul:[{name:"ornek-telefon",created:"2026-12-20",link:"vless://ornek-baglanti"},{name:"ornek-tablet",created:"2026-12-22",link:"vless://ornek-baglanti-2"}],
  set:{tg_token_mask:"1234…abcd",tg_set:true,tg_allowed:[111111111],tg_notify:true,tg_state:"bağlı: @ornek_bot",cf_mode:"quick",cf_token_set:false,cf_hostname:"",vless_port:10809,panel_public:false,cfw_enabled:true,cfw_token_set:true,cfw_token_mask:"abcd…wxyz",cfw_msg:"Güncel"}};
const kom=[["tv","TV Bekçi durumu",""],["tvkapat","TV'yi şimdi kapat",""],["izin","TV'ye ek süre ver (varsayılan 30)","dakika"],["durum","VPN durumu",""],["sistem","RAM ve disk",""],["sil","Kullanıcı sil","ad"]].map(([name,desc,arg])=>({name,desc,arg}));
const olay=["Bekçi başladı","Ayarlar panelden kaydedildi","Başlık engellendi: Pepe 12. bölüm"].map((m,i)=>`2026-12-26 1${i}:05:00 ${m}`);
const son=()=>{const x=new Date(Date.now()+36e5*24);x.setHours(7,0,0,0);return x/1000};
function isle(m,y,q,b){
  if(y==="/tv/api/durum"){const s=new Date(),g=tv.gunler[(s.getDay()+6)%7],h=s.toTimeString().slice(0,5),ek=tv.ek>t();
    const engelli=tv.saat_aktif&&!ek&&(g.ac&&h<g.ac||g.kapat&&h>=g.kapat);
    return{...tv,engelli:!!engelli,ek_sure:ek?new Date(tv.ek*1000).toTimeString().slice(0,5):"",bugun:(s.getDay()+6)%7,degisim:!tv.saat_aktif?"Saat sınırı kapalı":ek?"Ek süre: "+new Date(tv.ek*1000).toTimeString().slice(0,5)+" saatine kadar":engelli?"Şu an kapalı saat":g.kapat?"Kapanacak: bugün "+g.kapat:"Bugün sınırsız"}}
  if(y==="/tv/api/ayar"){if(b.gunler)for(const g of b.gunler)if(g.ac&&g.kapat&&g.ac>=g.kapat)throw Error("Açılış, kapanıştan önce olmalı");
    if("pin"in b&&!/^\d{4,8}$/.test(b.pin))throw Error("PIN 4–8 rakam olmalı");
    for(const k of["saat_aktif","filtre_aktif","aralik","gunler"])if(k in b)tv[k]=b[k];if(b.anahtarlar)tv.anahtarlar=b.anahtarlar.map(x=>x.trim()).filter(Boolean);return{mesaj:"Kaydedildi"}}
  if(y==="/tv/api/hizli"){if(b.islem==="ek30")tv.ek=Math.max(tv.ek,t())+1800;if(b.islem==="iptal")tv.ek=0;return{mesaj:{kapat:"TV kapatılıyor (örnek)",ek30:"Ek süre verildi",iptal:"Ek süre iptal edildi"}[b.islem]}}
  if(y.startsWith("/ugur/api/")){const p=y.slice(10),k=u.uyku,dis=u.mod==="disarida";
    const uy=()=>({...k,simdi_aktif:!!k.elle_bitis});
    if(m==="GET")switch(p){
      case"durum":return{filtre:tv.filtre_aktif,mod:u.mod,evde:!dis,telefon:{son_gorulme:t()-120},oynayan:[{ad:"YouTube",baslik:"Örnek video"}],son_tespit:{baslik:"Pepe 12. bölüm",zaman:t()-5000,kural:"Pepe"},baslik_sayisi:u.basliklar.filter(x=>x.aktif).length,duraklat_bitis:u.ara>t()?u.ara:0};
      case"basliklar":return u.basliklar;case"uygulamalar":return u.uyg.map(x=>({...x,askida:dis&&x.secili}));case"izlenenler":return{liste:u.iz,gun:7};case"uyku":return uy();case"log":return olay;
      case"ayarlar":return{evde:{ip:u.ip,bekleme_dk:u.bekleme_dk},aralik:u.aralik,varsayilan_limit:u.limit,tg_bildirim:u.bil}}
    if(p.startsWith("basliklar/")){const i=u.basliklar.findIndex(x=>x.id===p.slice(10));m==="DELETE"?u.basliklar.splice(i,1):Object.assign(u.basliklar[i],b)}
    else if(p==="basliklar")u.basliklar.push({id:"b"+Date.now(),metin:String(b.metin).slice(0,80),limit:u.limit,aktif:true,eylem:"kapat"});
    else if(p==="mod")u.mod=b.mod;else if(p==="duraklat")u.ara=t()+60*b.dk;else if(p==="uygulamalar")u.uyg.find(x=>x.pkg===b.pkg).secili=b.secili;
    else if(p==="izlenenler/hak")u.iz=u.iz.filter(x=>x.id!==b.id);else if(p==="izlenenler/sifirla")u.iz=[];
    else if(p==="uyku")Object.assign(k,b);else if(p==="uyku/simdi"){delete k.atla_bitis;k.elle_bitis=son()}else if(p==="uyku/atla"){delete k.elle_bitis;k.atla_bitis=son()}
    else if(p==="telefon_test")return{bulundu:true};
    else if(p==="ayarlar"){if("tg_bildirim"in b)u.bil=b.tg_bildirim;if(b.evde){u.ip=b.evde.ip;u.bekleme_dk=b.evde.bekleme_dk;u.aralik=b.aralik;u.limit=b.varsayilan_limit}}
    return{ok:true}}
  const c=i=>({running:v.acik,uptime:t()-basla+7200,restarts:0});
  if(y==="/api/status")return{vpn:c(),tunnel:c(),tg:v.set.tg_state,cf_mode:v.set.cf_mode,users:v.kul.length,link_host:v.acik?"ornek.workers.dev":"",cfw:{active:v.set.cfw_enabled},panel_public:v.set.panel_public,panel_host:v.set.panel_public?"ornek.trycloudflare.com":"",last_test:null,bins:{"sing-box":true,cloudflared:true},sys:{mem_free_mb:412,mem_total_mb:1480,disk_free_mb:2100,disk_total_mb:5200,uptime:266400,cores:4,lan:"192.168.1.10"}};
  if(y==="/api/settings"){if(m==="GET")return v.set;if("panel_password"in b&&b.panel_password.length<10)throw Error("Parola kısa");for(const k of["tg_notify","panel_public","cfw_enabled","tg_allowed","cf_mode","cf_hostname"])if(k in b)v.set[k]=b[k];return{ok:true}}
  if(y==="/api/users"){if(m==="POST"){if(!/^[\p{L}\p{N}_-]{1,24}$/u.test(b.name||""))throw Error("Ad harf, rakam ve tire içerebilir");v.kul.push({name:b.name,created:"2026-12-26",link:"vless://ornek"})}if(m==="DELETE")v.kul=v.kul.filter(x=>x.name!==q.get("name"));return{users:v.kul}}
  if(y==="/api/commands")return{commands:kom};if(y==="/api/logs")return{lines:olay};
  if(y==="/api/cmd"){if(b.cmd==="durdur")v.acik=false;if(b.cmd==="baslat"||b.cmd==="yeniden")v.acik=true;return{text:"Örnek çıktı: "+b.cmd}}
  if(y==="/api/tg/test"||y==="/api/ice-aktar")return{ok:true,text:"Örnek"};
  return null;
}
http.createServer((i,r)=>{
  const url=new URL(i.url,"http://x");let g="";
  i.on("data",d=>{g+=d;if(g.length>65536)i.destroy()}).on("end",()=>{
    const yaz=(k,tur,x)=>{r.writeHead(k,{"Content-Type":tur+"; charset=utf-8","Cache-Control":"no-store","X-Robots-Tag":"noindex, nofollow","X-Frame-Options":"DENY","Referrer-Policy":"no-referrer"});r.end(x)};
    if(url.pathname==="/cikis"){r.writeHead(303,{Location:"/"});return r.end()}
    if(url.pathname==="/"&&i.method==="GET")return yaz(200,"text/html",fs.readFileSync(SAYFA,"utf8").replace('<section id="ozet"','<p class="uyar" style="margin:0 0 10px">Önizleme: veriler örnektir, TV\'ye bir şey gönderilmez.</p><section id="ozet"'));
    try{const o=isle(i.method,url.pathname,url.searchParams,g?JSON.parse(g):{});yaz(o?200:404,"application/json",JSON.stringify(o||{error:"Bulunamadı"}))}
    catch(e){yaz(400,"application/json",JSON.stringify({error:e.message}))}
  });
}).listen(PORT,"127.0.0.1",()=>console.log("http://127.0.0.1:"+PORT));
