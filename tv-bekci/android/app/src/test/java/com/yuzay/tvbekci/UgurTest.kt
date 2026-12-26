package com.yuzay.tvbekci
import java.time.LocalTime
import org.junit.Test
import org.junit.Assert.*
class UgurTest {
 @Test fun tekrar(){
    val u=Ugur();u.add("Uğur Böceği")
    fun test(pos:Long,t:Long)=u.check("UGUR BOCEGI 8","medya",pos,t)
    assertNull(test(0,100));assertNull(test(90000,190));assertNotNull(test(0,200))
    u.grant(u.history(200).single().getString("id"),200)
    assertNull(test(0,201));assertTrue(u.history(201+Ugur.WEEK).isEmpty())
 }
 @Test fun ara(){
    val u=Ugur();u.add("abc",0);u.data.put("duraklat_bitis",150)
    assertNull(u.check("abc","tv",0,149));assertNotNull(u.check("abc","tv",0,150))
 }
 @Test fun gece(){
    fun active(hour:Int)=Ugur.inWindow(LocalTime.of(hour,0),LocalTime.of(21,0),LocalTime.of(7,0))
    assertTrue(active(21));assertTrue(active(2));assertFalse(active(7));assertFalse(active(12))
 }
 @Test fun mod(){
    val u=Ugur();assertFalse(u.away(5000))
    u.data.put("mod","otomatik").put("son",100)
    assertFalse(u.away(999));assertTrue(u.away(1000))
 }
}
