package com.erenkng.canliceviri

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.erenkng.canliceviri.engine.sign.AslReader
import com.erenkng.canliceviri.engine.sign.FaceReader
import com.erenkng.canliceviri.engine.sign.SignCutter
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignShape
import com.erenkng.canliceviri.engine.sign.TaughtReader
import com.erenkng.canliceviri.engine.sign.TaughtSign
import com.erenkng.canliceviri.ui.sign.HandLight
import com.erenkng.canliceviri.ui.sign.Mime
import com.erenkng.canliceviri.ui.sign.pictureIn
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kameradan gelen noktaların işarete, soruya ve ışığa dönüşmesi. */
class SignTest {
    private fun cut(signer: FakeSigner): List<List<SignFrame>> {
        val cutter = SignCutter()
        return signer.frames.mapNotNull(cutter::add)
    }

    private fun List<SignFrame>.length() = last().time - first().time

    // Kesme

    @Test
    fun `isaret el kalkinca baslar, inince biter`() {
        for (fps in listOf(10, 15, 30)) {
            val signs = cut(FakeSigner(fps = fps).rest(600).sign(Motions.hello, 900).rest(800))
            assertEquals("saniyede $fps kare", 1, signs.size)
            assertTrue("${signs[0].length()} ms, saniyede $fps kare", signs[0].length() in 750..1300)
        }
    }

    @Test
    fun `art arda isaretler el inmeden de ayrilir`() {
        val signs = cut(FakeSigner().rest(300).sign(Motions.water, lower = false).hold(Motions.water, 700).sign(Motions.thanks).rest(600))
        assertEquals(2, signs.size)
    }

    @Test
    fun `havada ya da kucakta duran el isaret sayilmaz`() {
        assertEquals("kaldırılıp tutulan el tek işarettir", 1, cut(FakeSigner().rest(300).sign(Motions.water, lower = false).hold(Motions.water, 6000)).size)
        for (ms in listOf(300L, 700L)) {
            val signer = FakeSigner().rest(300).sign(Motions.water, lower = false).hold(Motions.water, 900)
            assertEquals("beklerken $ms ms'de inen el", 1, cut(signer.shoot(ms) { t -> Hand(0f, -0.42f + 1.9f * t, FloatArray(5)) to null }.rest(600)).size)
        }
        assertEquals(0, cut(FakeSigner().lap(4000)).size)
    }

    /** Elleri baştan beri havada duran kişi: bardak tutan, kollarını kavuşturan, resimdeki biri. */
    private val still: Motion = { Hand(-0.15f, 0.5f, FloatArray(5)) to Hand(0.6f, 0.7f, FloatArray(5)) }

    @Test
    fun `eli bastan beri havada duran kisi isaret yapmis sayilmaz`() {
        for (fps in listOf(7, 15, 30)) {
            assertEquals("saniyede $fps kare", 0, cut(FakeSigner(fps = fps).nobody(1000).shoot(8000, still)).size)
            assertEquals("titreyen telefon, saniyede $fps kare", 0, cut(FakeSigner(fps = fps, shake = 0.02f).nobody(1000).shoot(8000, still)).size)
        }
        val cutter = SignCutter()
        for (frame in FakeSigner().nobody(1000).shoot(2000, still).frames) {
            cutter.add(frame)
            assertTrue("ekranda da işaret başlamış görünmez", cutter.going.isEmpty())
        }
        assertEquals("durduktan sonra yaptığı işaret okunur", 1, cut(FakeSigner().nobody(1000).shoot(2000, still).sign(Motions.thanks).rest(600)).size)
    }

    @Test
    fun `kipirdamayan kisiye yaklasan telefon isaret baslatmaz`() {
        for (fps in listOf(7, 24)) {
            val signer = FakeSigner(fps = fps, span = 0.06f, x = 0.3f).nobody(500)
            repeat(fps * 4) {
                signer.span += 0.24f / (fps * 4)
                signer.x -= 0.3f / (fps * 4)
                signer.shoot(1, still)
            }
            assertEquals("saniyede $fps kare", 0, cut(signer.shoot(3000, still)).size)
        }
    }

