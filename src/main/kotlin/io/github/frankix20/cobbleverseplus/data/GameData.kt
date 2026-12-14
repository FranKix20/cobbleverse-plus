package io.github.frankix20.cobbleverseplus.data

/** Datos de juego estáticos. No dependen de Cobblemon, así que nunca se rompen con una actualización. */
object TypeChart {
    val TYPES = listOf(
        "normal", "fire", "water", "electric", "grass", "ice", "fighting", "poison", "ground",
        "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy",
    )

    private class Row(val strong: Set<String>, val weak: Set<String>, val immune: Set<String> = emptySet())

    private val CHART: Map<String, Row> = mapOf(
        "normal" to Row(setOf(), setOf("rock", "steel"), setOf("ghost")),
        "fire" to Row(setOf("grass", "ice", "bug", "steel"), setOf("fire", "water", "rock", "dragon")),
        "water" to Row(setOf("fire", "ground", "rock"), setOf("water", "grass", "dragon")),
        "electric" to Row(setOf("water", "flying"), setOf("electric", "grass", "dragon"), setOf("ground")),
        "grass" to Row(setOf("water", "ground", "rock"), setOf("fire", "grass", "poison", "flying", "bug", "dragon", "steel")),
        "ice" to Row(setOf("grass", "ground", "flying", "dragon"), setOf("fire", "water", "ice", "steel")),
        "fighting" to Row(setOf("normal", "ice", "rock", "dark", "steel"), setOf("poison", "flying", "psychic", "bug", "fairy"), setOf("ghost")),
        "poison" to Row(setOf("grass", "fairy"), setOf("poison", "ground", "rock", "ghost"), setOf("steel")),
        "ground" to Row(setOf("fire", "electric", "poison", "rock", "steel"), setOf("grass", "bug"), setOf("flying")),
        "flying" to Row(setOf("grass", "fighting", "bug"), setOf("electric", "rock", "steel")),
        "psychic" to Row(setOf("fighting", "poison"), setOf("psychic", "steel"), setOf("dark")),
        "bug" to Row(setOf("grass", "psychic", "dark"), setOf("fire", "fighting", "poison", "flying", "ghost", "steel", "fairy")),
        "rock" to Row(setOf("fire", "ice", "flying", "bug"), setOf("fighting", "ground", "steel")),
        "ghost" to Row(setOf("psychic", "ghost"), setOf("dark"), setOf("normal")),
        "dragon" to Row(setOf("dragon"), setOf("steel"), setOf("fairy")),
        "dark" to Row(setOf("psychic", "ghost"), setOf("fighting", "dark", "fairy")),
        "steel" to Row(setOf("ice", "rock", "fairy"), setOf("fire", "water", "electric", "steel")),
        "fairy" to Row(setOf("fighting", "dragon", "dark"), setOf("fire", "poison", "steel")),
    )

    /** Multiplicador de un ataque de tipo [attack] contra un defensor con tipos [defense]. */
    fun multiplier(attack: String, defense: List<String>): Float {
        val row = CHART[attack.lowercase()] ?: return 1f
        var m = 1f
        for (d in defense) {
            val t = d.lowercase()
            m *= when (t) {
                in row.immune -> 0f
                in row.strong -> 2f
                in row.weak -> 0.5f
                else -> 1f
            }
        }
        return m
    }

    /** Mejor multiplicador entre varios tipos de ataque. */
    fun best(attacks: Collection<String>, defense: List<String>): Float =
        if (attacks.isEmpty() || defense.isEmpty()) 1f else attacks.maxOf { multiplier(it, defense) }

    fun label(m: Float): String = when {
        m == 0f -> "×0"
        m <= 0.25f -> "×¼"
        m <= 0.5f -> "×½"
        m >= 4f -> "×4"
        m >= 2f -> "×2"
        else -> "×1"
    }
}

object Natures {
    /** naturaleza -> (estadística que sube, estadística que baja). Neutras no aparecen. */
    private val EFFECTS: Map<String, Pair<String, String>> = mapOf(
        "lonely" to ("atk" to "def"), "brave" to ("atk" to "spe"), "adamant" to ("atk" to "spa"), "naughty" to ("atk" to "spd"),
        "bold" to ("def" to "atk"), "relaxed" to ("def" to "spe"), "impish" to ("def" to "spa"), "lax" to ("def" to "spd"),
        "timid" to ("spe" to "atk"), "hasty" to ("spe" to "def"), "jolly" to ("spe" to "spa"), "naive" to ("spe" to "spd"),
        "modest" to ("spa" to "atk"), "mild" to ("spa" to "def"), "quiet" to ("spa" to "spe"), "rash" to ("spa" to "spd"),
        "calm" to ("spd" to "atk"), "gentle" to ("spd" to "def"), "sassy" to ("spd" to "spe"), "careful" to ("spd" to "spa"),
    )

