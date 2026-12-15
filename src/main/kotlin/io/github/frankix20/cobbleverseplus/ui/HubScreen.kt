package io.github.frankix20.cobbleverseplus.ui

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.advisor.AdvisorScreen
import io.github.frankix20.cobbleverseplus.compat.CobblemonBridge
import io.github.frankix20.cobbleverseplus.compat.DataProbe
import io.github.frankix20.cobbleverseplus.compat.MonView
import io.github.frankix20.cobbleverseplus.config.BadgeStore
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.config.CvpConfig
import io.github.frankix20.cobbleverseplus.config.Journal
import io.github.frankix20.cobbleverseplus.config.StatsStore
import io.github.frankix20.cobbleverseplus.data.Achievements
import io.github.frankix20.cobbleverseplus.data.Natures
import io.github.frankix20.cobbleverseplus.data.Stats
import io.github.frankix20.cobbleverseplus.data.TypeChart
import io.github.frankix20.cobbleverseplus.hud.HudOverlay
import io.github.frankix20.cobbleverseplus.tracker.PartyTracker
import io.github.frankix20.cobbleverseplus.tracker.ProgressTracker
import io.github.frankix20.cobbleverseplus.ui.theme.ThemeStyle
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import io.github.frankix20.cobbleverseplus.ui.theme.TypePalette
import io.github.frankix20.cobbleverseplus.compat.SpeciesBridge
import io.github.frankix20.cobbleverseplus.compat.EvoPath
import net.minecraft.Util
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.components.EditBox
import net.minecraft.util.Mth
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.PlayerFaceRenderer
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.min
import kotlin.math.sin

enum class HubTab(val key: String, val icon: String) {
    TEAM("team", "cobblemon:poke_ball"),
    COMPARE("compare", "minecraft:lectern"),
    EVOLUTIONS("evolutions", "cobblemon:thunder_stone"),
    COVERAGE("coverage", "minecraft:shield"),
    GYM("gym", "minecraft:bell"),
    WISHLIST("wishlist", "minecraft:nether_star"),
    SHOWCASE("showcase", "minecraft:amethyst_shard"),
    MEDALS("medals", "minecraft:gold_ingot"),
    TRAINER("trainer", "minecraft:name_tag"),
    JOURNAL("journal", "minecraft:writable_book"),
    PROGRESS("progress", "minecraft:book"),
    SETTINGS("settings", "minecraft:comparator"),
    PROBE("probe", "minecraft:spyglass"),
}