    @Test
    fun `uzaktaki kisinin sicrayan elleri isaret sayilmaz, yaklasinca okunur`() {
        for (fps in listOf(7, 24)) {
            val far = FakeSigner(fps = fps, span = 0.07f).nobody(1000).rest(600)
            repeat(6) { far.shoot(500, still).sign(Motions.thanks).rest(500) }
            assertEquals("saniyede $fps kare", 0, cut(far).size)
            far.span = 0.2f
            assertEquals("yaklaşınca, saniyede $fps kare", 1, cut(far.rest(600).sign(Motions.thanks).rest(600)).size)
        }
    }

    @Test
    fun `bir el arada oburunun yerinde gorununce hareket sayilmaz`() {
        val signer = FakeSigner().nobody(1000).shoot(6000, still)
        val doubled = signer.frames.mapIndexed { i, f ->
            if (i / 4 % 3 != 1) return@mapIndexed f
            val points = f.points.copyOf()
            f.points.copyInto(points, SignFrame.LEFT_HAND * 3, SignFrame.RIGHT_HAND * 3, (SignFrame.RIGHT_HAND + SignFrame.HAND_POINTS) * 3)
            SignFrame(f.time, points, f.ratio)
        }
        val cutter = SignCutter()
        assertEquals(0, doubled.mapNotNull(cutter::add).size)
    }

    @Test
    fun `hazir kelimelerin karsiliklari eksiksiz`() {
        val words = File("src/main/assets/isaret/asl.tsv").useLines { AslReader.parse(it) }
        assertEquals(250, words.size)
        assertEquals("aynı ad", 250, words.map { it.key }.toSet().size)
        assertEquals("aynı karşılık", 250, words.map { it.turkish }.toSet().size)
        for (word in words) for (text in listOf(word.turkish, word.english!!)) assertTrue(word.key, text.isNotBlank() && text == text.trim())
    }

    @Test
    fun `kareler model icin esit araliga gelir`() {
        fun frame(time: Long, x: Float, hand: Float) = SignFrame(time, FloatArray(SignFrame.COUNT * 3) { if (it < SignFrame.LEFT_HAND * 3) x else hand }, 0.75f)
        val even = AslReader.even(listOf(frame(1000, 0f, Float.NaN), frame(1100, 1f, 0.5f), frame(1130, 1f, 0.5f), frame(1250, 0f, Float.NaN)))
        assertEquals(listOf(1000L, 1040, 1080, 1120, 1160, 1200, 1240), even.map { it.time })
        assertEquals("ara konum", listOf(0f, 0.4f, 0.8f, 1f, 0.75f, 0.417f, 0.083f), even.map { Math.round(it.points[0] * 1000) / 1000f })
        assertEquals("yarı yarıya görülen el yakın kareden", listOf(false, false, true, true, true, false, false), even.map { it.sees(SignFrame.LEFT_HAND) })
        assertEquals(1, AslReader.even(listOf(frame(5, 0f, 0f))).size)
    }

    @Test
    fun `olasiliklarin toplami birdir`() {
        val chances = AslReader.softmax(floatArrayOf(400f, 398f, -900f))
        assertEquals(1f, chances.sum(), 1e-4f)
        assertEquals(0.88f, chances[0], 0.01f)
    }

    @Test
    fun `telefonu tutan elin titremesi hareket sayilmaz`() {
        fun signer() = FakeSigner(shake = 0.02f).rest(300)
        assertEquals("havada duran el", 1, cut(signer().sign(Motions.water, lower = false).hold(Motions.water, 5000)).size)
        assertEquals("ayrılan işaretler", 2, cut(signer().sign(Motions.water, lower = false).hold(Motions.water, 700).sign(Motions.thanks).rest(600)).size)
    }

    @Test
    fun `agir yapilan isaret yarida kesilmez`() {
        val signs = cut(FakeSigner().rest(300).sign(Motions.thanks, 2000).rest(600))
        assertEquals(1, signs.size)
        assertTrue("${signs[0].length()} ms", signs[0].length() > 1900)
    }

