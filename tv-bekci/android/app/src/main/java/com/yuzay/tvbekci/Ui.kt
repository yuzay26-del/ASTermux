package com.yuzay.tvbekci

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.NumberPicker
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Kumanda (D-pad) ile rahat kullanılan, kod ile kurulmuş koyu tema bileşenleri */
object Renk {
    val BG = Color.parseColor("#0f1115"); val KART = Color.parseColor("#191c23"); val CIZGI = Color.parseColor("#2a2f3a")
    val YAZI = Color.parseColor("#e8eaf0"); val SOLUK = Color.parseColor("#8b93a5"); val ANA = Color.parseColor("#5b8cff")
    val IYI = Color.parseColor("#2fbf71"); val KOTU = Color.parseColor("#ef4f4f"); val UYARI = Color.parseColor("#f0a830")
    val ODAK = Color.parseColor("#ffffff")
}

fun Context.dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

fun Context.zemin(renk: Int, yaricap: Int = 12, cerceve: Int = 0, cerceveRenk: Int = Renk.CIZGI) =
    GradientDrawable().apply { setColor(renk); cornerRadius = dp(yaricap).toFloat(); if (cerceve > 0) setStroke(dp(cerceve), cerceveRenk) }

/** Odaklanınca beyaz çerçeve + hafif büyüme: TV'de hangi düğmede olduğun belli olur */
fun Context.odakZemin(renk: Int, cerceve: Int = 0) = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_focused), zemin(renk, 12, 3, Renk.ODAK))
    addState(intArrayOf(), zemin(renk, 12, cerceve))
}

fun View.odakBuyut() {
    setOnFocusChangeListener { v, f -> v.animate().scaleX(if (f) 1.04f else 1f).scaleY(if (f) 1.04f else 1f).setDuration(120).start() }
}

fun Context.yazi(t: String, boy: Float = 16f, renk: Int = Renk.YAZI, kalin: Boolean = false) = TextView(this).apply {
    text = t; setTextColor(renk); textSize = boy; if (kalin) typeface = Typeface.DEFAULT_BOLD
}

fun Context.dugme(t: String, renk: Int = Renk.CIZGI, tik: () -> Unit) = Button(this).apply {
    text = t; isAllCaps = false; setTextColor(Color.WHITE); textSize = 16f; typeface = Typeface.DEFAULT_BOLD
    background = odakZemin(renk); stateListAnimator = null
    setPadding(dp(18), dp(12), dp(18), dp(12)); minHeight = dp(52)
    isFocusable = true; odakBuyut(); setOnClickListener { tik() }
}

fun Context.kart(vararg cocuk: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; background = zemin(Renk.KART, 16, 1)
    val yan = dp(if (dar) 12 else 20); setPadding(yan, dp(16), yan, dp(16)); cocuk.forEach { addView(it) }
}

fun Context.dikey(bosluk: Int = 12) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; dividerPadding = dp(bosluk) }
fun Context.yatay() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

/** Telefon gibi dar ekran mı? (TV: 960 dp) */
val Context.dar get() = resources.configuration.screenWidthDp < 600

/** Ekran kenar boşluğu: TV'de geniş, telefonda dar */
val Context.kenar get() = dp(if (dar) 16 else 48)

/** Düğme grubu: TV'de yan yana, telefonda alt alta (yazılar sıkışmasın) */
fun Context.grup() = if (!dar) yatay() else dikey().apply {
    showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerPadding = 0
    dividerDrawable = GradientDrawable().apply { setColor(Color.TRANSPARENT); setSize(0, dp(10)) }
}

