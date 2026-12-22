package com.erenkng.canliceviri

import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.ThemeChoice
import com.erenkng.canliceviri.ui.sheet.HistoryContent
import com.erenkng.canliceviri.ui.sheet.LanguageContent
import com.erenkng.canliceviri.ui.sheet.PhraseActions
import com.erenkng.canliceviri.ui.sheet.PhrasesContent
import com.erenkng.canliceviri.ui.sheet.SettingsActions
import com.erenkng.canliceviri.ui.sheet.SettingsContent
import com.erenkng.canliceviri.ui.stage.Backdrop
import com.erenkng.canliceviri.ui.stage.CoverState
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.Intro
import com.erenkng.canliceviri.ui.stage.LOGO_BOX
import com.erenkng.canliceviri.ui.stage.RING
import com.erenkng.canliceviri.ui.stage.ShowScreen
import com.erenkng.canliceviri.ui.stage.Stage
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.theme.CeviriTheme
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Material
import com.erenkng.canliceviri.ui.welcome.Microphone
import com.erenkng.canliceviri.ui.welcome.Welcome
import com.erenkng.canliceviri.ui.welcome.WelcomeActions
import com.erenkng.canliceviri.ui.welcome.WelcomeStep
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ekranların resmini app/build/ekranlar içine çizer; CI bunları sürümle birlikte saklar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-420dpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val phone = Insets(top = 36f, bottom = 24f)

    @Before
    fun freezeClock() {
        rule.mainClock.autoAdvance = false
    }

    private fun turn(id: Long, speaker: Side, tr: String, other: String, theirs: Language = Language.English) =
        if (speaker == Side.Mine) Turn(id, 1_766_390_400_000, speaker, Language.Turkish, theirs, tr, other)
        else Turn(id, 1_766_390_400_000, speaker, theirs, Language.Turkish, other, tr)

    private val talk = Conversation(
        mode = Mode.Face, packs = mapOf(Language.Turkish to Pack.Ready),
        turns = listOf(
            turn(1, Side.Mine, "Merhaba, istasyona nasıl giderim?", "Hello, how do I get to the station?"),
            turn(2, Side.Theirs, "Düz gidin, ikinci sokaktan sola dönün.", "Go straight, then turn left on the second street."),
        ),
    )

    private fun shoot(name: String, settle: Long = 1500, content: @Composable () -> Unit) {
        rule.setContent(content)
        rule.mainClock.advanceTimeBy(settle)
        rule.onRoot().captureRoboImage("build/ekranlar/$name.png")
    }

    private fun stage(
        name: String, state: Conversation, theme: ThemeChoice = ThemeChoice.Light, material: Material = Material.Yosun,
        insets: Insets = phone, fold: Fold? = null, level: Float = 0.7f, multiWindow: Boolean = false, cover: CoverState = CoverState.Unsupported,
        fontScale: Float = 1f,
    ) = shoot(name) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            CeviriTheme(material, theme) { Stage(state, { level }, StageActions(), insets, fold, multiWindow, true, cover) }
        }
    }

    @Test fun karsilikli() = stage("01-karsilikli", talk)

    @Test fun karsilikliKoyu() = stage("02-karsilikli-koyu", talk, ThemeChoice.Dark)

    @Test fun karsidakiKonusuyor() = stage(
        "03-karsidaki-konusuyor",
        talk.copy(listening = Side.Theirs, live = Live(Side.Theirs, "It takes about ten", "Yaklaşık on")),
    )

    @Test fun benKonusuyorum() = stage(
        "04-ben-konusuyorum-koyu", talk.copy(listening = Side.Mine, live = Live(Side.Mine, "Yürüyerek ne kadar", "How long does it")), ThemeChoice.Dark,
    )

    @Test fun ilkAcilis() = stage("05-ilk-acilis", Conversation())

    @Test fun acilisEkrani() = stage("17-acilis-ekrani", Conversation(packs = talk.packs))

    @Test fun dinle() = stage(
        "06-dinle",
        talk.copy(
            mode = Mode.Listen, listening = Side.Theirs, live = Live(Side.Theirs, "and then we will", "sonra da"),
            turns = listOf(
                turn(1, Side.Theirs, "Bugün suyun şehirleri nasıl kurduğunu konuşacağız.", "Today we will talk about how water built cities."),
                turn(2, Side.Theirs, "İlk örnek İstanbul'un kemerleri.", "The first example is the aqueducts of Istanbul."),
            ),
        ),
    )

    @Test fun cevir() = stage("07-cevir", talk.copy(mode = Mode.Write, draft = "Bu trende yer ayırtmam gerekiyor mu?", draftTranslation = "Do I need to reserve a seat on this train?"))

    @Test fun cevirKlavye() = stage(
        "08-cevir-klavye", talk.copy(mode = Mode.Write, draft = "Hesabı alabilir miyim?", draftTranslation = "Can I have the bill?"),
        ThemeChoice.Dark, insets = phone.copy(keyboard = 300f),
    )

    @Test fun kil() = stage("09-kil", talk.copy(listening = Side.Mine), material = Material.Kil)

    @Test fun sedef() = stage("10-sedef", talk.copy(listening = Side.Mine), material = Material.Sedef)

    @Test fun geceTasi() = stage("11-gece-tasi", talk.copy(listening = Side.Mine), ThemeChoice.Dark, Material.GeceTasi)

    @Test fun arapca() = stage(
        "12-arapca",
        Conversation(
            mode = Mode.Face, theirs = Language.Arabic, packs = mapOf(Language.Turkish to Pack.Ready, Language.Arabic to Pack.Ready),
            turns = listOf(turn(1, Side.Mine, "Teşekkür ederim, çok yardımcı oldunuz.", "شكراً لك، لقد ساعدتني كثيراً.", Language.Arabic)),
            notice = Notice.NoVoice(Language.Arabic),
        ),
    )

    @Test fun konusmaPaketi() = stage("30-konusma-paketi", talk.copy(notice = Notice.FasterSpeech(Language.Turkish)))

    @Test fun konusmaPaketiBuyuk() = stage("31-konusma-paketi-buyuk", talk.copy(notice = Notice.FasterSpeech(Language.Turkish)), fontScale = 1.5f)

    @Test fun buyukYazi() = stage("13-buyuk-yazi", talk, fontScale = 1.5f)

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun kucukTelefon() = stage("14-kucuk-telefon", talk, insets = Insets(top = 24f, bottom = 48f))

    @Test @Config(qualifiers = "w820dp-h740dp-xhdpi")
    fun katlanirAcik() = stage(
        "20-katlanir-acik", talk.copy(listening = Side.Theirs, live = Live(Side.Theirs, "It takes about ten", "Yaklaşık on")),
        fold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true), cover = CoverState.Available,
    )

    @Test @Config(qualifiers = "w820dp-h740dp-xhdpi")
    fun katlanirDinle() = stage(
        "21-katlanir-dinle", talk.copy(mode = Mode.Listen), ThemeChoice.Dark,
        fold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true),
    )

    @Test @Config(qualifiers = "w384dp-h860dp-420dpi")
    fun masadaYariKapali() = stage(
        "22-masada-yari-kapali", talk, fold = Fold(Rect(0f, 430f, 384f, 430f), vertical = false, halfOpen = true, separating = true),
    )

    @Test @Config(qualifiers = "w412dp-h372dp-420dpi")
    fun kapak() = stage("23-kapak", talk, ThemeChoice.Dark)

    @Test @Config(qualifiers = "w384dp-h400dp-420dpi")
    fun bolunmusEkran() = stage("24-bolunmus-ekran", talk, insets = Insets(), multiWindow = true)

    @Test @Config(qualifiers = "w832dp-h384dp-420dpi")
    fun yanCevrilmis() = stage("25-yan-cevrilmis", talk, insets = Insets(left = 36f, bottom = 24f))

    private fun welcome(
        name: String, step: WelcomeStep, theme: ThemeChoice = ThemeChoice.Light, material: Material = Material.Yosun,
        state: Conversation = Conversation(), microphone: Microphone = Microphone.NotAsked,
        insets: Insets = phone, fold: Fold? = null, multiWindow: Boolean = false, fontScale: Float = 1f,
    ) = shoot(name) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            CeviriTheme(material, theme) { Welcome(state, step, microphone, WelcomeActions(), StageActions(), insets, fold, multiWindow) }
        }
    }

    @Test fun tanitimMerhaba() = welcome("50-tanitim-merhaba", WelcomeStep.Hello)

    @Test fun tanitimDiller() = welcome("51-tanitim-diller", WelcomeStep.Languages, ThemeChoice.Dark)

    @Test fun tanitimRenk() = welcome("52-tanitim-renk", WelcomeStep.Look, material = Material.Kil)

    @Test fun tanitimMikrofon() = welcome("53-tanitim-mikrofon", WelcomeStep.Microphone, ThemeChoice.Dark)

    @Test fun tanitimIzinsiz() = welcome("54-tanitim-izinsiz", WelcomeStep.Microphone, microphone = Microphone.Denied)

    @Test fun tanitimHazir() = welcome("55-tanitim-hazir", WelcomeStep.Microphone, microphone = Microphone.Allowed)

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun tanitimBuyukYazi() = welcome(
        "56-tanitim-buyuk-yazi", WelcomeStep.Languages, state = Conversation(theirs = Language.Ukrainian),
        insets = Insets(top = 24f, bottom = 48f), fontScale = 1.3f,
    )

    @Test @Config(qualifiers = "w820dp-h740dp-xhdpi")
    fun tanitimKatlanir() = welcome(
        "57-tanitim-katlanir", WelcomeStep.Look, ThemeChoice.Dark,
        fold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true),
    )

    @Test @Config(qualifiers = "w384dp-h400dp-420dpi")
    fun tanitimBolunmus() = welcome("58-tanitim-bolunmus", WelcomeStep.Languages, insets = Insets(), multiWindow = true)

    @Test @Config(qualifiers = "w832dp-h384dp-420dpi")
    fun tanitimYan() = welcome("59-tanitim-yan", WelcomeStep.Hello, ThemeChoice.Dark, insets = Insets(left = 36f, bottom = 24f))

    /** Logodan uygulamaya geçişin ara kareleri. */
    @Test
    fun acilis() {
        val intro = Intro(done = false)
        intro.takeOver()
        rule.setContent {
            LaunchedEffect(Unit) { intro.play() }
            CeviriTheme(Material.Yosun, ThemeChoice.Dark) {
                Stage(Conversation(packs = talk.packs), { 0f }, StageActions(), phone, null, false, true, CoverState.Unsupported, intro = intro)
            }
        }
        listOf(0L, RING.toLong(), 220L, 100L, 160L, 340L).forEachIndexed { i, step ->
            rule.mainClock.advanceTimeBy(step)
            rule.onRoot().captureRoboImage("build/ekranlar/60-acilis-${i + 1}.png")
        }
    }

    /** Telefonun çizdiği açılış resmi ile uygulamanın devraldığı logo üst üste gelmeli, yoksa geçişte zıplar. */
    @Test
    fun acilisLogosu() {
        var ours by mutableStateOf(false)
        val intro = Intro(done = false)
        rule.setContent {
            CeviriTheme(Material.Yosun, ThemeChoice.Dark) {
                if (ours) Backdrop({ Rect.Zero }, { Rect.Zero }, null, { 0f }, wide = false, Modifier.fillMaxSize(), intro = intro)
                else AndroidView({ context ->
                    val icon = ContextThemeWrapper(context, R.style.Acilis_Yosun_Koyu).getDrawable(R.drawable.acilis_logosu)
                    FrameLayout(context).apply {
                        setBackgroundColor(Material.Yosun.dark.ground.toArgb())
                        val side = (LOGO_BOX * resources.displayMetrics.density).roundToInt()
                        addView(ImageView(context).apply { setImageDrawable(icon) }, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
                    }
                }, Modifier.fillMaxSize().testTag("telefon"))
            }
        }
        val (system, app) = listOf(false, true).map {
            ours = it
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(100)
            val file = File("build/ekranlar/61-logo-${if (it) "uygulama" else "telefon"}.png")
            rule.onRoot().captureRoboImage(file)
            BitmapFactory.decodeFile(file.path)
        }
        rule.onNodeWithTag("telefon").assertDoesNotExist()
        var different = 0
        for (y in 0 until app.height) for (x in 0 until app.width) if (abs(Color.green(app.getPixel(x, y)) - Color.green(system.getPixel(x, y))) > 60) different++
        assertTrue("$different nokta farklı", different < 60)
    }

    /** Kapaktan iç ekrana geçişin ara kareleri. */
    @Test @Config(qualifiers = "w820dp-h740dp-xhdpi")
    fun acilisGecisi() {
        var open by mutableStateOf(false)
        val fold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true)
        rule.setContent {
            CeviriTheme(Material.Yosun, ThemeChoice.Dark) {
                Box(if (open) Modifier else Modifier.requiredSize(412.dp, 372.dp)) {
                    Stage(talk, { 0f }, StageActions(), phone, fold.takeIf { open }, false, true, CoverState.Unsupported)
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        open = true
        rule.mainClock.advanceTimeByFrame()
        listOf(100L, 160L, 200L, 400L).forEachIndexed { i, step ->
            rule.mainClock.advanceTimeBy(step)
            rule.onRoot().captureRoboImage("build/ekranlar/30-gecis-${i + 1}.png")
        }
    }

    @Test fun goster() = shoot("40-goster") {
        CeviriTheme(Material.Yosun, ThemeChoice.Light) { ShowScreen("Do I need to reserve a seat on this train?", Language.English, {}, {}) }
    }

    @Test @Config(qualifiers = "w384dp-h1080dp-420dpi")
    fun ayarlar() = sheet("41-ayarlar") { SettingsContent(Settings(), talk, SettingsActions()) }

    @Test fun diller() = sheet("42-diller") { LanguageContent("Karşındakinin dili", Language.English, talk.copy(packs = talk.packs + (Language.German to Pack.Downloading) + (Language.French to Pack.Ready)), {}, {}, {}) }

    @Test fun cevirAlgilandi() = stage(
        "15-cevir-algilandi",
        talk.copy(
            mode = Mode.Write, draft = "Wo treffen wir uns morgen?", draftTranslation = "Yarın nerede buluşuyoruz?",
            direction = Direction(Language.German, Language.Turkish, spotted = true), packs = talk.packs + (Language.German to Pack.Ready),
        ),
    )

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun cevirAlgilandiKucuk() = stage(
        "16-cevir-algilandi-kucuk",
        talk.copy(
            mode = Mode.Write, draft = "Де ми зустрінемося завтра?", draftTranslation = "Yarın nerede buluşacağız?",
            direction = Direction(Language.Ukrainian, Language.Turkish, spotted = true), packs = talk.packs + (Language.Ukrainian to Pack.Ready),
        ),
        insets = Insets(top = 24f, bottom = 48f), fontScale = 1.2f,
    )

    private val saved = listOf(
        Phrase(3, "Fıstığa alerjim var", Language.Turkish, mapOf(Language.English to "I am allergic to peanuts")),
        Phrase(2, "Beni bu adrese götürür müsünüz?", Language.Turkish, mapOf(Language.English to "Can you take me to this address?")),
        Phrase(1, "Bu ne kadar?", Language.Turkish, mapOf(Language.English to "How much is this?")),
    )

    @Test fun cumleler() = sheet("44-cumleler") { PhrasesContent(saved, talk, PhraseActions()) }

    @Test fun cumlelerPaketsiz() = sheet("45-cumleler-paketsiz") {
        PhrasesContent(saved, talk.copy(theirs = Language.Japanese, draft = "Otelim nerede?"), PhraseActions())
    }

    @Test fun gosterUyari() = shoot("46-goster-uyari") {
        CeviriTheme(Material.Yosun, ThemeChoice.Light) { ShowScreen("How much is this?", Language.English, {}, {}, Notice.NoVoice(Language.English)) }
    }

    @Test fun gecmis() = sheet("43-gecmis") { HistoryContent(talk.turns, {}, {}) }

    private fun sheet(name: String, content: @Composable () -> Unit) = shoot(name) {
        CeviriTheme(Material.Yosun, ThemeChoice.Light) { Box(Modifier.fillMaxWidth().background(LocalPalette.current.panel)) { content() } }
    }
}
