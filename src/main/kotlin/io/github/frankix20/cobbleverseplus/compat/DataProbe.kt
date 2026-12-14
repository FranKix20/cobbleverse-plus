package io.github.frankix20.cobbleverseplus.compat

import io.github.frankix20.cobbleverseplus.CobbleversePlusClient
import io.github.frankix20.cobbleverseplus.config.ConfigManager
import io.github.frankix20.cobbleverseplus.ui.CvpToasts
import io.github.frankix20.cobbleverseplus.ui.HubScreen
import io.github.frankix20.cobbleverseplus.ui.theme.Themes
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Sonda de la etapa 0: anota qué datos recibe realmente el cliente para decidir qué funciones son viables.
 * Escribe el informe en <instancia>/cobbleverseplus-probe.txt y en latest.log.
 */
object DataProbe {
    var lastLines: List<String> = emptyList()
        private set

    val reportFile: Path
        get() = FabricLoader.getInstance().gameDir.resolve("cobbleverseplus-probe.txt")

    private var pendingTicks = -1

    fun register() {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> pendingTicks = 100 } // ~5 s tras entrar

        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (pendingTicks > 0) {
                pendingTicks--
                if (pendingTicks == 0 && ConfigManager.config.probeOnJoin) run(mc, announce = true)
            }
        }

        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommandManager.literal("cvp")
                    .then(ClientCommandManager.literal("probe").executes {
                        run(Minecraft.getInstance(), announce = true)
                        1
                    })
                    .then(ClientCommandManager.literal("session").executes {
                        val mc = Minecraft.getInstance()
                        mc.tell { mc.setScreen(io.github.frankix20.cobbleverseplus.ui.SessionScreen(null)) }
                        1
                    })
                    .then(ClientCommandManager.literal("hub").executes {
                        val mc = Minecraft.getInstance()
                        mc.tell { mc.setScreen(HubScreen(null)) }
                        1
                    })
            )
        }
    }

    fun run(mc: Minecraft, announce: Boolean): List<String> {
        val out = ArrayList<String>()
        fun section(title: String) = out.add("■ $title")
        fun line(text: String) = out.add("  $text")

        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        out.add("Cobbleverse Plus ${CobbleversePlusClient.version} — sonda de datos ($stamp)")

        section("Mods relevantes")
        val interesting = setOf(
            "fabric-language-kotlin", "roughlyenoughitems", "sophisticatedbackpacks", "accessories",
            "trinkets", "iris", "sodium", "modmenu", "lambdynlights", "xaerominimap", "rctmod",
        )
        FabricLoader.getInstance().allMods
            .map { it.metadata }
            .filter { "cobble" in it.id || it.id in interesting }
            .sortedBy { it.id }
            .forEach { line("${it.id} ${it.version.friendlyString}") }

        section("Equipo (datos en cliente)")
        val party = CobblemonBridge.party()
        CobblemonBridge.lastPartyTrace.forEach { line("[ruta] $it") }
        if (party == null) {
            line("NO se pudo leer el equipo (ver [ruta] arriba)")
        } else {
            line("Ranuras: ${party.size}, ocupadas: ${party.count { it != null }}")
            party.forEachIndexed { i, m ->
                if (m != null) {
                    line(
                        "#${i + 1} ${m.species} Nv.${m.level}${if (m.shiny) " ★" else ""} " +
                            "HP ${m.hp}/${m.maxHp} tipos=${m.primaryType}/${m.secondaryType ?: "-"} " +
                            "nat=${m.nature ?: "?"} hab=${m.ability ?: "?"}"
                    )
                    line("    IVs=${fmt(m.ivs)}  EVs=${fmt(m.evs)}")
                }
            }
        }

        section("Combate")
        line("Batalla activa en cliente: ${CobblemonBridge.battleActive()?.toString() ?: "desconocido"}")

        section("Pokédex (cliente)")
        line(CobblemonBridge.pokedexDescription())
        CobblemonBridge.dexDiagnostic().forEach { line(it) }
        line("Modelos 3D: ${io.github.frankix20.cobbleverseplus.ui.ModelRenderer.status()}")

        section("Pokémon cercanos (entidades)")
        val nearby = CobblemonBridge.nearby(mc)
        val levels = nearby.map { it.level }.distinct().sorted()
        line("Total: ${nearby.size}, salvajes: ${nearby.count { it.wild == true }}, shinies: ${nearby.count { it.shiny }}")
        line(
            "Niveles vistos: ${levels.take(12)} → " + when {
                nearby.isEmpty() -> "sin datos (acércate a Pokémon salvajes y repite /cvp probe)"
                levels.any { it > 1 } -> "el nivel SÍ llega al cliente"
                else -> "el nivel posiblemente NO se sincroniza"
            }
        )
        nearby.take(6).forEach {
            line("${it.species} Nv.${it.level}${if (it.shiny) " ★" else ""} salvaje=${it.wild} aspects=${it.aspects.take(4)}")
        }

        section("Logros (posibles medallas / progreso)")
        out += advancementLines(mc)

        section("Medallas (CobbleverseBadges)")
        val badges = io.github.frankix20.cobbleverseplus.tracker.ProgressTracker.badges()
        line("Registradas: ${badges.size}, obtenidas en este mundo: ${io.github.frankix20.cobbleverseplus.config.BadgeStore.obtained().size}")
        line("Ejemplos: ${badges.take(8).joinToString { it.id }}")

        section("Asesor (datos de aprendizaje)")
        line(CobblemonBridge.learnsetDiagnostic())
        line("Movimiento de prueba 'thunderbolt': ${CobblemonBridge.move("thunderbolt") ?: "NO encontrado"}")

        section("Objetos de otros mods")
        for (ns in listOf("tmcraft", "mega_showdown")) {
            val ids = net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().filter { it.namespace == ns }
            line("$ns: ${ids.size} objetos. Ejemplos: ${ids.take(6).joinToString { it.path }}")
        }

        lastLines = out
        write(out)
        out.forEach { CobbleversePlusClient.LOGGER.info("[Sonda] {}", it) }

        if (announce) announce(mc, party)
        return out
    }

    private fun advancementLines(mc: Minecraft): List<String> = try {
        val nodes = mc.player?.connection?.advancements?.tree?.nodes()
        if (nodes == null) {
            listOf("  Sin conexión")
        } else {
            val byNamespace = nodes.groupingBy { it.holder().id().namespace }.eachCount()
                .entries.sortedByDescending { it.value }
            listOf("  Total: ${nodes.size}") + byNamespace.take(10).map { "  ${it.key}: ${it.value}" }
        }
    } catch (t: Throwable) {
        listOf("  Error: ${t.javaClass.simpleName}")
    }

    private fun announce(mc: Minecraft, party: List<MonView?>?) {
        val ok = party != null
        val ivs = party?.firstOrNull { it != null }?.ivs?.isNotEmpty() == true
        mc.player?.displayClientMessage(
            Component.literal("[Cobbleverse Plus] ").withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.translatable("cobbleverseplus.probe.chat").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" equipo=" + (if (ok) "✔" else "✘") + " ivs=" + (if (ivs) "✔" else "✘"))
                    .withStyle(if (ok && ivs) ChatFormatting.GREEN else ChatFormatting.GOLD)),
            false
        )
        CvpToasts.show(
            Component.translatable("cobbleverseplus.probe.toast.title"),
            Component.translatable("cobbleverseplus.probe.toast.body"),
            Themes.current().accent2,
            sound = false,
        )
    }

    private fun write(lines: List<String>) {
        try {
            Files.write(reportFile, lines)
        } catch (t: Throwable) {
            CobbleversePlusClient.LOGGER.warn("No se pudo escribir el informe de la sonda", t)
        }
    }

    private fun fmt(map: Map<String, Int>): String =
        if (map.isEmpty()) "(vacío)" else map.entries.joinToString(" ") { "${it.key}:${it.value}" }
}