    fun effect(nature: String?): Pair<String, String>? = nature?.lowercase()?.let { EFFECTS[it] }
}

object Stats {
    val ORDER = listOf("hp", "atk", "def", "spa", "spd", "spe")

    /** Calificación del "juez" según la suma de IVs (máximo 186). */
    fun judgeKey(total: Int): String = when {
        total >= 151 -> "outstanding"
        total >= 121 -> "relatively_superior"
        total >= 91 -> "above_average"
        else -> "decent"
    }
}

object SpecialSpecies {
    /** Respaldo por si las etiquetas de especie no llegan al cliente. Nombres normalizados (solo letras). */
    private val LEGENDARY = setOf(
        "articuno", "zapdos", "moltres", "mewtwo", "mew", "raikou", "entei", "suicune", "lugia", "hooh", "celebi",
        "regirock", "regice", "registeel", "latias", "latios", "kyogre", "groudon", "rayquaza", "jirachi", "deoxys",
        "uxie", "mesprit", "azelf", "dialga", "palkia", "heatran", "regigigas", "giratina", "cresselia", "phione",
        "manaphy", "darkrai", "shaymin", "arceus", "victini", "cobalion", "terrakion", "virizion", "tornadus",
        "thundurus", "reshiram", "zekrom", "landorus", "kyurem", "keldeo", "meloetta", "genesect", "xerneas",
        "yveltal", "zygarde", "diancie", "hoopa", "volcanion", "typenull", "silvally", "tapukoko", "tapulele",
        "tapubulu", "tapufini", "cosmog", "cosmoem", "solgaleo", "lunala", "necrozma", "magearna", "marshadow",
        "zeraora", "meltan", "melmetal", "zacian", "zamazenta", "eternatus", "kubfu", "urshifu", "zarude",
        "regieleki", "regidrago", "glastrier", "spectrier", "calyrex", "enamorus", "wochien", "chienpao", "tinglu",
        "chiyu", "koraidon", "miraidon", "okidogi", "munkidori", "fezandipiti", "ogerpon", "terapagos", "pecharunt",
    )
    private val ULTRA_BEAST = setOf(
        "nihilego", "buzzwole", "pheromosa", "xurkitree", "celesteela", "kartana", "guzzlord", "poipole",
        "naganadel", "stakataka", "blacephalon",
    )
    private val PARADOX = setOf(
        "greattusk", "screamtail", "brutebonnet", "fluttermane", "slitherwing", "sandyshocks", "roaringmoon",
        "walkingwake", "gougingfire", "ragingbolt", "irontreads", "ironbundle", "ironhands", "ironjugulis",
        "ironmoth", "ironthorns", "ironvaliant", "ironleaves", "ironboulder", "ironcrown",
    )

    enum class Kind { LEGENDARY, MYTHICAL, ULTRA_BEAST, PARADOX }

    /** Usa las etiquetas de Cobblemon si existen; si no, la lista de respaldo. */
    fun classify(speciesId: String, labels: Set<String>): Kind? {
        val l = labels.map { it.lowercase() }
        when {
            "mythical" in l -> return Kind.MYTHICAL
            "legendary" in l -> return Kind.LEGENDARY
            "ultra_beast" in l || "ultrabeast" in l -> return Kind.ULTRA_BEAST
            "paradox" in l -> return Kind.PARADOX
        }
        val n = speciesId.lowercase().filter { it.isLetter() }
        return when (n) {
            in LEGENDARY -> Kind.LEGENDARY
            in ULTRA_BEAST -> Kind.ULTRA_BEAST
            in PARADOX -> Kind.PARADOX
            else -> null
        }
    }
}

/** Regiones por rango de número de Pokédex nacional. */
object Regions {
    data class Region(val key: String, val first: Int, val last: Int) {
        val size get() = last - first + 1
    }

    val ALL = listOf(
        Region("kanto", 1, 151), Region("johto", 152, 251), Region("hoenn", 252, 386),
        Region("sinnoh", 387, 493), Region("unova", 494, 649), Region("kalos", 650, 721),
        Region("alola", 722, 809), Region("galar", 810, 905), Region("paldea", 906, 1025),
    )

    fun of(dex: Int): Region? = ALL.firstOrNull { dex in it.first..it.last }
}