/** Centro Cobbleverse: barra lateral de secciones, transiciones y fondo animado. */
class HubScreen(
    private val parent: Screen?,
    private var tab: HubTab = HubTab.TEAM,
    initialSelected: Int = -1,
) : Screen(Component.translatable("cobbleverseplus.hub.title")) {

    private val openedAt = Anim.now()
    private var lastFrame = Anim.now()
    private var frameDt = 0L
    private var offset = 0f
    private var fade = 1f
    private var tabSwitchAt = Anim.now()
    private var tabDir = 1

    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0
    private val cx get() = px + 114
    private val cy get() = py + 34
    private val cw get() = pw - 122
    private val ch get() = ph - 42

    private var party: List<MonView?>? = null
    private var partyReadAt = 0L
    private val hpShown = FloatArray(6) { -1f }
    private val hpGhost = FloatArray(6) { -1f }
    private var selected = initialSelected
    private var detailSince = 0L

    private var scroll = 0
    // El comparador parte con el Pokémon seleccionado en la barra de Cobblemon
    private var compareA = PartyTracker.leadIndex().coerceAtLeast(0)
    private var compareB = if (compareA == 0) 1 else 0
    private var wishInput = ""
    private var gymType = "fire"
    private var wishBox: EditBox? = null
    private var evoCache: List<List<EvoPath>> = emptyList()
    private var evoCacheAt = 0L
    private var mouseXf = 0
    private var mouseYf = 0

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    // ================================================================== Widgets

    override fun init() {
        pw = min(500, width - 16)
        ph = min(276, height - 16)
        px = (width - pw) / 2
        py = (height - ph) / 2

        val step = minOf(19, (ph - 40) / HubTab.entries.size)
        HubTab.entries.forEachIndexed { i, t ->
            addRenderableWidget(
                ThemedButton(
                    px + 8, cy + i * step, 98, step - 2,
                    labelProvider = { Component.translatable("cobbleverseplus.tab.${t.key}") },
                    selected = { tab == t },
                    icon = Icons.stack(t.icon),
                    alignLeft = true,
                    onClick = { switchTab(t) },
                )
            )
        }
        addRenderableWidget(
            ThemedButton(px + pw - 24, py + 6, 16, 14, labelProvider = { Component.literal("×") }, onClick = { onClose() })
        )

        when (tab) {
            HubTab.TEAM -> if (selected >= 0) initDetail()
            HubTab.SETTINGS -> initSettings()
            HubTab.PROBE -> initProbe()
            HubTab.PROGRESS -> initProgress()
            HubTab.COMPARE -> initCompare()
            HubTab.WISHLIST -> initWishlist()
            HubTab.TRAINER -> initTrainer()
            else -> {}
        }
    }

    private fun members(): List<Int> = party?.mapIndexedNotNull { i, m -> if (m != null) i else null }
        ?: PartyTracker.current?.mapIndexedNotNull { i, m -> if (m != null) i else null } ?: emptyList()

    private fun nextMember(current: Int): Int {
        val idx = members()
        if (idx.isEmpty()) return current
        return idx.firstOrNull { it > current } ?: idx.first()
    }

    private fun initCompare() {
        val half = (cw - 8) / 2
        addRenderableWidget(ThemedButton(cx, cy, half, 16,
            labelProvider = { Component.literal("◀ " + (party?.getOrNull(compareA)?.species ?: "—") + " ▶") },
            accentProvider = { TypePalette.color(party?.getOrNull(compareA)?.primaryType) },
            onClick = { compareA = nextMember(compareA) }))
        addRenderableWidget(ThemedButton(cx + half + 8, cy, half, 16,
            labelProvider = { Component.literal("◀ " + (party?.getOrNull(compareB)?.species ?: "—") + " ▶") },
            accentProvider = { TypePalette.color(party?.getOrNull(compareB)?.primaryType) },
            onClick = { compareB = nextMember(compareB) }))
    }

    private fun initWishlist() {
        val box = EditBox(font, cx, cy, cw - 96, 16, Component.translatable("cobbleverseplus.wish.input"))
        box.setMaxLength(32)
        box.value = wishInput
        box.setHint(Component.translatable("cobbleverseplus.wish.input"))
        box.setResponder { wishInput = it }
        addRenderableWidget(box)
        wishBox = box
        addRenderableWidget(ThemedButton(cx + cw - 90, cy, 90, 16,
            labelProvider = { Component.translatable("cobbleverseplus.wish.add") },
            accentProvider = { Themes.current().gold },
            onClick = { addWish() }))
        val list = StatsStore.stats.wishlist
        val rowH = 24
        val visible = (ch - 24) / rowH
        scroll = scroll.coerceIn(0, maxOf(0, list.size - visible))
        list.drop(scroll).take(visible).forEachIndexed { i, id ->
            addRenderableWidget(ThemedButton(cx + cw - 18, cy + 24 + i * rowH + 4, 16, 14,
                labelProvider = { Component.literal("✘") },
                accentProvider = { 0xFFF87171.toInt() },
                onClick = {
                    StatsStore.update { wishlist.remove(id) }
                    rebuildWidgets()
                }))
        }
    }

    private fun addWish() {
        val text = wishInput.trim()
        if (text.isEmpty()) return
        val ref = SpeciesBridge.find(text)
        if (ref == null) {
            CvpToasts.show(Component.translatable("cobbleverseplus.wish.not_found"), Component.literal(text), 0xFFF87171.toInt(), sound = false)
            return
        }
        if (ref.id !in StatsStore.stats.wishlist) StatsStore.update { wishlist.add(ref.id) }
        wishInput = ""
        rebuildWidgets()
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (tab == HubTab.WISHLIST && wishBox?.isFocused == true && (keyCode == 257 || keyCode == 335)) {
            addWish()
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    private fun initTrainer() {
        addRenderableWidget(ThemedButton(cx + cw - 120, py + ph - 24, 120, 16,
            labelProvider = { Component.translatable("cobbleverseplus.trainer.save") },
            accentProvider = { Themes.current().gold },
            onClick = {
                val mc = minecraft ?: return@ThemedButton
                Screenshot.grab(mc.gameDirectory, mc.mainRenderTarget) { msg -> mc.execute { mc.gui.chat.addMessage(msg) } }
            }))
    }

    private fun switchTab(t: HubTab) {
        if (t == tab) return
        tabDir = if (t.ordinal > tab.ordinal) 1 else -1
        tab = t
        selected = -1
        scroll = 0
        tabSwitchAt = Anim.now()
        rebuildWidgets()
    }

    private fun initDetail() {
        addRenderableWidget(
            ThemedButton(cx, py + ph - 24, 76, 16,
                labelProvider = { Component.translatable("cobbleverseplus.team.back") },
                accentProvider = { Themes.current().accent2 },
                onClick = {
                    selected = -1
                    rebuildWidgets()
                })
        )
        addRenderableWidget(
            ThemedButton(cx + 82, py + ph - 24, 96, 16,
                labelProvider = { Component.translatable("cobbleverseplus.advisor.open") },
                accentProvider = { Themes.current().gold },
                onClick = { minecraft?.setScreen(AdvisorScreen(this, selected)) })
        )
    }

    private class Setting(val labelKey: String, val value: (CvpConfig) -> Component, val toggle: CvpConfig.() -> Unit)

    private fun onOff(v: Boolean): Component = Component.translatable(if (v) "cobbleverseplus.on" else "cobbleverseplus.off")

    private val settings: List<Setting> = listOf(
        Setting("theme", { Component.translatable("cobbleverseplus.theme.${it.theme.name.lowercase()}") },
            { theme = ThemeStyle.entries[(theme.ordinal + 1) % ThemeStyle.entries.size] }),
        Setting("animations", { onOff(it.animations) }, { animations = !animations }),
        Setting("high_contrast", { onOff(it.highContrast) }, { highContrast = !highContrast }),
        Setting("colorblind", { onOff(it.colorblind) }, { colorblind = !colorblind }),
        Setting("hud_scale", { Component.literal("${(it.hudScale * 100).toInt()}%") }, {
            val steps = listOf(0.75f, 1.0f, 1.25f, 1.5f)
            hudScale = steps[(steps.indexOfFirst { s -> s >= hudScale - 0.01f }.coerceAtLeast(0) + 1) % steps.size]
        }),
        Setting("particles", { Component.translatable("cobbleverseplus.level.${it.particleBudget}") },
            { particleBudget = (particleBudget + 1) % 3 }),
        Setting("hub_background", { onOff(it.hubBackground) }, { hubBackground = !hubBackground }),
        Setting("mascot", { onOff(it.mascot) }, { mascot = !mascot }),
        Setting("battle_assistant", { onOff(it.battleAssistant) }, { battleAssistant = !battleAssistant }),
        Setting("ev_helper", { onOff(it.evHelper) }, { evHelper = !evHelper }),
        Setting("heal_return", { onOff(it.healReturn) }, { healReturn = !healReturn }),
        Setting("mascot_corner", { Component.translatable("cobbleverseplus.corner.${it.mascotCorner}") }, { mascotCorner = (mascotCorner + 1) % 4 }),
        Setting("ui_sounds", { onOff(it.uiSounds) }, { uiSounds = !uiSounds }),
        Setting("sounds", { onOff(it.alertSounds) }, { alertSounds = !alertSounds }),
        Setting("look_card", { onOff(it.lookCard) }, { lookCard = !lookCard }),
        Setting("ball_advice", { onOff(it.ballAdvice) }, { ballAdvice = !ballAdvice }),
        Setting("rare_alerts", { onOff(it.rareAlerts) }, { rareAlerts = !rareAlerts }),
        Setting("alert_shiny", { onOff(it.alertShiny) }, { alertShiny = !alertShiny }),
        Setting("alert_legendary", { onOff(it.alertLegendary) }, { alertLegendary = !alertLegendary }),
        Setting("alert_arrow", { onOff(it.alertArrow) }, { alertArrow = !alertArrow }),
        Setting("auras", { onOff(it.auras) }, { auras = !auras }),
        Setting("capture", { onOff(it.captureCelebration) }, { captureCelebration = !captureCelebration }),
        Setting("level_up", { onOff(it.levelUpAlerts) }, { levelUpAlerts = !levelUpAlerts }),
        Setting("health", { onOff(it.healthAlerts) }, { healthAlerts = !healthAlerts }),
        Setting("battle_summary", { onOff(it.battleSummary) }, { battleSummary = !battleSummary }),
        Setting("medal_celebration", { onOff(it.medalCelebration) }, { medalCelebration = !medalCelebration }),
        Setting("tooltips", { onOff(it.tooltips) }, { tooltips = !tooltips }),
        Setting("item_cards", { onOff(it.itemCards) }, { itemCards = !itemCards }),
        Setting("inventory_panel", { onOff(it.inventoryPanel) }, { inventoryPanel = !inventoryPanel }),
        Setting("inventory_tabs", { onOff(it.inventoryTabs) }, { inventoryTabs = !inventoryTabs }),
        Setting("probe_on_join", { onOff(it.probeOnJoin) }, { probeOnJoin = !probeOnJoin }),
    )

    private fun initSettings() {
        val cols = 3
        val gap = 4
        val bw = (cw - gap * (cols - 1)) / cols
        settings.forEachIndexed { i, s ->
            val b = ThemedButton(
                cx + (i % cols) * (bw + gap), cy + (i / cols) * 21, bw, 18,
                labelProvider = {
                    Component.translatable("cobbleverseplus.settings.${s.labelKey}").append(": ").append(s.value(ConfigManager.config))
                },
                accentProvider = { if (i == 0) Themes.current().accent2 else Themes.current().accent },
                onClick = { ConfigManager.update(s.toggle) },
            )
            b.setTooltip(Tooltip.create(Component.translatable("cobbleverseplus.settings.${s.labelKey}.desc")))
            addRenderableWidget(b)
        }
    }

    private fun initProbe() {
        val y = py + ph - 24
        addRenderableWidget(
            ThemedButton(cx, y, 120, 16,
                labelProvider = { Component.translatable("cobbleverseplus.probe.run") },
                onClick = { minecraft?.let { DataProbe.run(it, announce = false) } })
        )
        val openBtn = ThemedButton(cx + 126, y, 120, 16,
            labelProvider = { Component.translatable("cobbleverseplus.probe.open") },
            accentProvider = { Themes.current().accent2 },
            onClick = { Util.getPlatform().openFile(DataProbe.reportFile.toFile()) })
        openBtn.active = Files.exists(DataProbe.reportFile)
        addRenderableWidget(openBtn)
    }

    private fun initProgress() {
        if (StatsStore.stats.huntTarget == null) return
        addRenderableWidget(
            ThemedButton(cx + cw - 110, py + ph - 24, 110, 16,
                labelProvider = { Component.translatable("cobbleverseplus.hunt.stop") },
                accentProvider = { 0xFFF87171.toInt() },
                onClick = {
                    StatsStore.update { huntTarget = null }
                    rebuildWidgets()
                })
        )
    }

    // ================================================================== Render

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val theme = Themes.current()
        val now = Anim.now()
        frameDt = (now - lastFrame).coerceIn(0L, 100L)
        lastFrame = now

        val t = Anim.progress(openedAt, theme.animMs)
        offset = (1f - (if (theme.bouncy) Anim.easeOutBack(t) else Anim.easeOutCubic(t))) * 18f
        fade = Anim.easeOutCubic(t)
        mouseXf = mouseX
        mouseYf = (mouseY - offset).toInt()

        if (now - partyReadAt > 500L) {
            party = PartyTracker.current ?: CobblemonBridge.party()
            partyReadAt = now
        }

        g.pose().pushPose()
        g.pose().translate(0f, offset, 0f)
        super.render(g, mouseX, (mouseY - offset).toInt(), partialTick)
        g.pose().popPose()
    }

    override fun renderBackground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        g.pose().pushPose()
        g.pose().translate(0f, -offset, 0f)
        super.renderBackground(g, mouseX, mouseY, partialTick)
        g.pose().popPose()

        drawFrame(g)

        // Transición de pestaña: el contenido entra deslizándose desde el lado del clic
        val theme = Themes.current()
        val tt = Anim.easeOutCubic(Anim.progress(tabSwitchAt, theme.animMs))
        val slide = (1f - tt) * 18f * tabDir
        g.pose().pushPose()
        g.pose().translate(slide, 0f, 0f)
        when (tab) {
            HubTab.TEAM -> if (selected >= 0) drawDetail(g) else drawTeam(g)
            HubTab.COMPARE -> drawCompare(g)
            HubTab.EVOLUTIONS -> drawEvolutions(g)
            HubTab.WISHLIST -> drawWishlist(g)
            HubTab.SHOWCASE -> drawShowcase(g)
            HubTab.COVERAGE -> drawCoverage(g)
            HubTab.GYM -> drawGym(g)
            HubTab.MEDALS -> drawMedals(g)
            HubTab.TRAINER -> drawTrainer(g)
            HubTab.JOURNAL -> drawJournal(g)
            HubTab.PROGRESS -> drawProgress(g)
            HubTab.PROBE -> drawProbe(g)
            HubTab.SETTINGS -> drawSettingsFooter(g)
        }
        g.pose().popPose()
    }

    private fun drawFrame(g: GuiGraphics) {
        val theme = Themes.current()
        Draw.panel(g, px, py, pw, ph, theme, theme.border, fade, headerHeight = 26)
        if (ConfigManager.config.hubBackground && theme.animMs > 0L) drawBackgroundParticles(g)

        val s = theme.titleScale
        g.pose().pushPose()
        g.pose().translate((px + 10).toFloat(), (py + 13 - 4 * s), 0f)
        g.pose().scale(s, s, 1f)
        g.drawString(font, title, 0, 0, theme.text, true)
        g.pose().popPose()

        val styleName = Component.translatable("cobbleverseplus.theme.${theme.style.name.lowercase()}").string
        val info = "v${CobbleversePlusClient.version} · $styleName"
        g.drawString(font, info, px + pw - 30 - font.width(info), py + 9, Colors.withAlpha(theme.text, 0.75f), true)
        g.fill(px + 110, cy, px + 111, py + ph - 8, Colors.withAlpha(theme.border, 0.4f * fade))
    }

    /**
     * Fondo vivo: el estilo depende del tipo de tu líder (brasas, burbujas, hojas, nieve, chispas, orbes)
     * y de noche aparecen estrellas titilando.
     */
    private fun drawBackgroundParticles(g: GuiGraphics) {
        val theme = Themes.current()
        val type = PartyTracker.lead()?.primaryType
        val color = type?.let { TypePalette.color(it) } ?: theme.accent
        val time = Anim.now()
        val left = px + 2
        val top = py + 27
        val w = pw - 4
        val h = ph - 29
        g.enableScissor(left, top, left + w, top + h)

        val dayTime = (minecraft?.level?.dayTime ?: 6000L) % 24000L
        if (dayTime in 13000L..23000L) {
            for (i in 0 until 30) {
                val seed = i * 2654435761L
                val sx = left + ((seed ushr 8) % w).toInt().let { if (it < 0) -it else it }
                val sy = top + ((seed ushr 20) % (h / 2)).toInt().let { if (it < 0) -it else it }
                val tw = 0.2f + 0.8f * ((kotlin.math.sin(time / 400.0 + i) + 1) / 2).toFloat()
                g.fill(sx, sy, sx + 1, sy + 1, Colors.withAlpha(0xFFFFFFFF.toInt(), tw * 0.6f * fade))
            }
        }

        val style = when (type) {
            "fire" -> 1
            "water" -> 2
            "grass", "bug" -> 3
            "ice" -> 4
            "electric" -> 5
            "ghost", "psychic", "dark", "fairy" -> 6
            else -> 0
        }
        for (i in 0 until 26) {
            val seed = i * 7919
            val speed = 0.006f + (seed % 13) / 1300f
            val x0 = left + (seed % (w - 10)) + 5
            val prog = ((time * speed + seed) % h).toInt()
            val a = (0.18f + 0.2f * ((seed / 7) % 5) / 4f) * fade
            when (style) {
                1 -> { // Brasas: suben titilando del amarillo al rojo
                    val y = top + h - prog
                    val heat = prog / h.toFloat()
                    val c = Colors.mix(0xFFFFD23F.toInt(), 0xFFFF4500.toInt(), heat)
                    val x = x0 + (sin(time / 300.0 + i) * 3).toInt()
                    g.fill(x, y, x + 2, y + 2, Colors.withAlpha(c, a * (1f - heat) * 1.6f))
                }
                2 -> { // Burbujas: suben ondulando
                    val y = top + h - prog
                    val x = x0 + (sin(time / 500.0 + i) * 6).toInt()
                    val r = 2 + seed % 3
                    Draw.roundedBorder(g, x, y, r * 2, r * 2, 1, 1, Colors.withAlpha(0xFF9FD8FF.toInt(), a * 1.4f))
                }
                3 -> { // Hojas: caen en diagonal
                    val y = top + prog
                    val x = x0 + (sin(time / 700.0 + i) * 10).toInt() + prog / 6
                    g.fill(x, y, x + 3, y + 1, Colors.withAlpha(color, a * 1.5f))
                    g.fill(x + 1, y + 1, x + 2, y + 2, Colors.withAlpha(color, a))
                }
                4 -> { // Nieve: cae lenta
                    val y = top + (prog * 0.7f).toInt()
                    val x = x0 + (sin(time / 900.0 + i) * 8).toInt()
                    g.fill(x, y, x + 2, y + 2, Colors.withAlpha(0xFFFFFFFF.toInt(), a * 1.5f))
                }
                5 -> { // Chispas: aparecen y desaparecen
                    val flash = ((time / 90L + i * 7) % 12L) == 0L
                    if (flash) {
                        val y = top + (seed * 31 % h)
                        g.fill(x0, y, x0 + 4, y + 1, Colors.withAlpha(0xFFFFE066.toInt(), 0.7f * fade))
                        g.fill(x0 + 3, y + 1, x0 + 6, y + 2, Colors.withAlpha(0xFFFFE066.toInt(), 0.5f * fade))
                    }
                }
                6 -> { // Orbes: flotan y respiran
                    val y = top + h - prog
                    val pulse = (sin(time / 600.0 + i) + 1) / 2
                    val r = 1 + (pulse * 2).toInt()
                    g.fill(x0, y, x0 + r, y + r, Colors.withAlpha(color, a * (0.5f + pulse.toFloat())))
                }
                else -> {
                    val y = top + h - prog
                    val x = x0 + (sin(time / 900.0 + i) * 5).toInt()
                    val size = 1 + seed % 2
                    g.fill(x, y, x + size, y + size, Colors.withAlpha(color, a))
                }
            }
        }
        g.disableScissor()
    }

    private fun centered(g: GuiGraphics, key: String) {
        g.drawCenteredString(font, Component.translatable(key), cx + cw / 2, cy + ch / 2 - 4, Themes.current().textDim)
    }

    private fun natureName(n: String?): String? =
        n?.let { Component.translatableWithFallback("cobbleverseplus.nature.$it", it.replaceFirstChar { c -> c.uppercaseChar() }).string }

    private fun hovering(x: Int, y: Int, w: Int, h: Int) = mouseXf in x until x + w && mouseYf in y until y + h

    // ================================================================== Equipo

    private fun cardRects(): List<IntArray> {
        val cols = 3
        val gap = 6
        val cardW = (cw - gap * (cols - 1)) / cols
        val cardH = min(88, (ch - gap - 14) / 2)
        return (0 until 6).map { i -> intArrayOf(cx + (i % cols) * (cardW + gap), cy + (i / cols) * (cardH + gap), cardW, cardH) }
    }

    private fun drawTeam(g: GuiGraphics) {
        val p = party ?: return centered(g, "cobbleverseplus.team.unavailable")
        val rects = cardRects()
        for (i in 0 until 6) {
            val r = rects[i]
            // Entrada escalonada de las cartas
            val ri = if (Themes.current().animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 45L, 280L)) else 1f
            val hovered = p.getOrNull(i) != null && hovering(r[0], r[1], r[2], r[3])
            drawCard(g, r[0], r[1] + ((1f - ri) * 12).toInt(), r[2], r[3], p.getOrNull(i), i, hovered, ri)
        }
        if (ModelRenderer.failed) {
            val msg = Component.translatable("cobbleverseplus.models.failed", ModelRenderer.error ?: "?").string
            g.drawString(font, font.plainSubstrByWidth(msg, cw), cx, py + ph - 18, 0xFFFB923C.toInt(), false)
        } else {
            g.drawString(font, Component.translatable("cobbleverseplus.team.hint"), cx, py + ph - 18, Themes.current().textDim, false)
        }
    }

    private fun drawCard(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, mon: MonView?, slot: Int, hovered: Boolean, alpha: Float) {
        val theme = Themes.current()
        if (mon == null) {
            Draw.roundedRect(g, x, y, w, h, theme.radius, Colors.withAlpha(theme.panelBgAlt, 0.5f * alpha))
            Draw.roundedBorder(g, x, y, w, h, theme.radius, 1, Colors.withAlpha(theme.textDim, 0.35f * alpha))
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.team.empty"), x + w / 2, y + h / 2 - 4, theme.textDim)
            hpShown[slot] = -1f
            hpGhost[slot] = -1f
            return
        }

        val accent = TypePalette.color(mon.primaryType)
        val fainted = mon.hp <= 0
        val yy = y - if (hovered && theme.bouncy) 2 else 0
        Draw.panel(g, x, yy, w, h, theme, if (fainted) theme.textDim else if (hovered) theme.gold else accent, alpha)
        // Franja superior con el color del tipo
        g.fill(x + theme.borderWidth, yy + theme.borderWidth, x + w - theme.borderWidth, yy + 17, Colors.withAlpha(Colors.darken(accent, 0.35f), 0.85f * alpha))
        if (mon.shiny && theme.animMs > 0L) Draw.glint(g, x, yy, w, h)

        val level = Component.translatable("cobbleverseplus.team.level", mon.level).string
        var nameX = x + 7
        if (mon.shiny) {
            val pulse = if (theme.animMs > 0L) 0.55f + 0.45f * Anim.pulse(1400L) else 1f
            g.drawString(font, "★", nameX, yy + 5, Colors.withAlpha(theme.gold, pulse), true)
            nameX += font.width("★ ")
        }
        val nameMax = w - 14 - font.width(level) - (nameX - x - 7)
        g.drawString(font, font.plainSubstrByWidth(mon.species, nameMax), nameX, yy + 5, if (fainted) theme.textDim else theme.text, true)
        g.drawString(font, level, x + w - 6 - font.width(level), yy + 5, 0xFFFFFFFF.toInt(), true)

        // Modelo 3D a la derecha (gira al pasar el mouse)
        val modelSize = (h - 40).coerceIn(24, 46).toFloat()
        val yaw = if (hovered && theme.animMs > 0L) 35f + (Anim.now() / 12L % 360L).toFloat() else 35f
        g.enableScissor(x + 2, yy + 18, x + w - 2, yy + h - 21)
        val drewModel = ModelRenderer.draw(g, mon.raw, mon.uuid ?: "slot$slot", (x + w - 26).toFloat(), (yy + h - 23).toFloat(), modelSize, yaw)
        g.disableScissor()

        var chipX = x + 6
        for (t in mon.types) chipX += Icons.typeChip(g, chipX, yy + 21, t, alpha, compact = true) + 2
        mon.heldItem?.let { Icons.item(g, it, (chipX + 1).toFloat(), (yy + 19).toFloat(), 1f) }

        val extraW = if (drewModel) w - 58 else w - 12
        natureName(mon.nature)?.let { g.drawString(font, font.plainSubstrByWidth(it, extraW), x + 6, yy + 36, theme.textDim, false) }
        if (h >= 66) mon.ability?.let { g.drawString(font, font.plainSubstrByWidth(it, extraW), x + 6, yy + 46, theme.textDim, false) }

        val target = mon.hpFraction
        if (hpShown[slot] < 0f) {
            hpShown[slot] = target
            hpGhost[slot] = target
        }
        hpShown[slot] += (target - hpShown[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 120f)
        hpGhost[slot] = if (hpGhost[slot] > hpShown[slot]) {
            hpGhost[slot] + (hpShown[slot] - hpGhost[slot]) * Anim.smoothing(frameDt, if (theme.animMs == 0L) 0f else 600f)
        } else hpShown[slot]

        val hpText = if (fainted) Component.translatable("cobbleverseplus.team.fainted").string else "${mon.hp}/${mon.maxHp}"
        g.drawString(font, hpText, x + w - 6 - font.width(hpText), yy + h - 20, if (fainted) 0xFFF87171.toInt() else theme.text, true)
        g.drawString(font, Component.translatable("cobbleverseplus.stat.hp"), x + 6, yy + h - 20, theme.textDim, true)
        Draw.bar(g, x + 6, yy + h - 10, w - 12, 4, hpShown[slot], hpGhost[slot], Colors.hp(hpShown[slot]))
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (super.mouseClicked(mouseX, mouseY, button)) return true
        if (tab == HubTab.GYM && button == 0) {
            val my = mouseY - offset
            TypeChart.TYPES.forEachIndexed { i, t ->
                val x = cx + i * 20
                if (mouseX >= x && mouseX < x + 18 && my >= cy + 10 && my < cy + 28) {
                    gymType = t
                    tabSwitchAt = Anim.now()
                    return true
                }
            }
        }
        if (tab == HubTab.TEAM && selected < 0 && button == 0) {
            val p = party ?: return false
            val my = mouseY - offset
            cardRects().forEachIndexed { i, r ->
                if (p.getOrNull(i) != null && mouseX >= r[0] && mouseX < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                    selected = i
                    detailSince = Anim.now()
                    rebuildWidgets()
                    return true
                }
            }
        }
        return false
    }

    // ------------------------------------------------------------------ Detalle

    private fun drawDetail(g: GuiGraphics) {
        val theme = Themes.current()
        val mon = party?.getOrNull(selected) ?: run {
            selected = -1
            return
        }
        val t = Anim.easeOutCubic(Anim.progress(detailSince, theme.animMs))
        val slide = ((1f - t) * 12).toInt()
        val accent = TypePalette.color(mon.primaryType)
        val panelH = ch - 26

        // Izquierda: identidad, naturaleza, habilidad, PS y movimientos
        val lx = cx - slide
        val lw = 148
        Draw.panel(g, lx, cy, lw, panelH, theme, if (mon.shiny) theme.gold else accent, t)
        g.fill(lx + theme.borderWidth, cy + theme.borderWidth, lx + lw - theme.borderWidth, cy + 22, Colors.withAlpha(Colors.darken(accent, 0.35f), 0.9f * t))
        if (mon.shiny && theme.animMs > 0L) Draw.glint(g, lx, cy, lw, panelH, 3000L)
        var y = cy + 7
        g.pose().pushPose()
        g.pose().translate((lx + 7).toFloat(), y.toFloat(), 0f)
        g.pose().scale(1.2f, 1.2f, 1f)
        g.drawString(font, (if (mon.shiny) "★ " else "") + font.plainSubstrByWidth(mon.species, 95), 0, 0, if (mon.shiny) theme.gold else theme.text, true)
        g.pose().popPose()
        val lvl = Component.translatable("cobbleverseplus.team.level", mon.level).string
        g.drawString(font, lvl, lx + lw - 7 - font.width(lvl), cy + 8, 0xFFFFFFFF.toInt(), true)
        // Retrato con el modelo 3D girando lentamente
        val boxY = cy + 24
        val boxH = 56
        Draw.roundedRect(g, lx + 5, boxY, lw - 10, boxH, 3, Colors.withAlpha(Colors.darken(accent, 0.7f), 0.8f * t))
        val spin = if (theme.animMs > 0L) 35f + (Anim.now() / 25L % 360L).toFloat() else 35f
        g.enableScissor(lx + 6, boxY + 1, lx + lw - 6, boxY + boxH - 1)
        ModelRenderer.draw(g, mon.raw, (mon.uuid ?: "detail") + "#d", (lx + lw / 2).toFloat(), (boxY + boxH - 6).toFloat(), 46f, spin)
        g.disableScissor()
        var chipX = lx + 8
        for (type in mon.types) chipX += Icons.typeChip(g, chipX, boxY + boxH - 14, type, compact = true) + 2
        mon.heldItem?.let { Icons.item(g, it, (lx + lw - 25).toFloat(), (boxY + 3).toFloat(), 1f) }
        y = boxY + boxH + 5

        val eff = Natures.effect(mon.nature)
        natureName(mon.nature)?.let { n ->
            g.drawString(font, Component.translatable("cobbleverseplus.detail.nature", n), lx + 7, y, theme.text, false)
            y += 10
            if (eff != null) {
                g.drawString(font, "▲ ${stat(eff.first)}", lx + 12, y, 0xFFF87171.toInt(), false)
                g.drawString(font, "▼ ${stat(eff.second)}", lx + 70, y, 0xFF60A5FA.toInt(), false)
                y += 10
            }
        }
        mon.ability?.let {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.detail.ability", it).string, lw - 14), lx + 7, y, theme.text, false)
            y += 11
        }
        mon.friendship?.let {
            g.drawString(font, Component.translatable("cobbleverseplus.detail.friendship", it), lx + 7, y, theme.textDim, false)
            Draw.bar(g, lx + 80, y + 2, lw - 88, 4, it / 255f * t, it / 255f, 0xFFF472B6.toInt())
            y += 11
        }
        g.drawString(font, "${mon.hp}/${mon.maxHp}", lx + 7, y, theme.text, false)
        Draw.bar(g, lx + 60, y + 2, lw - 68, 4, mon.hpFraction * t, mon.hpFraction, Colors.hp(mon.hpFraction))
        y += 13

        if (mon.moves.isNotEmpty()) {
            for (m in mon.moves.take(4)) {
                m.type?.let { Icons.typeChip(g, lx + 7, y - 1, it, compact = true) }
                g.drawString(font, font.plainSubstrByWidth(m.name, lw - 30), lx + 22, y + 1, theme.text, false)
                y += 12
            }
        }

        // Derecha: IVs y EVs con contadores
        val rx = cx + lw + 6 + slide
        val rw = cw - lw - 6
        Draw.panel(g, rx, cy, rw, panelH, theme, theme.border, t)
        var ry = cy + 7
        if (mon.ivs.isEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.detail.no_ivs"), rx + 7, ry, theme.textDim, false)
            return
        }
        val ivTotal = Stats.ORDER.sumOf { mon.ivs[it] ?: 0 }
        g.drawString(font, Component.translatable("cobbleverseplus.detail.ivs", Anim.countUp(ivTotal, detailSince)), rx + 7, ry, theme.accent2, true)
        val judge = Component.translatable("cobbleverseplus.judge.${Stats.judgeKey(ivTotal)}").string
        g.drawString(font, judge, rx + rw - 7 - font.width(judge), ry, theme.gold, true)
        ry += 13
        for ((i, s) in Stats.ORDER.withIndex()) {
            val v = mon.ivs[s] ?: 0
            val grow = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(detailSince + i * 50L, 400L)) else 1f
            val labelColor = when (s) {
                eff?.first -> 0xFFF87171.toInt()
                eff?.second -> 0xFF60A5FA.toInt()
                else -> theme.text
            }
            g.drawString(font, stat(s), rx + 7, ry, labelColor, false)
            val f = v / 31f
            Draw.bar(g, rx + 50, ry + 2, rw - 86, 5, f * grow, f * grow, if (v >= 31) theme.gold else Colors.mix(0xFFF87171.toInt(), 0xFF4ADE80.toInt(), f))
            val txt = if (v >= 31) "★31" else "$v"
            g.drawString(font, txt, rx + rw - 7 - font.width(txt), ry, if (v >= 31) theme.gold else theme.text, false)
            ry += 11
        }
        ry += 4
        val evTotal = Stats.ORDER.sumOf { mon.evs[it] ?: 0 }
        g.drawString(font, Component.translatable("cobbleverseplus.detail.evs", Anim.countUp(evTotal, detailSince)), rx + 7, ry, theme.accent2, true)
        ry += 13
        for ((i, s) in Stats.ORDER.withIndex()) {
            val v = mon.evs[s] ?: 0
            val grow = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(detailSince + 200L + i * 50L, 400L)) else 1f
            g.drawString(font, stat(s), rx + 7, ry, theme.text, false)
            val goal = mon.uuid?.let { StatsStore.stats.evGoals[it]?.get(s) }
            val done = goal != null && v >= goal && goal > 0
            Draw.bar(g, rx + 50, ry + 2, rw - 86, 5, v / 252f * grow, (goal ?: v) / 252f, if (done) 0xFF4ADE80.toInt() else theme.accent)
            g.drawString(font, "$v", rx + rw - 7 - font.width("$v"), ry, theme.text, false)
            ry += 11
        }
    }

    private fun stat(s: String) = Component.translatable("cobbleverseplus.stat.$s").string

    // ================================================================== Cobertura

    private fun drawCoverage(g: GuiGraphics) {
        val theme = Themes.current()
        val members = party?.filterNotNull().orEmpty()
        if (members.isEmpty()) return centered(g, "cobbleverseplus.team.unavailable")
        val cols = 6
        val gap = 4
        val tw = (cw - gap * (cols - 1)) / cols
        val th = 36
        val uncovered = ArrayList<String>()
        val shared = ArrayList<Pair<String, Int>>()
        val bad = if (ConfigManager.config.colorblind) 0xFFFB923C.toInt() else 0xFFF87171.toInt()
        val good = if (ConfigManager.config.colorblind) 0xFF60A5FA.toInt() else 0xFF4ADE80.toInt()

        TypeChart.TYPES.forEachIndexed { i, type ->
            val ri = if (theme.animMs > 0L) Anim.easeOutBack(Anim.progress(tabSwitchAt + i * 20L, 260L)) else 1f
            val x = cx + (i % cols) * (tw + gap)
            val y = cy + (i / cols) * (th + gap)
            val weak = members.count { TypeChart.multiplier(type, it.types) > 1f }
            val resist = members.count { TypeChart.multiplier(type, it.types) < 1f }
            val covered = members.any { m -> TypeChart.best(m.moves.mapNotNull { it.type }.ifEmpty { m.types }, listOf(type)) > 1f }
            if (!covered) uncovered += type
            val danger = weak >= 3 && resist == 0
            if (danger) shared += type to weak

            g.pose().pushPose()
            g.pose().translate((x + tw / 2).toFloat(), (y + th / 2).toFloat(), 0f)
            g.pose().scale(ri, ri, 1f)
            g.pose().translate(-(tw / 2).toFloat(), -(th / 2).toFloat(), 0f)
            val color = TypePalette.color(type)
            Draw.roundedRect(g, 0, 0, tw, th, theme.radius, Colors.darken(color, 0.6f))
            g.fill(1, 1, tw - 1, 13, color)
            Icons.type(g, type, 2, 2)
            val label = Component.translatableWithFallback("cobbleverseplus.type.$type", type).string
            g.drawString(font, font.plainSubstrByWidth(label, tw - 24), 13, 3, 0xFFFFFFFF.toInt(), true)
            if (covered) g.drawString(font, "✔", tw - 9, 3, 0xFFFFFFFF.toInt(), true)
            val borderColor = if (danger) (if (theme.animMs > 0L) Colors.withAlpha(bad, 0.5f + 0.5f * Anim.pulse(900L)) else bad) else color
            Draw.roundedBorder(g, 0, 0, tw, th, theme.radius, 1, borderColor)
            g.drawString(font, "▼$weak", 4, 21, if (weak > 0) bad else theme.textDim, true)
            val rs = "▲$resist"
            g.drawString(font, rs, tw - 4 - font.width(rs), 21, if (resist > 0) good else theme.textDim, true)
            g.pose().popPose()
        }

        var y = cy + 3 * (th + gap) + 4
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.coverage.legend").string, cw), cx, y, theme.textDim, false)
        y += 12
        if (shared.isNotEmpty()) {
            val names = shared.joinToString(", ") { (t, n) -> "${typeName(t)} ($n)" }
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.coverage.shared", names).string, cw), cx, y, bad, false)
            y += 11
        }
        val missing = if (uncovered.isEmpty()) Component.translatable("cobbleverseplus.coverage.full").string
        else Component.translatable("cobbleverseplus.coverage.missing", uncovered.joinToString(", ") { typeName(it) }).string
        g.drawString(font, font.plainSubstrByWidth(missing, cw), cx, y, if (uncovered.isEmpty()) good else theme.gold, false)
        if (members.all { it.moves.isEmpty() }) {
            g.drawString(font, Component.translatable("cobbleverseplus.coverage.stab_only"), cx, y + 11, theme.textDim, false)
        }
    }

    private fun typeName(t: String) = Component.translatableWithFallback("cobbleverseplus.type.$t", t).string

    // ================================================================== Medallas

    private fun drawMedals(g: GuiGraphics) {
        val theme = Themes.current()
        val all = ProgressTracker.badges()
        if (all.isEmpty()) return centered(g, "cobbleverseplus.medals.none")
        val obtained = BadgeStore.obtained()
        val got = all.count { it.id in obtained }

        g.drawString(font, Component.translatable("cobbleverseplus.medals.count", Anim.countUp(got, tabSwitchAt), all.size), cx, cy, theme.gold, true)
        Draw.bar(g, cx + 110, cy + 2, cw - 110, 5, got / all.size.toFloat() * fade, got / all.size.toFloat(), theme.gold)

        val cell = 36
        val cols = maxOf(1, cw / cell)
        val rowsVisible = (ch - 30) / (cell + 4)
        val totalRows = (all.size + cols - 1) / cols
        scroll = scroll.coerceIn(0, maxOf(0, totalRows - rowsVisible))
        val gridY = cy + 16
        val fmt = SimpleDateFormat("dd/MM/yyyy")
        var hoverText: Component? = null

        for ((i, badge) in all.withIndex()) {
            val row = i / cols - scroll
            if (row < 0 || row >= rowsVisible) continue
            val x = cx + (i % cols) * cell
            val y = gridY + row * (cell + 4)
            val has = badge.id in obtained
            val ri = if (theme.animMs > 0L) Anim.easeOutBack(Anim.progress(tabSwitchAt + i * 25L, 300L)) else 1f
            Draw.roundedRect(g, x, y, cell - 4, cell - 4, theme.radius, if (has) Colors.withAlpha(Colors.darken(theme.gold, 0.6f), 0.9f) else theme.panelBgAlt)
            Draw.roundedBorder(g, x, y, cell - 4, cell - 4, theme.radius, 1, if (has) theme.gold else Colors.withAlpha(theme.textDim, 0.4f))
            val s = 1.4f * ri
            Icons.item(g, badge.stack, x + (cell - 4) / 2f - 8 * s, y + (cell - 4) / 2f - 8 * s, s)
            if (!has) {
                // Silueta: oscurecer encima del objeto
                g.pose().pushPose()
                g.pose().translate(0f, 0f, 300f)
                g.fill(x + 1, y + 1, x + cell - 5, y + cell - 5, 0xD0101018.toInt())
                g.drawCenteredString(font, "?", x + (cell - 4) / 2, y + (cell - 4) / 2 - 4, theme.textDim)
                g.pose().popPose()
            } else if (theme.animMs > 0L) {
                g.pose().pushPose()
                g.pose().translate(0f, 0f, 300f)
                Draw.glint(g, x, y, cell - 4, cell - 4, 3000L + i * 137L, 0x60FFFFFF)
                g.pose().popPose()
            }
            if (hovering(x, y, cell - 4, cell - 4)) {
                hoverText = if (has) {
                    badge.stack.hoverName.copy().append(Component.literal("\n" + fmt.format(Date(obtained[badge.id] ?: 0L))))
                } else Component.translatable("cobbleverseplus.medals.locked")
            }
        }
        hoverText?.let { setTooltipForNextRenderPass(it) }
        if (totalRows > rowsVisible) {
            g.drawString(font, "⇅", cx + cw - 8, py + ph - 18, theme.textDim, false)
        }
    }

    // ================================================================== Entrenador

    private fun drawTrainer(g: GuiGraphics) {
        val theme = Themes.current()
        val mc = minecraft ?: return
        val player = mc.player ?: return
        val s = StatsStore.stats
        val dex = ProgressTracker.dex()
        val badges = BadgeStore.obtained().size

        // Tarjeta
        val cardH = 86
        // Rango de la tarjeta según los logros: bronce, plata, oro y holográfico
        val tier = when (s.achievements.size) {
            in 0..4 -> 0
            in 5..9 -> 1
            in 10..14 -> 2
            else -> 3
        }
        val tierColor = when (tier) {
            0 -> 0xFFCD7F32.toInt()
            1 -> 0xFFD8DEE9.toInt()
            2 -> 0xFFFFD700.toInt()
            else -> Mth.hsvToRgb((Anim.now() % 4000L) / 4000f, 0.55f, 1f) or 0xFF000000.toInt()
        }
        Draw.panel(g, cx, cy, cw, cardH, theme, tierColor, fade, headerHeight = 0)
        Draw.roundedBorder(g, cx + 2, cy + 2, cw - 4, cardH - 4, theme.radius, 1, Colors.withAlpha(tierColor, 0.5f))
        val rank = Component.translatable("cobbleverseplus.trainer.rank.$tier").string
        g.drawString(font, rank, cx + cw - 8 - font.width(rank), cy + 8, tierColor, true)
        g.fillGradient(cx + 2, cy + 2, cx + cw - 2, cy + 30, Colors.withAlpha(theme.header, 0.85f), Colors.withAlpha(theme.headerEnd, 0.4f))
        if (theme.animMs > 0L) Draw.glint(g, cx, cy, cw, cardH, 4000L, 0x30FFFFFF)
        PlayerFaceRenderer.draw(g, player.skin, cx + 10, cy + 10, 40)
        Draw.roundedBorder(g, cx + 9, cy + 9, 42, 42, 1, 1, theme.gold)
        g.pose().pushPose()
        g.pose().translate((cx + 60).toFloat(), (cy + 10).toFloat(), 0f)
        g.pose().scale(1.5f, 1.5f, 1f)
        g.drawString(font, player.name, 0, 0, 0xFFFFFFFF.toInt(), true)
        g.pose().popPose()
        val hours = s.playSeconds / 3600
        val minutes = (s.playSeconds % 3600) / 60
        g.drawString(font, Component.translatable("cobbleverseplus.trainer.time", hours, minutes), cx + 60, cy + 26, theme.text, false)

        // Equipo en miniatura
        var tx = cx + 60
        party?.filterNotNull()?.forEach { m ->
            m.primaryType?.let { Icons.typeChip(g, tx, cy + 40, it, compact = true) }
            tx += 14
        }
        // Medallas en fila
        val obtainedIds = BadgeStore.obtained().keys
        var bx = cx + 60
        for (b in ProgressTracker.badges().filter { it.id in obtainedIds }.take(12)) {
            Icons.item(g, b.stack, bx.toFloat(), (cy + 56).toFloat(), 1f)
            bx += 18
        }
        if (obtainedIds.isEmpty()) g.drawString(font, Component.translatable("cobbleverseplus.trainer.no_badges"), cx + 60, cy + 60, theme.textDim, false)

        // Cifras con contador
        val tiles = listOf(
            "captures" to s.captures, "shinies" to s.shiniesSeen, "legendaries" to s.legendariesSeen,
            "battles" to s.battles, "badges" to badges, "dex" to (dex?.caught ?: 0),
        )
        val tw = (cw - 5 * 4) / 6
        tiles.forEachIndexed { i, (key, value) ->
            val x = cx + i * (tw + 4)
            val y = cy + cardH + 6
            Draw.roundedRect(g, x, y, tw, 30, theme.radius, theme.panelBgAlt)
            val v = "${Anim.countUp(value, tabSwitchAt + i * 60L)}"
            g.drawCenteredString(font, v, x + tw / 2, y + 5, theme.gold)
            g.drawCenteredString(font, font.plainSubstrByWidth(Component.translatable("cobbleverseplus.trainer.$key").string, tw - 4), x + tw / 2, y + 18, theme.textDim)
        }

        // Logros
        val ay = cy + cardH + 44
        val unlocked = s.achievements
        g.drawString(font, Component.translatable("cobbleverseplus.trainer.achievements", unlocked.size, Achievements.ALL.size), cx, ay, theme.accent2, true)
        val size = 22
        val perRow = maxOf(1, cw / (size + 3))
        var hoverText: Component? = null
        Achievements.ALL.forEachIndexed { i, a ->
            val x = cx + (i % perRow) * (size + 3)
            val y = ay + 12 + (i / perRow) * (size + 3)
            val has = a.id in unlocked
            Draw.roundedRect(g, x, y, size, size, 2, if (has) Colors.withAlpha(Colors.darken(theme.gold, 0.55f), 0.9f) else theme.panelBgAlt)
            Draw.roundedBorder(g, x, y, size, size, 2, 1, if (has) theme.gold else Colors.withAlpha(theme.textDim, 0.3f))
            Icons.item(g, Icons.stack(a.icon), (x + 3).toFloat(), (y + 3).toFloat(), 1f)
            if (!has) {
                g.pose().pushPose()
                g.pose().translate(0f, 0f, 300f)
                g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xC0101018.toInt())
                g.pose().popPose()
            }
            if (hovering(x, y, size, size)) {
                hoverText = Component.translatable("cobbleverseplus.achievement.${a.id}")
                    .append("\n").append(Component.translatable("cobbleverseplus.achievement.${a.id}.desc"))
            }
        }
        hoverText?.let { setTooltipForNextRenderPass(it) }
    }

    // ================================================================== Diario

    private fun drawJournal(g: GuiGraphics) {
        val theme = Themes.current()
        val entries = Journal.entries
        if (entries.isEmpty()) return centered(g, "cobbleverseplus.journal.empty")
        val rowH = 20
        val visible = (ch - 6) / rowH
        scroll = scroll.coerceIn(0, maxOf(0, entries.size - visible))
        val fmt = SimpleDateFormat("dd/MM HH:mm")
        for ((i, e) in entries.drop(scroll).take(visible).withIndex()) {
            val y = cy + i * rowH
            val ri = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 30L, 250L)) else 1f
            val x = cx + ((1f - ri) * 14).toInt()
            val color = when (e.kind) {
                "shiny_capture", "shiny_seen" -> theme.gold
                "legend_seen", "achievement", "badge" -> theme.accent2
                else -> e.type?.let { TypePalette.color(it) } ?: theme.accent
            }
            Draw.roundedRect(g, x, y, cw, rowH - 2, 2, Colors.withAlpha(theme.panelBgAlt, ri))
            g.fill(x, y, x + 3, y + rowH - 2, color)
            Icons.item(g, Icons.stack(journalIcon(e.kind)), (x + 6).toFloat(), (y + 1).toFloat(), 1f)
            val label = Component.translatable("cobbleverseplus.journal.${e.kind}").string
            g.drawString(font, label, x + 26, y + 2, color, true)
            g.drawString(font, font.plainSubstrByWidth(e.text, cw - 150), x + 26, y + 10, theme.text, false)
            val date = fmt.format(Date(e.time))
            g.drawString(font, date, x + cw - 6 - font.width(date), y + 2, theme.textDim, false)
            val pos = "${e.x}, ${e.y}, ${e.z}"
            g.drawString(font, pos, x + cw - 6 - font.width(pos), y + 10, Colors.withAlpha(theme.textDim, 0.7f), false)
        }
    }

    private fun journalIcon(kind: String) = when (kind) {
        "capture" -> "cobblemon:poke_ball"
        "shiny_capture" -> "cobblemon:ultra_ball"
        "shiny_seen" -> "minecraft:glowstone_dust"
        "legend_seen" -> "minecraft:nether_star"
        "evolution" -> "cobblemon:shiny_stone"
        "badge" -> "minecraft:gold_ingot"
        "achievement" -> "minecraft:experience_bottle"
        else -> "minecraft:paper"
    }

    // ================================================================== Progreso

    private fun drawProgress(g: GuiGraphics) {
        val theme = Themes.current()
        val dex = ProgressTracker.dex()
        var y = cy
        if (dex == null) {
            g.drawString(font, Component.translatable("cobbleverseplus.progress.unavailable"), cx, y, theme.textDim, false)
            y += 14
        } else {
            g.drawString(font, Component.translatable("cobbleverseplus.progress.totals", Anim.countUp(dex.seen, tabSwitchAt), Anim.countUp(dex.caught, tabSwitchAt)), cx, y, theme.accent2, true)
            y += 14
            val half = (cw - 8) / 2
            dex.regions.forEachIndexed { i, r ->
                val x = cx + (i % 2) * (half + 8)
                val ry = y + (i / 2) * 17
                val grow = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 50L, 500L)) else 1f
                g.drawString(font, Component.translatable("cobbleverseplus.region.${r.key}"), x, ry + 1, theme.text, false)
                Draw.bar(g, x + 50, ry + 3, half - 100, 5, r.caught.toFloat() / r.total * grow, r.seen.toFloat() / r.total * grow, theme.accent)
                val txt = "${r.caught}/${r.total}"
                g.drawString(font, txt, x + half - font.width(txt), ry + 1, if (r.caught >= r.total) theme.gold else theme.textDim, false)
            }
            y += ((dex.regions.size + 1) / 2) * 17 + 4
        }

        // Encuentros más frecuentes y objetivo de caza
        g.fill(cx, y, cx + cw, y + 1, Colors.withAlpha(theme.border, 0.5f))
        y += 5
        val s = StatsStore.stats
        g.drawString(font, Component.translatable("cobbleverseplus.progress.encounters"), cx, y, theme.accent2, true)
        s.huntTarget?.let {
            val t = Component.translatable("cobbleverseplus.hunt.badge", it.replaceFirstChar { c -> c.uppercaseChar() }, s.encounters[it] ?: 0).string
            g.drawString(font, t, cx + cw - font.width(t), y, theme.gold, true)
        }
        y += 12
        val top = s.encounters.entries.sortedByDescending { it.value }.take(6)
        val colW = cw / 3
        top.forEachIndexed { i, e ->
            val x = cx + (i % 3) * colW
            val ey = y + (i / 3) * 11
            g.drawString(font, font.plainSubstrByWidth("${e.key.replaceFirstChar { it.uppercaseChar() }}: ${e.value}", colW - 4), x, ey, theme.text, false)
        }
        if (top.isEmpty()) g.drawString(font, "—", cx, y, theme.textDim, false)
    }

    // ================================================================== Sonda

    private fun drawProbe(g: GuiGraphics) {
        val theme = Themes.current()
        val lines = DataProbe.lastLines
        if (lines.isEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.probe.empty"), cx, cy, theme.textDim, false)
            return
        }
        val maxLines = (ch - 30) / 10
        scroll = scroll.coerceIn(0, maxOf(0, lines.size - maxLines))
        lines.drop(scroll).take(maxLines).forEachIndexed { i, line ->
            val color = when {
                line.startsWith("■") -> theme.accent2
                line.contains("[ruta]") -> theme.gold
                else -> theme.text
            }
            g.drawString(font, font.plainSubstrByWidth(line, cw - 6), cx, cy + i * 10, color, false)
        }
        if (lines.size > maxLines) {
            val trackH = maxLines * 10
            val thumbH = maxOf(8, trackH * maxLines / lines.size)
            val thumbY = cy + (trackH - thumbH) * scroll / (lines.size - maxLines)
            g.fill(cx + cw - 3, cy, cx + cw - 1, cy + trackH, Colors.withAlpha(theme.border, 0.3f))
            g.fill(cx + cw - 3, thumbY, cx + cw - 1, thumbY + thumbH, theme.accent2)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (tab in setOf(HubTab.PROBE, HubTab.JOURNAL, HubTab.MEDALS, HubTab.SHOWCASE, HubTab.WISHLIST) && scrollY != 0.0) {
            val step = if (tab == HubTab.PROBE) 3 else 1
            scroll -= if (scrollY > 0) step else -step
            if (scroll < 0) scroll = 0
            if (tab == HubTab.WISHLIST) rebuildWidgets()
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    // ================================================================== Gimnasio

    private data class GymPick(val mon: MonView, val inParty: Boolean, val offense: Float, val defense: Float, val score: Float)

    private var gymCache: Pair<String, List<GymPick>>? = null
    private var gymCacheAt = 0L

    private fun gymPicks(): List<GymPick> {
        val now = Anim.now()
        val cached = gymCache
        if (cached != null && cached.first == gymType && now - gymCacheAt < 3000L) return cached.second
        val party = party?.filterNotNull().orEmpty()
        val pc = CobblemonBridge.pcPokemon().mapNotNull { CobblemonBridge.viewOf(it) }
        val all = party.map { it to true } + pc.filter { p -> party.none { it.uuid == p.uuid } }.map { it to false }
        val maxLevel = maxOf(1, all.maxOfOrNull { it.first.level } ?: 1)
        val picks = all.map { (m, inParty) ->
            val attacks = m.moves.mapNotNull { it.type }.ifEmpty { m.types }
            val off = TypeChart.best(attacks, listOf(gymType))
            val def = TypeChart.multiplier(gymType, m.types)
            val levelFactor = 0.5f + 0.5f * (m.level / maxLevel.toFloat())
            GymPick(m, inParty, off, def, off / maxOf(def, 0.25f) * levelFactor)
        }.sortedByDescending { it.score }.take(6)
        gymCache = gymType to picks
        gymCacheAt = now
        return picks
    }

    private fun drawGym(g: GuiGraphics) {
        val theme = Themes.current()
        g.drawString(font, Component.translatable("cobbleverseplus.gym.pick"), cx, cy, theme.textDim, false)
        TypeChart.TYPES.forEachIndexed { i, t ->
            val x = cx + i * 20
            val sel = t == gymType
            val hov = hovering(x, cy + 10, 18, 18)
            val s = if (sel) 18 else if (hov) 16 else 14
            val o = (18 - s) / 2
            Draw.roundedRect(g, x + o, cy + 10 + o, s, s, 2, if (sel) TypePalette.color(t) else Colors.withAlpha(TypePalette.color(t), 0.55f))
            Icons.type(g, t, x + 5, cy + 15)
            if (sel) Draw.roundedBorder(g, x, cy + 10, 18, 18, 2, 1, 0xFFFFFFFF.toInt())
        }
        val title = Component.translatable("cobbleverseplus.gym.title", typeName(gymType)).string
        g.drawString(font, title, cx, cy + 34, TypePalette.color(gymType), true)

        val picks = gymPicks()
        if (picks.isEmpty()) return centered(g, "cobbleverseplus.team.unavailable")
        val rowH = minOf(28, (ch - 70) / 6)
        var y = cy + 46
        for ((i, p) in picks.withIndex()) {
            val r = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 50L, 260L)) else 1f
            val x = cx + ((1f - r) * 16).toInt()
            val m = p.mon
            Draw.roundedRect(g, x, y, cw, rowH - 3, 3, theme.panelBgAlt)
            g.fill(x, y, x + 3, y + rowH - 3, TypePalette.color(m.primaryType))
            g.enableScissor(x + 4, y, x + 30, y + rowH - 3)
            ModelRenderer.draw(g, m.raw, (m.uuid ?: "g$i") + "#gym", (x + 17).toFloat(), (y + rowH - 5).toFloat(), 18f, 35f)
            g.disableScissor()
            g.drawString(font, font.plainSubstrByWidth(m.species, 90), x + 34, y + 3, theme.text, true)
            val where = Component.translatable(if (p.inParty) "cobbleverseplus.gym.party" else "cobbleverseplus.gym.pc").string
            g.drawString(font, "Nv. ${m.level} · $where", x + 34, y + 13, theme.textDim, false)
            var tx = x + 130
            for (t in m.types) tx += Icons.typeChip(g, tx, y + 7, t, compact = true) + 2
            val offT = Component.translatable("cobbleverseplus.gym.hits", TypeChart.label(p.offense)).string
            val defT = Component.translatable("cobbleverseplus.gym.takes", TypeChart.label(p.defense)).string
            g.drawString(font, offT, x + 165, y + 7, HudOverlay.effColor(p.offense, theme, good = true), true)
            g.drawString(font, defT, x + 165 + font.width(offT) + 8, y + 7, HudOverlay.effColor(p.defense, theme, good = false), true)
            val best = picks.first().score.coerceAtLeast(0.01f)
            Draw.bar(g, x + cw - 50, y + 9, 44, 4, (p.score / best) * r, p.score / best, theme.gold)
            y += rowH
        }
        if (CobblemonBridge.pcPokemon().isEmpty()) {
            g.drawString(font, Component.translatable("cobbleverseplus.gym.open_pc"), cx, py + ph - 18, theme.textDim, false)
        }
    }

    // ================================================================== Comparador

    private fun drawCompare(g: GuiGraphics) {
        val theme = Themes.current()
        val p = party ?: return centered(g, "cobbleverseplus.team.unavailable")
        val a = p.getOrNull(compareA)
        val b = p.getOrNull(compareB)
        if (a == null || b == null) return centered(g, "cobbleverseplus.compare.need_two")

        val half = (cw - 8) / 2
        val baseA = SpeciesBridge.baseStats(a.raw)
        val baseB = SpeciesBridge.baseStats(b.raw)
        val top = cy + 20

        for ((i, m) in listOf(a, b).withIndex()) {
            val x = cx + i * (half + 8)
            val accent = TypePalette.color(m.primaryType)
            Draw.roundedRect(g, x, top, half, 54, 3, Colors.withAlpha(Colors.darken(accent, 0.7f), 0.85f * fade))
            Draw.roundedBorder(g, x, top, half, 54, 3, 1, accent)
            val spin = if (theme.animMs > 0L) 35f + (Anim.now() / 30L % 360L).toFloat() * (if (i == 0) 1 else -1) else 35f
            g.enableScissor(x + 1, top + 1, x + half - 1, top + 53)
            ModelRenderer.draw(g, m.raw, (m.uuid ?: "c$i") + "#cmp", (x + half / 2).toFloat(), (top + 48).toFloat(), 40f, spin)
            g.disableScissor()
            val name = (if (m.shiny) "★ " else "") + m.species + "  " + Component.translatable("cobbleverseplus.team.level", m.level).string
            g.drawString(font, font.plainSubstrByWidth(name, half - 8), x + 4, top + 4, if (m.shiny) theme.gold else 0xFFFFFFFF.toInt(), true)
            var tx = x + 4
            for (t in m.types) tx += Icons.typeChip(g, tx, top + 41, t, compact = true) + 2
            natureName(m.nature)?.let { g.drawString(font, it, x + half - 4 - font.width(it), top + 43, theme.textDim, false) }
        }

        var y = top + 60
        y = compareSection(g, "cobbleverseplus.compare.base", baseA, baseB, 255f, y, half)
        y = compareSection(g, "cobbleverseplus.compare.ivs", a.ivs, b.ivs, 31f, y + 2, half)
        compareSection(g, "cobbleverseplus.compare.evs", a.evs, b.evs, 252f, y + 2, half)
    }

    /** Sección con barras espejadas: la de A crece a la izquierda, la de B a la derecha. */
    private fun compareSection(g: GuiGraphics, key: String, a: Map<String, Int>, b: Map<String, Int>, max: Float, y0: Int, half: Int): Int {
        val theme = Themes.current()
        if (a.isEmpty() && b.isEmpty()) return y0
        val mid = cx + cw / 2
        val totalA = Stats.ORDER.sumOf { a[it] ?: 0 }
        val totalB = Stats.ORDER.sumOf { b[it] ?: 0 }
        val title = Component.translatable(key).string
        g.drawCenteredString(font, title, mid, y0, theme.accent2)
        g.drawString(font, "$totalA", mid - 40 - font.width("$totalA"), y0, if (totalA >= totalB) 0xFF4ADE80.toInt() else theme.textDim, true)
        g.drawString(font, "$totalB", mid + 40, y0, if (totalB >= totalA) 0xFF4ADE80.toInt() else theme.textDim, true)
        var y = y0 + 11
        val barMax = half - 40
        for ((i, s) in Stats.ORDER.withIndex()) {
            val va = a[s] ?: 0
            val vb = b[s] ?: 0
            val grow = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 40L, 450L)) else 1f
            val wa = (barMax * (va / max).coerceIn(0f, 1f) * grow).toInt()
            val wb = (barMax * (vb / max).coerceIn(0f, 1f) * grow).toInt()
            val ca = if (va > vb) 0xFF4ADE80.toInt() else if (va < vb) Colors.withAlpha(theme.accent, 0.6f) else theme.accent
            val cb = if (vb > va) 0xFF4ADE80.toInt() else if (vb < va) Colors.withAlpha(theme.accent, 0.6f) else theme.accent
            g.fill(mid - 20 - wa, y + 2, mid - 20, y + 6, ca)
            g.fill(mid + 20, y + 2, mid + 20 + wb, y + 6, cb)
            g.drawCenteredString(font, stat(s), mid, y, theme.text)
            g.drawString(font, "$va", mid - 22 - wa - font.width("$va") - 2, y, theme.textDim, false)
            g.drawString(font, "$vb", mid + 24 + wb, y, theme.textDim, false)
            y += 9
        }
        return y
    }

    // ================================================================== Evoluciones

    private fun drawEvolutions(g: GuiGraphics) {
        val theme = Themes.current()
        val p = party ?: return centered(g, "cobbleverseplus.team.unavailable")
        val now = Anim.now()
        if (now - evoCacheAt > 2000L || evoCache.size != p.size) {
            evoCache = p.map { m -> m?.let { SpeciesBridge.evolutionPaths(it) } ?: emptyList() }
            evoCacheAt = now
        }
        val rowH = minOf(38, (ch - 4) / 6)
        var y = cy
        for ((i, m) in p.withIndex()) {
            if (m == null || i >= 6) continue
            val paths = evoCache.getOrNull(i).orEmpty()
            val ri = if (theme.animMs > 0L) Anim.easeOutCubic(Anim.progress(tabSwitchAt + i * 50L, 260L)) else 1f
            val x = cx + ((1f - ri) * 16).toInt()
            val accent = TypePalette.color(m.primaryType)
            val ready = paths.any { it.ready }
            Draw.roundedRect(g, x, y, cw, rowH - 3, 3, Colors.withAlpha(theme.panelBgAlt, ri))
            Draw.roundedBorder(g, x, y, cw, rowH - 3, 3, 1,
                if (ready) Colors.withAlpha(theme.gold, if (theme.animMs > 0L) 0.5f + 0.5f * Anim.pulse(900L) else 1f) else Colors.withAlpha(accent, 0.6f))
            g.enableScissor(x + 1, y + 1, x + 34, y + rowH - 4)
            ModelRenderer.draw(g, m.raw, (m.uuid ?: "e$i") + "#evo", (x + 17).toFloat(), (y + rowH - 6).toFloat(), 22f, 35f)
            g.disableScissor()
            g.drawString(font, font.plainSubstrByWidth(m.species, 80), x + 38, y + 4, theme.text, true)
            g.drawString(font, Component.translatable("cobbleverseplus.team.level", m.level), x + 38, y + 15, theme.textDim, false)

            val px0 = x + 122
            if (paths.isEmpty()) {
                g.drawString(font, Component.translatable("cobbleverseplus.evo.final"), px0, y + 10, theme.textDim, false)
            }
            for ((j, path) in paths.take(2).withIndex()) {
                val ly = y + 3 + j * ((rowH - 6) / 2)
                var lx = px0
                val icon = when (path.kind) {
                    "item" -> path.itemId ?: "cobblemon:fire_stone"
                    "trade" -> "minecraft:emerald"
                    "levelup" -> "cobblemon:rare_candy"
                    else -> "minecraft:compass"
                }
                Icons.item(g, Icons.stack(icon), lx.toFloat(), (ly - 3).toFloat(), 0.75f)
                lx += 14
                val target = "→ ${path.resultName}"
                g.drawString(font, target, lx, ly, if (path.ready) theme.gold else 0xFFFFFFFF.toInt(), true)
                lx += font.width(target) + 6
                for (r in path.reqs.take(3)) {
                    val mark = when (r.met) { true -> "✔"; false -> "✘"; null -> "•" }
                    val markColor = when (r.met) { true -> 0xFF4ADE80.toInt(); false -> 0xFFF87171.toInt(); null -> theme.textDim }
                    val prog = if (r.current != null && r.target != null) " ${r.current}/${r.target}" else ""
                    val text = r.label.string + prog
                    val maxW = x + cw - 6 - lx - 10
                    if (maxW < 30) break
                    g.drawString(font, mark, lx, ly, markColor, true)
                    val shown = font.plainSubstrByWidth(text, maxW)
                    g.drawString(font, shown, lx + 8, ly, theme.text, false)
                    lx += 8 + font.width(shown) + 8
                }
                if (path.ready) {
                    val badge = Component.translatable("cobbleverseplus.evo.ready").string
                    g.drawString(font, badge, x + cw - 6 - font.width(badge), y + 3, theme.gold, true)
                }
            }
            y += rowH
        }
    }

    // ================================================================== Deseos

    private fun drawWishlist(g: GuiGraphics) {
        val theme = Themes.current()
        val list = StatsStore.stats.wishlist
        if (list.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.wish.empty"), cx + cw / 2, cy + ch / 2 - 4, theme.textDim)
            g.drawCenteredString(font, Component.translatable("cobbleverseplus.wish.hint"), cx + cw / 2, cy + ch / 2 + 8, theme.textDim)
            return
        }
        val rowH = 24
        val visible = (ch - 24) / rowH
        for ((i, id) in list.drop(scroll).take(visible).withIndex()) {
            val y = cy + 24 + i * rowH
            val ref = SpeciesBridge.find(id)
            val accent = TypePalette.color(ref?.primaryType)
            Draw.roundedRect(g, cx, y, cw - 22, rowH - 3, 3, theme.panelBgAlt)
            g.fill(cx, y, cx + 3, y + rowH - 3, accent)
            g.enableScissor(cx + 4, y, cx + 30, y + rowH - 3)
            ModelRenderer.drawRenderable(g, SpeciesBridge.renderable(id, false), "$id#wish", (cx + 17).toFloat(), (y + rowH - 5).toFloat(), 18f, 35f)
            g.disableScissor()
            g.drawString(font, ref?.name ?: id, cx + 34, y + 6, theme.text, true)
            var tx = cx + 34 + font.width(ref?.name ?: id) + 6
            ref?.types?.forEach { tx += Icons.typeChip(g, tx, y + 5, it, compact = true) + 2 }
            val seen = StatsStore.stats.encounters.entries.firstOrNull { it.key.lowercase().filter { c -> c.isLetterOrDigit() } == id }?.value ?: 0
            val seenText = Component.translatable("cobbleverseplus.wish.seen", seen).string
            g.drawString(font, seenText, cx + cw - 28 - font.width(seenText), y + 7, theme.textDim, false)
        }
    }

    // ================================================================== Vitrina shiny

    private data class ShinyEntry(val id: String, val name: String, val time: Long, val type: String?)

    private fun shinyEntries(): List<ShinyEntry> = StatsStore.stats.shinyGallery.mapNotNull { raw ->
        val p = raw.split('|')
        when {
            p.size >= 4 -> ShinyEntry(p[0], p[1], p[2].toLongOrNull() ?: 0L, p[3].ifEmpty { null })
            p.size == 3 -> ShinyEntry(p[0].lowercase().filter { it.isLetterOrDigit() }, p[0], p[1].toLongOrNull() ?: 0L, p[2].ifEmpty { null })
            else -> null
        }
    }

    private fun drawShowcase(g: GuiGraphics) {
        val theme = Themes.current()
        val entries = shinyEntries()
        if (entries.isEmpty()) return centered(g, "cobbleverseplus.showcase.empty")
        g.drawString(font, Component.translatable("cobbleverseplus.showcase.count", entries.size), cx, cy, theme.gold, true)
        val cols = 4
        val gap = 6
        val cellW = (cw - gap * (cols - 1)) / cols
        val cellH = (ch - 16 - gap) / 2
        val rows = (entries.size + cols - 1) / cols
        scroll = scroll.coerceIn(0, maxOf(0, rows - 2))
        val fmt = SimpleDateFormat("dd/MM/yyyy")
        val t = Anim.now()
        for ((i, e) in entries.withIndex()) {
            val row = i / cols - scroll
            if (row < 0 || row > 1) continue
            val x = cx + (i % cols) * (cellW + gap)
            val y = cy + 14 + row * (cellH + gap)
            val accent = TypePalette.color(e.type)
            Draw.roundedRect(g, x, y, cellW, cellH, 3, Colors.withAlpha(Colors.darken(accent, 0.75f), 0.9f))
            Draw.roundedBorder(g, x, y, cellW, cellH, 3, 1, theme.gold)
            // Pedestal
            val baseY = y + cellH - 26
            Draw.roundedRect(g, x + cellW / 2 - 22, baseY, 44, 6, 2, Colors.withAlpha(theme.gold, 0.55f))
            Draw.roundedRect(g, x + cellW / 2 - 16, baseY + 5, 32, 4, 1, Colors.withAlpha(theme.gold, 0.35f))
            // Destellos alrededor
            if (theme.animMs > 0L) {
                for (k in 0 until 5) {
                    val phase = ((t + k * 377L + i * 131L) % 1600L) / 1600f
                    val sx = x + 6 + ((k * 37 + i * 13) % (cellW - 12))
                    val sy = baseY - (phase * (cellH - 40)).toInt()
                    g.fill(sx, sy, sx + 1, sy + 1, Colors.withAlpha(theme.gold, 1f - phase))
                }
            }
            g.enableScissor(x + 1, y + 1, x + cellW - 1, y + cellH - 1)
            val spin = if (theme.animMs > 0L) (t / 20L % 360L).toFloat() + i * 40f else 35f
            ModelRenderer.drawRenderable(g, SpeciesBridge.renderable(e.id, true), "${e.id}#show$i", (x + cellW / 2).toFloat(), baseY.toFloat(), minOf(cellH - 34, 56).toFloat(), spin)
            g.disableScissor()
            if (theme.animMs > 0L) Draw.glint(g, x, y, cellW, cellH, 3200L + i * 211L, 0x40FFFFFF)
            g.drawCenteredString(font, font.plainSubstrByWidth("★ " + e.name, cellW - 6), x + cellW / 2, y + cellH - 18, theme.gold)
            g.drawCenteredString(font, fmt.format(Date(e.time)), x + cellW / 2, y + cellH - 9, theme.textDim)
        }
        if (rows > 2) g.drawString(font, "⇅", cx + cw - 8, cy, theme.textDim, false)
    }

    // ================================================================== Ajustes

    private fun drawSettingsFooter(g: GuiGraphics) {
        val rows = (settings.size + 2) / 3
        g.drawString(font, Component.translatable("cobbleverseplus.settings.hint"), cx, cy + rows * 21 + 4, Themes.current().textDim, false)
    }
}