fun ViewGroup.ekle(v: View, ust: Int = 0, agirlik: Float = 0f, genislik: Int = ViewGroup.LayoutParams.MATCH_PARENT): View {
    val lp = if (this is LinearLayout && orientation == LinearLayout.HORIZONTAL)
        LinearLayout.LayoutParams(if (agirlik > 0) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, agirlik)
    else LinearLayout.LayoutParams(genislik, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.topMargin = context.dp(ust)
    if (this is LinearLayout && orientation == LinearLayout.HORIZONTAL && childCount > 0) lp.marginStart = context.dp(12)
    addView(v, lp); return v
}

fun Context.pinGirdisi(ipucu: String = "PIN") = EditText(this).apply {
    hint = ipucu; setHintTextColor(Renk.SOLUK); setTextColor(Renk.YAZI); textSize = 22f; gravity = Gravity.CENTER
    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    filters = arrayOf(InputFilter.LengthFilter(8)); background = odakZemin(Renk.BG, 1)
    setPadding(dp(14), dp(12), dp(14), dp(12))
}

/** Kendi ekranlarımızdan biri önde mi? (Ayar yaparken TV'nin saat sınırıyla kapanmaması için) */
object Ekranlar {
    @Volatile var onde = 0
        set(v) { field = v.coerceAtLeast(0) }
}

/** Klavyede "İleri": sonraki kutuya geç */
fun EditText.sonraki(hedef: View) {
    imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    nextFocusDownId = hedef.id.takeIf { it != View.NO_ID } ?: nextFocusDownId
    setOnEditorActionListener { _, eylem, olay ->
        val enter = olay?.keyCode == KeyEvent.KEYCODE_ENTER && olay.action == KeyEvent.ACTION_DOWN
        if (eylem == EditorInfo.IME_ACTION_NEXT || eylem == EditorInfo.IME_ACTION_DONE || enter) { hedef.requestFocus(); true } else false
    }
}

/** Klavyede "Bitti": işlemi yap */
fun EditText.bitince(is_: () -> Unit) {
    imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    setOnEditorActionListener { _, eylem, olay ->
        val enter = olay?.keyCode == KeyEvent.KEYCODE_ENTER && olay.action == KeyEvent.ACTION_DOWN
        if (eylem == EditorInfo.IME_ACTION_DONE || eylem == EditorInfo.IME_ACTION_NEXT || enter) { is_(); true } else false
    }
}

/** TV'de 5 yanlış PIN'den sonra 1 dk bekleme (çocuk deneme-yanılma yapamasın) */
private var tvHata = 0
private var tvKilitBitis = 0L

/** PIN sor; doğruysa devam et */
fun Activity.pinSor(baslik: String = "PIN gir", devam: () -> Unit) {
    val a = Depo.oku(this)
    val g = pinGirdisi()
    val d = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
        .setTitle(baslik).setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(g, LinearLayout.LayoutParams(-1, -2)) })
        .setPositiveButton("Tamam", null).setNegativeButton("Vazgeç", null).create()
    d.setOnShowListener {
        val tamam = d.getButton(AlertDialog.BUTTON_POSITIVE)
        tamam.setOnClickListener {
            val simdi = android.os.SystemClock.elapsedRealtime()
            when {
                tvKilitBitis > simdi -> { g.text.clear(); g.error = "Çok fazla yanlış deneme. ${(tvKilitBitis - simdi) / 1000 + 1} sn bekle." }
                g.text.toString() == a.pin -> { tvHata = 0; d.dismiss(); devam() }
                else -> {
                    g.text.clear(); g.error = "PIN yanlış"; Depo.log(this, "TV'de yanlış PIN denemesi")
                    if (++tvHata >= 5) { tvHata = 0; tvKilitBitis = simdi + 60_000; Depo.log(this, "TV'de PIN 1 dk kilitlendi") }
                    g.requestFocus()
                }
            }
        }
        g.bitince { tamam.requestFocus(); tamam.performClick() }
        g.requestFocus()
    }
    d.show()
}

/** Kumandayla kullanılabilen saat seçici (yukarı/aşağı: değer, sağ/sol: saat ↔ dakika) */
fun Activity.saatSecici(baslik: String, mevcut: String, varsayilan: Pair<Int, Int>, sec: (String) -> Unit, kaldir: () -> Unit) {
    val p = mevcut.split(":")
    val (s0, d0) = if (p.size == 2) p[0].toInt() to p[1].toInt() else varsayilan
    val saat = NumberPicker(this).apply { minValue = 0; maxValue = 23; value = s0; setFormatter { "%02d".format(it) }; wrapSelectorWheel = true
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS }
    val dkAdim = 5
    val dakikalar = (0 until 60 step dkAdim).map { "%02d".format(it) }.toTypedArray()
    val dakika = NumberPicker(this).apply {
        minValue = 0; maxValue = dakikalar.size - 1; displayedValues = dakikalar; wrapSelectorWheel = true
        value = ((d0 + dkAdim / 2) / dkAdim).coerceAtMost(dakikalar.size - 1)
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
    val satir = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(dp(24), dp(12), dp(24), 0)
        addView(saat); addView(TextView(context).apply { text = ":"; textSize = 28f; setTextColor(Color.WHITE); setPadding(dp(16), 0, dp(16), 0) }); addView(dakika)
    }
    AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
        .setTitle(baslik).setView(satir)
        .setPositiveButton("Tamam") { _, _ -> sec("%02d:%02d".format(saat.value, dakika.value * dkAdim)) }
        .setNeutralButton("Sınırı kaldır") { _, _ -> kaldir() }
        .setNegativeButton("Vazgeç", null)
        .create().apply { setOnShowListener { saat.requestFocus() } }.show()
}
