package io.github.frankix20.cobbleverseplus.data

/** Datos de objetos de Cobblemon para tooltips, asesor y recomendaciones. Todo estático y tolerante. */
object ItemData {

    // ---------------------------------------------------------------- Poké Balls

    /** Poké Balls con una condición especial: id -> tipos que favorece (vacío si la condición no es de tipo). */
    val BALL_TYPES: Map<String, List<String>> = mapOf(
        "net_ball" to listOf("water", "bug"),
    )

    val BALLS_WITH_INFO = setOf(
        "poke_ball", "great_ball", "ultra_ball", "master_ball", "safari_ball", "fast_ball", "level_ball",
        "lure_ball", "heavy_ball", "love_ball", "friend_ball", "moon_ball", "sport_ball", "net_ball", "dive_ball",
        "nest_ball", "repeat_ball", "timer_ball", "luxury_ball", "premier_ball", "dusk_ball", "heal_ball",
        "quick_ball", "cherish_ball", "park_ball", "dream_ball", "beast_ball",
    )

    fun isBall(path: String) = path.endsWith("_ball")

    // ---------------------------------------------------------------- Bayas

    /** baya -> tipo cuyo daño reduce (bayas de resistencia). */
    val RESIST_BERRIES: Map<String, String> = mapOf(
        "occa_berry" to "fire", "passho_berry" to "water", "wacan_berry" to "electric", "rindo_berry" to "grass",
        "yache_berry" to "ice", "chople_berry" to "fighting", "kebia_berry" to "poison", "shuca_berry" to "ground",
        "coba_berry" to "flying", "payapa_berry" to "psychic", "tanga_berry" to "bug", "charti_berry" to "rock",
        "kasib_berry" to "ghost", "haban_berry" to "dragon", "colbur_berry" to "dark", "babiri_berry" to "steel",
        "roseli_berry" to "fairy", "chilan_berry" to "normal",
    )

    /** Bayas con efecto propio (clave de idioma = cobbleverseplus.berry.<id>). */
    val EFFECT_BERRIES = setOf(
        "oran_berry", "sitrus_berry", "lum_berry", "leppa_berry", "cheri_berry", "chesto_berry", "pecha_berry",
        "rawst_berry", "aspear_berry", "persim_berry", "figy_berry", "wiki_berry", "mago_berry", "aguav_berry",
        "iapapa_berry", "liechi_berry", "ganlon_berry", "salac_berry", "petaya_berry", "apicot_berry",
    )

    // ---------------------------------------------------------------- Objetos equipables

    enum class Role { OFFENSE, DEFENSE, SPEED, UTILITY, TRAINING }

    /** objeto -> rol. La descripción está en cobbleverseplus.held.<id>. */
    val HELD: Map<String, Role> = mapOf(
        "life_orb" to Role.OFFENSE, "choice_band" to Role.OFFENSE, "choice_specs" to Role.OFFENSE,
        "choice_scarf" to Role.SPEED, "expert_belt" to Role.OFFENSE, "muscle_band" to Role.OFFENSE,
        "wise_glasses" to Role.OFFENSE, "scope_lens" to Role.OFFENSE, "kings_rock" to Role.OFFENSE,
        "leftovers" to Role.DEFENSE, "black_sludge" to Role.DEFENSE, "assault_vest" to Role.DEFENSE,
        "rocky_helmet" to Role.DEFENSE, "eviolite" to Role.DEFENSE, "focus_sash" to Role.DEFENSE,
        "shell_bell" to Role.DEFENSE, "quick_claw" to Role.SPEED, "weakness_policy" to Role.OFFENSE,
        "exp_share" to Role.TRAINING, "lucky_egg" to Role.TRAINING, "soothe_bell" to Role.TRAINING,
        "amulet_coin" to Role.UTILITY, "everstone" to Role.UTILITY, "light_clay" to Role.UTILITY,
        "air_balloon" to Role.UTILITY, "heavy_duty_boots" to Role.UTILITY, "power_weight" to Role.TRAINING,
        "power_bracer" to Role.TRAINING, "power_belt" to Role.TRAINING, "power_lens" to Role.TRAINING,
        "power_band" to Role.TRAINING, "power_anklet" to Role.TRAINING, "macho_brace" to Role.TRAINING,
    )