    @Test
    fun `hic durmadan suren hareket de okunur`() {
        val signs = cut(FakeSigner().rest(300).sign({ t -> Motions.hello(t * 8 % 1f) }, 9000).rest(600))
        assertTrue("${signs.size}", signs.size >= 2)
        assertTrue(signs.all { it.length() < 3700 })
    }

    @Test
    fun `bir iki karede kaybolan el isareti bolmez`() {
        val signer = FakeSigner().rest(300).sign(Motions.coffee, 1200).rest(600)
        val lost = signer.frames.mapIndexed { i, f -> if (i % 9 == 4 || i % 9 == 5) SignFrame(f.time, f.points.copyOf().also { it.fill(Float.NaN, SignFrame.RIGHT_HAND * 3) }, f.ratio) else f }
        val cutter = SignCutter()
        assertEquals(1, lost.mapNotNull(cutter::add).size)
    }

    @Test
    fun `kareler seyrekken de isaret kacmaz ve bolunmez`() {
        for (fps in listOf(7, 10, 15)) {
            assertEquals("kısa işaret, saniyede $fps kare", 1, cut(FakeSigner(fps = fps).rest(600).shoot(500) { Hand(0f, -0.4f, FloatArray(5)) to null }.rest(900)).size)
            val signer = FakeSigner(fps = fps).rest(600).sign(Motions.coffee, 1500).rest(900)
            val middle = signer.frames.size / 2
            val lost = signer.frames.mapIndexed { i, f -> if (i in middle..middle + 1) SignFrame(f.time, FloatArray(SignFrame.COUNT * 3) { Float.NaN }, f.ratio) else f }
            val cutter = SignCutter()
            assertEquals("iki karede bulunamayan el, saniyede $fps kare", 1, lost.mapNotNull(cutter::add).size)
        }
    }

    // Öğretilen işaret

    private fun shape(motion: Motion, signer: FakeSigner, ms: Long) = SignShape.of(cut(signer.rest(300).sign(motion, ms).rest(600)).single())

    private val teacher = Motions.all.map { (meaning, motion) ->
        TaughtSign(meaning, List(3) { shape(motion, FakeSigner(seed = it + 1, x = 0.02f * it), 800L + 100 * it) })
    }

    private fun read(motion: Motion, signer: FakeSigner, ms: Long = 1000, known: List<TaughtSign> = teacher): List<Pair<String, Float>> {
        val signs = cut(signer.rest(300).sign(motion, ms).rest(600))
        if (signs.size != 1) return listOf("${signs.size} parça" to signs.sumOf { it.length() }.toFloat())
        return runBlocking { TaughtReader { known }.read(signs[0]).map { it.word.turkish to it.chance } }
    }

    @Test
    fun `ogretilen isaret baskasi baska uzaklikta ve hizda yapinca da taninir`() {
        val people = listOf(
            "aynı kişi" to { FakeSigner(seed = 9) },
            "uzakta ve yanda" to { FakeSigner(span = 0.17f, x = -0.08f, y = 0.1f, seed = 10) },
            "yakında" to { FakeSigner(span = 0.36f, y = 0.05f, seed = 11) },
            "solak" to { FakeSigner(leftHanded = true, seed = 12) },
            "saniyede 10 kare" to { FakeSigner(fps = 10, seed = 13) },
        )
        for ((who, signer) in people) for ((meaning, motion) in Motions.all) for (ms in listOf(650L, 1500L)) {
            val found = read(motion, signer(), ms)
            val name = "$who, $meaning, $ms ms: $found"
            println(name)
            assertEquals(name, meaning, found.firstOrNull()?.first)
            assertTrue(name, found[0].second > 0.5f)
        }
    }

