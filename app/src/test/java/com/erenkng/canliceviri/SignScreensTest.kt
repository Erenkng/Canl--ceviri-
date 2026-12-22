package com.erenkng.canliceviri

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.erenkng.canliceviri.data.ThemeChoice
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignShape
import com.erenkng.canliceviri.engine.sign.SignWord
import com.erenkng.canliceviri.engine.sign.TaughtSign
import com.erenkng.canliceviri.ui.sheet.SignSheetActions
import com.erenkng.canliceviri.ui.sheet.SignsContent
import com.erenkng.canliceviri.ui.sign.HandLight
import com.erenkng.canliceviri.ui.sign.Lesson
import com.erenkng.canliceviri.ui.sign.Mime
import com.erenkng.canliceviri.ui.sign.Picture
import com.erenkng.canliceviri.ui.sign.Sight
import com.erenkng.canliceviri.ui.sign.SignStage
import com.erenkng.canliceviri.ui.sign.SignState
import com.erenkng.canliceviri.ui.sign.SignedWord
import com.erenkng.canliceviri.ui.sign.on
import com.erenkng.canliceviri.ui.stage.CoverState
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.Iris
import com.erenkng.canliceviri.ui.stage.ReplyScreen
import com.erenkng.canliceviri.ui.stage.Stage
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.theme.CeviriTheme
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Material
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** İşaret bölümünün resimleri. Kameranın yerinde, noktaları bilinen çizilmiş bir figür durur. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-420dpi", application = android.app.Application::class)
class SignScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val phone = Insets(top = 36f, bottom = 24f)

    @Before
    fun freezeClock() {
        rule.mainClock.autoAdvance = false
    }

    private fun word(turkish: String, english: String) = SignWord(english, turkish, english)
    private fun said(vararg words: Pair<String, String>) = words.map { (tr, en) -> SignedWord(word(tr, en), tr) }
    private val shape = SignShape(FloatArray(SignShape.STEPS * SignShape.STRIDE))
    private fun taught(vararg meanings: String) = meanings.map { TaughtSign(it, listOf(shape)) }

    private val ready = SignState(Sight.Ready, known = 250)
    private val conversation = Conversation(
        packs = mapOf(Language.Turkish to Pack.Ready, Language.English to Pack.Ready), draft = "Yarın görüşelim mi?", draftTranslation = "Shall we meet tomorrow?",
    )

    private fun sign(
        name: String, sign: SignState, material: Material = Material.Yosun, camera: Boolean = true, front: Boolean = false,
        bright: Boolean = false, insets: Insets = phone, fold: Fold? = null, multiWindow: Boolean = false, fontScale: Float = 1f,
        cover: CoverState = CoverState.Unsupported,
    ) = shoot(name) {
        val density = LocalDensity.current
        val pose = if (camera) Signer else Mime.at(Mime.STILL)
        val picture: @Composable () -> Unit = { Picture(Signer.ratio) { Figure(front, bright) } }
        val stage = SignStage(sign, light = HandLight(pose) { front }, motion = { 0.5f }, camera = picture.takeIf { camera })
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            CeviriTheme(material, ThemeChoice.Dark) {
                Stage(Conversation(mode = Mode.Sign), { 0f }, StageActions(), insets, fold, multiWindow, true, cover, sign = stage)
            }
        }
    }

    private fun shoot(name: String, settle: Long = 1500, content: @Composable () -> Unit) {
        rule.setContent(content)
        rule.mainClock.advanceTimeBy(settle)
        rule.onRoot().captureRoboImage("build/ekranlar/$name.png")
    }

    @Test fun izin() = sign("70-isaret-izin", SignState(known = 250), camera = false)

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun izinKucukBuyukYazi() = sign("86-isaret-izin-kucuk-buyuk-yazi", SignState(), camera = false, insets = Insets(top = 24f, bottom = 48f), fontScale = 1.3f)

    @Test fun hazir() = sign("71-isaret-hazir", ready)

    @Test fun uzakta() = sign("85-isaret-uzakta", ready.copy(sight = Sight.Far))

    @Test fun isaretEdiyor() = sign(
        "72-isaret-ediyor",
        ready.copy(sight = Sight.Signing, words = said("su" to "water", "nerede" to "where"), asking = true, past = listOf("Merhaba", "Anne hasta")),
    )

    @Test fun secenekler() = sign(
        "73-isaret-secenekler",
        ready.copy(
            words = said("kitap" to "book", "nerede" to "where"), asking = true, options = listOf(word("neden", "why"), word("kim", "who")),
        ), Material.Kil, bright = true,
    )

    @Test fun eminDegil() = sign(
        "74-isaret-emin-degil",
        ready.copy(
            words = said("anne" to "mom"), unsure = true, options = listOf(word("ev", "home"), word("uyku", "sleep"), word("yarın", "tomorrow")),
            taught = taught("teşekkürler", "kahve"),
        ), Material.Sedef, front = true,
    )

    @Test fun ogretiyor() = sign(
        "75-isaret-ogretiyor", ready.copy(sight = Sight.Signing, known = 0, lesson = Lesson("teşekkürler", listOf(shape))), Material.GeceTasi,
    )

    @Test fun ogrenildi() = sign("76-isaret-ogrenildi", ready.copy(taught = taught("teşekkürler"), lesson = Lesson("teşekkürler", List(3) { shape })))

    @Test @Config(qualifiers = "w820dp-h740dp-xhdpi")
    fun katlanir() = sign(
        "77-isaret-katlanir", ready.copy(sight = Sight.Signing, words = said("baba" to "dad", "nerede" to "where"), asking = true),
        fold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true),
    )

    @Test @Config(qualifiers = "w384dp-h860dp-420dpi")
    fun masada() = sign(
        "78-isaret-masada", ready.copy(words = said("süt" to "milk"), past = listOf("Merhaba")),
        fold = Fold(Rect(0f, 430f, 384f, 430f), vertical = false, halfOpen = true, separating = true),
    )

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun kucukBuyukYazi() = sign(
        "79-isaret-kucuk-buyuk-yazi", ready.copy(words = said("tuvalet" to "toilet", "nerede" to "where"), options = listOf(word("kim", "who"))),
        insets = Insets(top = 24f, bottom = 48f), fontScale = 1.3f,
    )

    @Test @Config(qualifiers = "w384dp-h400dp-420dpi")
    fun bolunmus() = sign("80-isaret-bolunmus", ready.copy(words = said("evet" to "yes")), insets = Insets(), multiWindow = true)

    @Test @Config(qualifiers = "w832dp-h384dp-420dpi")
    fun yan() = sign("81-isaret-yan", ready.copy(words = said("iyi" to "good")), insets = Insets(left = 36f, bottom = 24f))

    /** Çevir bölümünden işaret bölümüne geçişin ortası. */
    @Test fun mercek() {
        val old = conversation.copy(mode = Mode.Write)
        val light = HandLight()
        val iris = Iris(light)
        var state by mutableStateOf(old)
        lateinit var scope: CoroutineScope
        rule.setContent {
            scope = rememberCoroutineScope()
            CeviriTheme(Material.Yosun, if (state.mode == Mode.Sign) ThemeChoice.Dark else ThemeChoice.Light) {
                Box(with(iris) { Modifier.fillMaxSize().follow() }) {
                    val stage = SignStage(ready, light = light, camera = { })
                    Stage(state, { 0f }, StageActions(), phone, null, false, true, CoverState.Unsupported, sign = stage)
                    iris.Curtain()
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        val photo = rule.onRoot().captureToImage()
        rule.onRoot().performTouchInput { down(Offset(width * 0.68f, height * 0.5f)); up() }
        rule.runOnIdle { scope.launch { iris.turn(false, rule.density.density, { photo }) { state = state.copy(mode = Mode.Sign) } } }
        rule.mainClock.advanceTimeBy(330)
        rule.onRoot().captureRoboImage("build/ekranlar/85-mercek.png")
    }

    @Test fun cevap() = shoot("82-isaret-cevap") {
        CeviriTheme(Material.Yosun, ThemeChoice.Dark) {
            ReplyScreen("Doktor on dakika sonra gelecek, burada bekleyebilirsin", Language.Turkish, true, { 0.6f }, {}, {})
        }
    }

    @Test fun isaretler() = shoot("83-isaretler") {
        CeviriTheme(Material.Yosun, ThemeChoice.Dark) {
            Box(Modifier.fillMaxWidth().background(LocalPalette.current.panel)) {
                SignsContent(ready.copy(taught = taught("teşekkürler", "kahve", "geçmiş olsun")), 250, SignSheetActions())
            }
        }
    }

    @Test fun cubukArkaEkranli() = shoot("84-cubuk-arka-ekranli") {
        CeviriTheme(Material.Yosun, ThemeChoice.Light) {
            Stage(Conversation(packs = mapOf(Language.Turkish to Pack.Ready)), { 0f }, StageActions(), phone, null, false, true, CoverState.Available)
        }
    }
}

/** Örnek kişinin, telefonun çektiği 3:4 görüntüdeki yeri. */
private val Signer = Mime.at(Mime.STILL).let { mime ->
    val points = mime.points.copyOf()
    for (i in points.indices step 3) {
        points[i] = 0.5f + (points[i] - 0.5f) * Mime.RATIO * 0.62f / 0.75f
        points[i + 1] = 0.13f + points[i + 1] * 0.62f
    }
    SignFrame(0, points, 0.75f)
}

/** [Signer] duruşundaki kişinin düz renklerle çizilmiş hâli. */
@Composable
private fun Figure(front: Boolean, bright: Boolean) = Canvas(Modifier.fillMaxSize()) {
    val pose = Signer
    val panel = Rect(Offset.Zero, size)
    fun at(point: Int) = pose.on(panel, point, front)
    val unit = (at(SignFrame.LEFT_EYE) - at(SignFrame.RIGHT_EYE)).getDistance()
    val wall = if (bright) listOf(Color(0xFFEDE6DA), Color(0xFFCDBFA9)) else listOf(Color(0xFF4C5A60), Color(0xFF22292C))
    drawRect(Brush.verticalGradient(wall))
    val skin = Color(0xFFC98F6B)
    val face = at(SignFrame.NOSE)
    val shirt = if (bright) Color(0xFF3C5A73) else Color(0xFF8A9A8C)
    val neck = face + Offset(0f, unit * 1.9f)
    drawPath(
        Path().apply {
            moveTo(neck.x - unit * 0.6f, neck.y)
            cubicTo(neck.x - unit * 3.2f, neck.y + unit * 0.5f, neck.x - unit * 3.1f, neck.y + unit * 3, neck.x - unit * 3.2f, size.height * 1.1f)
            lineTo(neck.x + unit * 3.2f, size.height * 1.1f)
            cubicTo(neck.x + unit * 3.1f, neck.y + unit * 3, neck.x + unit * 3.2f, neck.y + unit * 0.5f, neck.x + unit * 0.6f, neck.y)
            close()
        }, shirt,
    )
    drawLine(skin, face, neck + Offset(0f, unit * 0.2f), unit * 1.1f, StrokeCap.Round)
    drawOval(Color(0xFF2A201B), face - Offset(unit * 1.3f, unit * 2f), Size(unit * 2.6f, unit * 3f))
    drawOval(skin, face - Offset(unit * 1.12f, unit * 1.45f), Size(unit * 2.24f, unit * 3f))
    for (hand in listOf(SignFrame.LEFT_HAND, SignFrame.RIGHT_HAND)) {
        val palm = (at(hand + 9) - at(hand)).getDistance()
        val out = if (at(hand).x < face.x) -1 else 1
        drawLine(shirt, Offset(neck.x + out * unit * 2.7f, size.height * 1.02f), at(hand) + Offset(0f, palm * 0.5f), unit * 1.3f, StrokeCap.Round)
        drawLine(skin, at(hand) + Offset(0f, palm * 0.4f), (at(hand) + at(hand + 9)) / 2f, palm * 0.7f, StrokeCap.Round)
        drawLine(skin, at(hand + 5), at(hand + 17), palm * 0.4f, StrokeCap.Round)
        for (finger in 0..4) for (joint in 0..2) {
            val from = hand + 1 + finger * 4 + joint
            drawLine(skin, at(from), at(from + 1), palm * 0.2f, StrokeCap.Round)
        }
    }
}