    /** objeto potenciador -> tipo que potencia. */
    val TYPE_BOOSTERS: Map<String, String> = mapOf(
        "charcoal" to "fire", "mystic_water" to "water", "miracle_seed" to "grass", "magnet" to "electric",
        "never_melt_ice" to "ice", "black_belt" to "fighting", "poison_barb" to "poison", "soft_sand" to "ground",
        "sharp_beak" to "flying", "twisted_spoon" to "psychic", "silver_powder" to "bug", "hard_stone" to "rock",
        "spell_tag" to "ghost", "dragon_fang" to "dragon", "black_glasses" to "dark", "metal_coat" to "steel",
        "silk_scarf" to "normal", "fairy_feather" to "fairy",
    )

    fun boosterFor(type: String): String? = TYPE_BOOSTERS.entries.firstOrNull { it.value == type }?.key

    /** Objetos de evolución conocidos (además de los que detecta el equipo). */
    val EVOLUTION_ITEMS = setOf(
        "fire_stone", "water_stone", "thunder_stone", "leaf_stone", "moon_stone", "sun_stone", "shiny_stone",
        "dusk_stone", "dawn_stone", "ice_stone", "oval_stone", "kings_rock", "metal_coat", "dragon_scale",
        "upgrade", "dubious_disc", "protector", "electirizer", "magmarizer", "reaper_cloth", "razor_claw",
        "razor_fang", "prism_scale", "whipped_dream", "sachet", "deep_sea_tooth", "deep_sea_scale",
        "link_cable", "tart_apple", "sweet_apple", "cracked_pot", "chipped_pot", "galarica_cuff",
        "galarica_wreath", "black_augurite", "peat_block", "auspicious_armor", "malicious_armor",
        "scroll_of_darkness", "scroll_of_waters", "syrupy_apple", "unremarkable_teacup", "masterpiece_teacup",
        "metal_alloy",
    )
}

/** Logros propios del mod. La condición se evalúa con [AchievementContext]. */
data class AchievementContext(
    val captures: Int, val shinies: Int, val legendaries: Int, val battles: Int, val levelUps: Int,
    val evolutions: Int, val badges: Int, val dexSeen: Int, val dexCaught: Int,
)

data class AchievementDef(val id: String, val icon: String, val check: (AchievementContext) -> Boolean)

object Achievements {
    val ALL = listOf(
        AchievementDef("first_capture", "cobblemon:poke_ball") { it.captures >= 1 },
        AchievementDef("captures_10", "cobblemon:great_ball") { it.captures >= 10 },
        AchievementDef("captures_50", "cobblemon:ultra_ball") { it.captures >= 50 },
        AchievementDef("captures_150", "cobblemon:master_ball") { it.captures >= 150 },
        AchievementDef("first_shiny", "minecraft:glowstone_dust") { it.shinies >= 1 },
        AchievementDef("shiny_5", "minecraft:nether_star") { it.shinies >= 5 },
        AchievementDef("legend_seen", "minecraft:dragon_breath") { it.legendaries >= 1 },
        AchievementDef("legend_5", "minecraft:dragon_egg") { it.legendaries >= 5 },
        AchievementDef("battles_10", "minecraft:iron_sword") { it.battles >= 10 },
        AchievementDef("battles_100", "minecraft:netherite_sword") { it.battles >= 100 },
        AchievementDef("evolutions_5", "cobblemon:fire_stone") { it.evolutions >= 5 },
        AchievementDef("levels_100", "cobblemon:rare_candy") { it.levelUps >= 100 },
        AchievementDef("badge_1", "minecraft:gold_nugget") { it.badges >= 1 },
        AchievementDef("badge_4", "minecraft:gold_ingot") { it.badges >= 4 },
        AchievementDef("badge_8", "minecraft:gold_block") { it.badges >= 8 },
        AchievementDef("dex_50", "minecraft:book") { it.dexSeen >= 50 },
        AchievementDef("dex_caught_100", "minecraft:writable_book") { it.dexCaught >= 100 },
        AchievementDef("dex_caught_300", "minecraft:enchanted_book") { it.dexCaught >= 300 },
    )
}