    @Test
    fun `ogretilmeyen isaret bilinenlerden biri sanilmaz`() {
        assertEquals(emptyList<Any>(), read(Motions.strange, FakeSigner(seed = 20)))
        for ((meaning, motion) in Motions.all) {
            val others = teacher.filter { it.meaning != meaning }
            val best = read(motion, FakeSigner(seed = 21), known = others).firstOrNull()
            val right = read(motion, FakeSigner(seed = 21)).first()
            assertTrue("$meaning: doğrusu $right, yanlışı $best", best == null || right.second > best.second + 0.05f)
        }
    }

    @Test
    fun `iki isarete birden benzeyen hareket yazilmaz, sorulur`() {
        val twin = TaughtSign("süt", List(3) { shape(Motions.water, FakeSigner(seed = 30 + it), 900) })
        val found = read(Motions.water, FakeSigner(seed = 22), known = teacher + twin)
        assertEquals(setOf("su", "süt"), found.take(2).map { it.first }.toSet())
        assertTrue("$found", found.all { it.second < 0.5f })
        assertTrue("$found", found[0].second >= found[1].second && found[1].second > 0.25f)
    }

    // Yüz

    private fun face(signer: FakeSigner) =
        FaceReader().also { reader -> signer.frames.forEach { reader.add(it, signing = it.sees(SignFrame.RIGHT_HAND)) } }

    @Test
    fun `kalkan ya da catilan kas soru demektir`() {
        for (away in listOf(0.6f, -0.6f)) {
            assertTrue("$away", face(FakeSigner().rest(1000).apply { brows = away }.sign(Motions.water)).asking)
            assertFalse("bir anlık kıpırtı, $away", face(FakeSigner().rest(1000).apply { brows = away }.sign(Motions.water, 100).apply { brows = 0f }.sign(Motions.water)).asking)
            assertFalse("cevap beklerken, $away", face(FakeSigner().rest(1000).sign(Motions.water).apply { brows = away }.rest(1500)).asking)
        }
        assertFalse("kaşı hep kalkık duran", face(FakeSigner().apply { brows = 0.5f }.rest(1000).sign(Motions.water, 3000)).asking)
    }

    @Test
    fun `egilen basin kasi catik sayilmaz`() {
        fun bent(bow: Float, brows: Float) = face(FakeSigner().rest(1000).also { it.bow = bow; it.brows = brows }.sign(Motions.water))
        assertFalse("öne eğilince kaş çatık ölçülür", bent(0.22f, -0.4f).asking)
        assertFalse("arkaya yatınca kalkık ölçülür", bent(-0.22f, 0.4f).asking)
        assertTrue("öne eğilip kaşını kaldıran soruyor", bent(0.22f, 0.1f).asking)
    }

    @Test
    fun `karsidaki degisince duragan yuz yeniden ogrenilir`() {
        val first = FakeSigner().rest(3000)
        assertFalse("ilki gitti, kaşları yüksek duran biri geldi", face(first.nobody(1200).apply { brows = 0.6f }.rest(300).sign(Motions.water)).asking)
        assertTrue("ikincisi de sorabilir", face(first.rest(1000).apply { brows = 0f }.sign(Motions.water)).asking)
    }

    @Test
    fun `yuz yalniz son isaretin uzerine okunur`() {
        val signer = FakeSigner().rest(1000).apply { brows = 0.6f }.sign(Motions.water).apply { brows = 0f }
        for (side in listOf(0.2f, -0.2f, 0.2f, -0.2f, 0f)) signer.apply { turn = side }.rest(200)
        val reader = face(signer)
        assertTrue(reader.asking && reader.refusing)
        reader.signed(signer.time)
        assertFalse(reader.asking || reader.refusing)
    }

    @Test
    fun `iki yana sallanan bas hayir demektir`() {
        fun nod(vararg turns: Float, each: Long = 200) = FakeSigner().rest(500).also { s -> turns.forEach { t -> s.turn = t; s.rest(each) } }
        assertTrue(face(nod(0.2f, -0.2f, 0.2f, -0.2f)).refusing)
        assertFalse("bir yana bakıp dönmek", face(nod(0.2f, 0f)).refusing)
        assertFalse("ağır ağır etrafa bakmak", face(nod(0.2f, -0.2f, 0.2f, -0.2f, each = 900)).refusing)
        assertFalse("işaret ederken hafifçe oynayan baş", face(nod(0.07f, -0.07f, 0.07f, -0.07f, 0.07f)).refusing)
        val reader = face(nod(0.2f, -0.2f, 0.2f, -0.2f))
        reader.nextSentence()
        assertFalse("yeni cümle", reader.refusing)
    }

    // Işık

    private val panel = Rect(8f, 36f, 376f, 527f)
    private fun HandLight.on(now: Long) = fall(70, 150, 384f, 832f, panel, now)

    @Test
    fun `isik elin ustune duser, el gidince soner`() {
        val signer = FakeSigner()
        val light = HandLight(signer.frame(Hand(-0.4f, 0.2f, FloatArray(5)), null))
        val heat = checkNotNull(light.on(1000)).copyOf()
        val at = heat.indices.maxBy { heat[it] }.let { Offset((it % 70 + 0.5f) * 384 / 70, (it / 70 + 0.5f) * 832 / 150) }
        assertTrue("$at", at.x in 90f..170f && at.y in 280f..400f)
        light.frame = null
        assertTrue(checkNotNull(light.on(1100)).max() in 0.4f..0.6f)
        light.on(3000)
        assertNull("sönünce çizim durur", light.on(3100))
    }

    @Test
    fun `ekran cizilmese de sonen isik beklenmez`() = runTest {
        val light = HandLight(FakeSigner().frame(Hand(-0.4f, 0.2f, FloatArray(5)), null))
        light.on(1000)
        var frames = 0
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                check(++frames < 1000)
                return onFrame(frames * 16_000_000L)
            }
        }
        withContext(clock) { light.fade() }
        assertTrue("$frames", frames in 50..80)
    }

    @Test
    fun `isik goruntunun disina tasmaz`() {
        for (wide in listOf(panel, Rect(414f, 36f, 812f, 732f), Rect(8f, 8f, 376f, 200f))) {
            val picture = pictureIn(wide, 0.75f)
            val light = HandLight(FakeSigner(x = -0.2f, y = 0.3f).frame(Hand(-0.5f, 0.5f, FloatArray(5)), Hand(0.6f, -1f, FloatArray(5))))
            val heat = checkNotNull(light.fall(160, 150, 820f, 740f, wide, 1000))
            for (i in heat.indices) if (heat[i] > 0f) {
                val cell = Rect(Offset(i % 160 * 820f / 160, i / 160 * 740f / 150), androidx.compose.ui.geometry.Size(820f / 160, 740f / 150))
                assertTrue("$wide $cell", picture.contains(cell.center) && cell.left >= picture.left - 0.01f && cell.bottom <= picture.bottom + 0.01f)
            }
        }
    }

    @Test
    fun `goruntu panele sigar, eller kadrajdan cikacaksa kuculur`() {
        assertEquals("telefon", panel, pictureIn(panel, 0.75f))
        for (room in listOf(Rect(0f, 0f, 368f, 190f), Rect(0f, 0f, 390f, 690f), Rect(0f, 0f, 700f, 400f), Rect(0f, 0f, 390f, 390f))) for (ratio in listOf(0.75f, 4f / 3)) {
            val at = pictureIn(room, ratio)
            assertTrue("$room $ratio: $at", at.left >= 0 && at.top >= 0 && at.right <= room.right && at.bottom <= room.bottom)
            val sides = at.width / at.height / ratio
            assertTrue("yanlardan en çok beşte biri kırpılır: $room $ratio $sides", sides > 0.79f)
        }
    }

    @Test
    fun `ornek kisi hep kadrajda kalir`() {
        for (tenth in 0..300) {
            val frame = Mime.at(tenth / 10f)
            for (p in 0 until SignFrame.COUNT) if (frame.sees(p)) {
                assertTrue("$tenth $p", frame.points[p * 3] in 0f..1f && frame.points[p * 3 + 1] in 0f..1f)
            }
        }
    }
}
