package com.pratwhou.pocketcraft.protocol

import android.content.Context
import kotlin.math.abs

/**
 * Full Minecraft 1.21.11 item registry (1,505 exact protocol IDs), block-state map colors,
 * Bedrock block colors, and fallback procedural icon classification.
 */
object MinecraftCatalog {

    @Volatile
    private var javaItemNames: Array<String> = emptyArray()

    fun init(context: Context) {
        if (javaItemNames.isNotEmpty()) return
        synchronized(this) {
            if (javaItemNames.isNotEmpty()) return
            runCatching {
                context.applicationContext.assets.open("java_items_1_21_11.txt").bufferedReader().use { reader ->
                    javaItemNames = reader.readLines().map { it.trim() }.toTypedArray()
                }
            }
        }
    }

    /**
     * Exact Minecraft 1.21.11 protocol ID -> snake_case material ID (e.g. 936 -> "diamond_sword").
     */
    fun resolveMaterialId(itemId: Int): String {
        val fromAsset = javaItemNames.getOrNull(itemId)
        if (!fromAsset.isNullOrBlank() && fromAsset != "air") return fromAsset
        val fallback = COMMON_ITEMS[itemId] ?: return ""
        return fallback.trim().lowercase().replace("&", "and").replace(Regex("\\s+"), "_")
    }

    enum class ItemVisualKind {
        SWORD, PICKAXE, AXE, SHOVEL, HOE, BOW,
        HELMET, CHESTPLATE, LEGGINGS, BOOTS,
        SHIELD, TOTEM, APPLE, FOOD, POTION, PEARL,
        INGOT, GEM, BOOK, CHEST, TORCH, BUCKET, COMPASS,
        GLASS_PANE, BARRIER, ARROW, BLOCK, GENERIC
    }

    private val PUA_GLYPH_REGEX = Regex("[\\uE000-\\uF8FF]|[\\uDB80-\\uDBBF][\\uDC00-\\uDFFF]|[\\uDBC0-\\uDBFF][\\uDC00-\\uDFFF]")

    /**
     * Strips Unicode Private Use Area characters injected by ItemsAdder / Oraxen / custom resource-pack
     * server GUIs so Android never renders broken glyph boxes or weird spacing inside /shop titles or lore.
     */
    fun sanitizeUiText(raw: String): String =
        PUA_GLYPH_REGEX.replace(raw, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()

    fun isFillerSlot(slot: com.pratwhou.pocketcraft.model.InventorySlot): Boolean {
        val mat = slot.material.lowercase()
        val nm = sanitizeUiText(MinecraftChatFormatter.stripCodes(slot.name)).lowercase()
        val isPane = mat.contains("glass_pane") || nm.contains("glass pane")
        // Only treat unnamed/whitespace/punctuation border panes as non-clickable filler;
        // named green/red/lime action panes (e.g. "Confirm", "Cancel", "Buy 64") remain clickable!
        val blankLike = nm.isEmpty() || nm == "-" || nm == "." || nm == "_" || nm == " " ||
            nm == "filler" || nm == "border" || nm == "separator"
        return isPane && blankLike
    }

    data class ItemVisualSpec(
        val kind: ItemVisualKind,
        val primaryRgb: Int,
        val secondaryRgb: Int
    )

    const val CELL_VOID: Byte = 0
    const val CELL_LOWER: Byte = 1
    const val CELL_FLOOR: Byte = 2
    const val CELL_WALL: Byte = 3
    const val CELL_WATER: Byte = 4
    const val CELL_LAVA: Byte = 5

    /**
     * Simplified, zero-noise Minecraft floor classification for Java block state IDs.
     * Unknown states return uniform stone gray (never random modulo confetti).
     */
    fun simplifiedJavaFloorColor(stateId: Int): Pair<Byte, Int> = when (stateId) {
        in 86..101 -> CELL_WATER to 0xFF2F72E5.toInt()
        in 102..117 -> CELL_LAVA to 0xFFEB5B28.toInt()
        9 -> CELL_FLOOR to 0xFF56AD44.toInt() // Grass block
        8, in 4300..4650 -> CELL_FLOOR to 0xFFE5EEF4.toInt() // Snow
        in 118..122 -> CELL_FLOOR to 0xFFDFD392.toInt() // Sand
        in 10..13, in 15..23, in 146..230 -> CELL_FLOOR to 0xFF9E7B50.toInt() // Dirt / planks / logs
        in 231..550 -> CELL_FLOOR to 0xFF3E8C30.toInt() // Leaves
        in 4651..4720 -> CELL_FLOOR to 0xFF7CB6F5.toInt() // Ice
        in 4900..5400 -> CELL_FLOOR to 0xFF8C3B3B.toInt() // Netherrack
        else -> CELL_FLOOR to 0xFF6B717C.toInt() // Crisp uniform floor stone
    }

    fun simplifiedJavaWallColor(stateId: Int): Int = when (stateId) {
        in 86..101 -> 0xFF2F72E5.toInt()
        in 102..117 -> 0xFFEB5B28.toInt()
        in 231..550 -> 0xFF4C9E3E.toInt() // Leaves wall
        in 15..23, in 146..230 -> 0xFFC4A06B.toInt() // Wood / plank wall
        in 4900..5400 -> 0xFFA84A4A.toInt() // Nether wall
        else -> 0xFFD4CFC2.toInt() // High-contrast light wall stone
    }

    /**
     * Simplified, zero-noise Minecraft floor classification for Bedrock blocks.
     * Unknown hashed runtime IDs ALWAYS return uniform stone gray (no TV-static noise!).
     */
    fun simplifiedBedrockFloorColor(blockName: String?): Pair<Byte, Int> {
        if (blockName.isNullOrBlank()) return CELL_FLOOR to 0xFF6B717C.toInt()
        val n = blockName.lowercase()
        return when {
            n.contains("water") -> CELL_WATER to 0xFF2F72E5.toInt()
            n.contains("lava") || n.contains("magma") -> CELL_LAVA to 0xFFEB5B28.toInt()
            n.contains("grass") || n.contains("moss") -> CELL_FLOOR to 0xFF56AD44.toInt()
            n.contains("sand") -> CELL_FLOOR to 0xFFDFD392.toInt()
            n.contains("dirt") || n.contains("plank") || n.contains("wood") || n.contains("log") -> CELL_FLOOR to 0xFF9E7B50.toInt()
            n.contains("leaves") -> CELL_FLOOR to 0xFF3E8C30.toInt()
            n.contains("snow") -> CELL_FLOOR to 0xFFE5EEF4.toInt()
            n.contains("ice") -> CELL_FLOOR to 0xFF7CB6F5.toInt()
            n.contains("netherrack") -> CELL_FLOOR to 0xFF8C3B3B.toInt()
            else -> CELL_FLOOR to 0xFF6B717C.toInt()
        }
    }

    fun simplifiedBedrockWallColor(blockName: String?): Int {
        if (blockName.isNullOrBlank()) return 0xFFD4CFC2.toInt()
        val n = blockName.lowercase()
        return when {
            n.contains("water") -> 0xFF2F72E5.toInt()
            n.contains("lava") || n.contains("magma") -> 0xFFEB5B28.toInt()
            n.contains("leaves") -> 0xFF4C9E3E.toInt()
            n.contains("plank") || n.contains("wood") || n.contains("log") -> 0xFFC4A06B.toInt()
            else -> 0xFFD4CFC2.toInt()
        }
    }

    fun isEdibleFood(rawName: String): Boolean {
        val n = MinecraftChatFormatter.stripCodes(rawName).lowercase()
        if (n.contains("rotten") || n.contains("spider eye") || n.contains("poisonous")) return false
        return listOf(
            "bread", "steak", "cooked beef", "porkchop", "cooked chicken", "cooked mutton",
            "cooked salmon", "cooked cod", "baked potato", "golden carrot", "golden apple",
            "apple", "carrot", "cookie", "pumpkin pie", "melon slice", "sweet berries",
            "glow berries", "stew", "soup", "chorus"
        ).any { n.contains(it) }
    }

    fun inferMaxDurability(rawName: String): Int {
        val n = MinecraftChatFormatter.stripCodes(rawName).lowercase()
        return when {
            n.contains("shield") -> 336
            n.contains("bow") && !n.contains("crossbow") -> 384
            n.contains("crossbow") -> 465
            n.contains("elytra") -> 432
            n.contains("trident") -> 250
            n.contains("fishing rod") -> 64
            n.contains("shears") -> 238
            n.contains("flint") -> 64
            n.contains("netherite") -> when {
                n.contains("helmet") -> 407; n.contains("chestplate") -> 592
                n.contains("leggings") -> 555; n.contains("boots") -> 481
                else -> 2031
            }
            n.contains("diamond") -> when {
                n.contains("helmet") -> 363; n.contains("chestplate") -> 528
                n.contains("leggings") -> 495; n.contains("boots") -> 429
                else -> 1561
            }
            n.contains("iron") -> when {
                n.contains("helmet") -> 165; n.contains("chestplate") -> 240
                n.contains("leggings") -> 225; n.contains("boots") -> 195
                else -> 250
            }
            n.contains("gold") || n.contains("golden") -> when {
                n.contains("helmet") -> 77; n.contains("chestplate") -> 112
                n.contains("leggings") -> 105; n.contains("boots") -> 91
                else -> 32
            }
            n.contains("stone") -> 131
            n.contains("wood") -> 59
            else -> 0
        }
    }

    /**
     * Returns true if a Minecraft 1.21 global block state ID is air, void_air, or cave_air.
     */
    fun isAirState(stateId: Int): Boolean =
        stateId <= 0 || stateId == 12958 || stateId == 12959

    // Cohesive architectural palette for unmapped block states (no rainbow confetti!)
    private val CLEAN_JAVA_FALLBACK = intArrayOf(
        0xFF8B8F96.toInt(), // Smooth stone
        0xFF7B7F87.toInt(), // Cobble / slate
        0xFF9B968B.toInt(), // Warm limestone / sandstone
        0xFF76695A.toInt(), // Timber / soil
        0xFF6A6E76.toInt(), // Andesite / brick
        0xFFA89B82.toInt()  // Birch / sandstone trim
    )

    private val CLEAN_BEDROCK_FALLBACK = intArrayOf(
        0xFF84888F.toInt(),
        0xFF757980.toInt(),
        0xFF9C9482.toInt(),
        0xFF6D727A.toInt(),
        0xFF8D7E6A.toInt(),
        0xFF5F656D.toInt(),
        0xFFA4987F.toInt(),
        0xFF688E56.toInt()
    )

    /**
     * Maps a Minecraft 1.21 global block state ID to a clean, blocky ChatCraft-style ARGB color,
     * with classic north-slope + subtle elevation shading.
     */
    fun blockStateToMapColor(stateId: Int, y: Int, northY: Int, baseY: Int): Int {
        if (isAirState(stateId)) return 0xFF121418.toInt()
        val base = when (stateId) {
            1 -> 0xFF83868C.toInt() // Stone
            2, 3 -> 0xFFA77462.toInt() // Granite
            4, 5 -> 0xFFD4D4D8.toInt() // Diorite
            6, 7 -> 0xFF8C8F94.toInt() // Andesite
            8 -> 0xFFEAF4F8.toInt() // Snowy grass
            9 -> 0xFF5DBE4B.toInt() // Grass block
            10, 11 -> 0xFF976B47.toInt() // Dirt / coarse dirt
            12, 13 -> 0xFF7B5733.toInt() // Podzol
            14 -> 0xFF73767D.toInt() // Cobblestone
            15 -> 0xFFB89457.toInt() // Oak planks
            16 -> 0xFF7C5936.toInt() // Spruce planks
            17 -> 0xFFD4C488.toInt() // Birch planks
            18 -> 0xFFAA7B58.toInt() // Jungle planks
            19 -> 0xFFB86637.toInt() // Acacia planks
            20 -> 0xFFE5A4B4.toInt() // Cherry planks
            21 -> 0xFF4D341E.toInt() // Dark oak planks
            22 -> 0xFF8A3E36.toInt() // Mangrove planks
            23 -> 0xFFCDB556.toInt() // Bamboo planks
            in 24..84 -> 0xFF489B38.toInt() // Saplings
            85 -> 0xFF3A3D45.toInt() // Bedrock
            in 86..101 -> 0xFF2E72E8.toInt() // Water
            in 102..117 -> 0xFFF25C19.toInt() // Lava
            in 118..120 -> 0xFFE8DC9A.toInt() // Sand
            121, 122 -> 0xFFC96B35.toInt() // Red sand
            123 -> 0xFF8C8885.toInt() // Gravel
            in 124..145 -> 0xFF7C8089.toInt() // Ores
            in 146..230 -> 0xFF7A5A39.toInt() // Logs & wood
            in 231..550 -> 0xFF3E912E.toInt() // Leaves
            in 551..620 -> 0xFFDDD197.toInt() // Glass / sandstone / sponge
            in 1400..2400 -> 0xFF56B046.toInt() // Foliage / crops / wool cluster
            in 4300..4650 -> 0xFFEEF6FA.toInt() // Snow
            in 4651..4720 -> 0xFF7BB8FF.toInt() // Ice
            in 4900..5400 -> 0xFF8E3636.toInt() // Netherrack / crimson
            in 20000..23500 -> 0xFF525661.toInt() // Deepslate / tuff / copper
            else -> CLEAN_JAVA_FALLBACK[abs(stateId / 4) % CLEAN_JAVA_FALLBACK.size]
        }
        return applyBlockShade(base, y, northY, baseY)
    }

    /**
     * Maps a Bedrock block identifier (when known) or runtime ID hash to a crisp,
     * cohesive Minecraft-style ARGB map color with north-slope + elevation shading.
     */
    fun bedrockBlockToMapColor(blockName: String?, runtimeId: Int, y: Int, northY: Int, baseY: Int): Int {
        val base = if (!blockName.isNullOrBlank()) {
            val n = blockName.lowercase()
            when {
                n.contains("water") -> 0xFF2E72E8.toInt()
                n.contains("lava") || n.contains("magma") -> 0xFFF25C19.toInt()
                n.contains("grass") || n.contains("moss") || n.contains("fern") -> 0xFF5DBE4B.toInt()
                n.contains("leaves") || n.contains("foliage") || n.contains("vine") || n.contains("azalea") -> 0xFF3E912E.toInt()
                n.contains("red_sand") -> 0xFFC96B35.toInt()
                n.contains("sand") -> 0xFFE8DC9A.toInt()
                n.contains("dirt") || n.contains("podzol") || n.contains("mud") || n.contains("farmland") -> 0xFF976B47.toInt()
                n.contains("snow") -> 0xFFEEF6FA.toInt()
                n.contains("ice") -> 0xFF7BB8FF.toInt()
                n.contains("plank") || n.contains("oak") || n.contains("spruce") || n.contains("birch") ||
                    n.contains("log") || n.contains("wood") || n.contains("fence") || n.contains("door") -> 0xFFB08A52.toInt()
                n.contains("cherry") -> 0xFFE5A4B4.toInt()
                n.contains("chest") || n.contains("barrel") || n.contains("crafting") -> 0xFF9C723C.toInt()
                n.contains("gravel") -> 0xFF8C8885.toInt()
                n.contains("deepslate") || n.contains("tuff") || n.contains("basalt") || n.contains("blackstone") -> 0xFF525661.toInt()
                n.contains("obsidian") -> 0xFF2A1E3B.toInt()
                n.contains("bedrock") -> 0xFF3A3D45.toInt()
                n.contains("cobble") -> 0xFF73767D.toInt()
                n.contains("diorite") || n.contains("quartz") || n.contains("calcite") -> 0xFFD4D4D8.toInt()
                n.contains("granite") || n.contains("brick") || n.contains("terracotta") -> 0xFFA96D5A.toInt()
                n.contains("stone") || n.contains("andesite") || n.contains("concrete") -> 0xFF868A91.toInt()
                n.contains("netherrack") || n.contains("crimson") -> 0xFF8E3636.toInt()
                n.contains("warped") -> 0xFF2B7A78.toInt()
                n.contains("glass") -> 0xFFBBD8EA.toInt()
                n.contains("gold") || n.contains("glowstone") || n.contains("hay") -> 0xFFD9AE42.toInt()
                n.contains("diamond") -> 0xFF50C8D4.toInt()
                n.contains("emerald") -> 0xFF3FB866.toInt()
                n.contains("iron") -> 0xFFC5C7CB.toInt()
                n.contains("copper") -> 0xFFC4744F.toInt()
                n.contains("wool") || n.contains("carpet") -> 0xFFCBC6B8.toInt()
                else -> CLEAN_BEDROCK_FALLBACK[abs(runtimeId) % CLEAN_BEDROCK_FALLBACK.size]
            }
        } else {
            CLEAN_BEDROCK_FALLBACK[abs(runtimeId * 2654435761L.toInt()) % CLEAN_BEDROCK_FALLBACK.size]
        }
        return applyBlockShade(base, y, northY, baseY)
    }

    private fun applyBlockShade(base: Int, y: Int, northY: Int, baseY: Int): Int {
        val slopeShade = when {
            y > northY -> 1.12f
            y < northY -> 0.88f
            else -> 1.0f
        }
        val elevShade = 1.0f + ((y - baseY).coerceIn(-12, 12) * 0.007f)
        val factor = slopeShade * elevShade
        val r = (((base shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((base shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((base and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Classifies any Java or Bedrock item name (including custom-named items) into
     * a crisp procedural pixel-art icon category + authentic material palette.
     */
    fun classifyItem(rawName: String, rawMaterial: String = ""): ItemVisualSpec {
        val nameClean = sanitizeUiText(MinecraftChatFormatter.stripCodes(rawName)).lowercase()
        val matClean = rawMaterial.lowercase().removePrefix("minecraft:").replace('_', ' ')
        val n = if (matClean.isNotBlank() && !matClean.startsWith("item #")) "$matClean $nameClean" else nameClean
        val (primary, secondary) = materialPalette(n)
        val kind = when {
            n.contains("barrier") -> ItemVisualKind.BARRIER
            n.contains("glass pane") || n.contains("stained glass pane") || matClean.contains("glass pane") -> ItemVisualKind.GLASS_PANE
            n.contains("arrow") && !n.contains("spectral") -> ItemVisualKind.ARROW
            n.contains("spectral arrow") -> ItemVisualKind.ARROW
            n.contains("sword") || n.contains("blade") || n.contains("katana") || n.contains("dagger") -> ItemVisualKind.SWORD
            n.contains("pickaxe") || n.contains("pick") -> ItemVisualKind.PICKAXE
            n.contains("axe") && !n.contains("pickaxe") -> ItemVisualKind.AXE
            n.contains("shovel") || n.contains("spade") -> ItemVisualKind.SHOVEL
            n.contains("hoe") -> ItemVisualKind.HOE
            n.contains("bow") -> ItemVisualKind.BOW
            n.contains("helmet") || n.contains("cap") || n.contains("skull") || n.contains("head") -> ItemVisualKind.HELMET
            n.contains("chestplate") || n.contains("tunic") || n.contains("elytra") -> ItemVisualKind.CHESTPLATE
            n.contains("leggings") || n.contains("pants") -> ItemVisualKind.LEGGINGS
            n.contains("boots") -> ItemVisualKind.BOOTS
            n.contains("shield") -> ItemVisualKind.SHIELD
            n.contains("totem") -> ItemVisualKind.TOTEM
            n.contains("apple") -> ItemVisualKind.APPLE
            n.contains("bread") || n.contains("wheat") || n.contains("beef") || n.contains("steak") || n.contains("pork") ||
                n.contains("chicken") || n.contains("mutton") || n.contains("salmon") || n.contains("cod") ||
                n.contains("carrot") || n.contains("potato") || n.contains("cookie") || n.contains("cake") ||
                n.contains("pie") || n.contains("berry") || n.contains("stew") || n.contains("soup") ||
                n.contains("chorus") || n.contains("melon") -> ItemVisualKind.FOOD
            n.contains("potion") || n.contains("bottle") -> ItemVisualKind.POTION
            n.contains("ender pearl") || n.contains("pearl") || n.contains("ender eye") || n.contains("eye of ender") || n.contains("egg") -> ItemVisualKind.PEARL
            n.contains("ingot") || n.contains("scrap") || n.contains("brick") || n.contains("nugget") -> ItemVisualKind.INGOT
            n.contains("diamond") || n.contains("emerald") || n.contains("lapis") || n.contains("quartz") ||
                n.contains("amethyst") || n.contains("coal") || n.contains("redstone") || n.contains("shard") ||
                n.contains("dye") || n.contains("nether star") -> ItemVisualKind.GEM
            n.contains("book") || n.contains("paper") || n.contains("map") || n.contains("scroll") || n.contains("sign") || n.contains("banner") -> ItemVisualKind.BOOK
            n.contains("chest") || n.contains("shulker") || n.contains("barrel") || n.contains("crate") || n.contains("spawner") || n.contains("hopper") || n.contains("anvil") -> ItemVisualKind.CHEST
            n.contains("torch") || n.contains("lantern") || n.contains("rod") || n.contains("candle") -> ItemVisualKind.TORCH
            n.contains("bucket") -> ItemVisualKind.BUCKET
            n.contains("compass") || n.contains("clock") || n.contains("star") || n.contains("beacon") -> ItemVisualKind.COMPASS
            n.contains("lime") || n.contains("green") || n.contains("red") ||
                n.contains("stone") || n.contains("dirt") || n.contains("grass") || n.contains("sand") ||
                n.contains("plank") || n.contains("log") || n.contains("wood") || n.contains("glass") ||
                n.contains("wool") || n.contains("concrete") || n.contains("terracotta") || n.contains("obsidian") ||
                n.contains("bedrock") || n.contains("gravel") || n.contains("ore") || n.contains("block") ||
                n.contains("netherrack") || n.contains("leaves") || n.contains("deepslate") ||
                n.contains("pane") || n.contains("brick") || n.contains("snow") || n.contains("ice") -> ItemVisualKind.BLOCK
            else -> ItemVisualKind.GENERIC
        }
        val finalPrimary = when {
            kind == ItemVisualKind.TOTEM -> 0xE8B93D
            kind == ItemVisualKind.APPLE && !n.contains("gold") -> 0xD93829
            n.contains("barrier") -> 0xD93829
            n.contains("lime") -> 0x6BE038
            n.contains("green") && (n.contains("glass") || n.contains("wool") || n.contains("dye") || n.contains("concrete")) -> 0x3CA832
            n.contains("red") && (n.contains("glass") || n.contains("wool") || n.contains("dye") || n.contains("concrete")) -> 0xDE362C
            kind == ItemVisualKind.PEARL -> if (n.contains("eye")) 0x5CC864 else 0x268C7D
            kind == ItemVisualKind.POTION -> when {
                n.contains("heal") || n.contains("regen") -> 0xE0569C
                n.contains("fire") -> 0xF08A2E
                n.contains("speed") || n.contains("swift") -> 0x72B8E8
                n.contains("strength") -> 0x9E2A2B
                n.contains("night") -> 0x3D49B8
                else -> 0x8F5AD6
            }
            kind == ItemVisualKind.CHEST -> when {
                n.contains("ender") -> 0x253E42
                n.contains("shulker") -> 0x9867A3
                else -> 0xA6783C
            }
            kind == ItemVisualKind.TORCH -> 0xF5B335
            kind == ItemVisualKind.BOOK -> if (n.contains("enchant")) 0x9A5CC6 else 0x8C5633
            kind == ItemVisualKind.COMPASS -> 0xC84320
            else -> primary
        }
        val finalSecondary = when {
            kind == ItemVisualKind.TOTEM -> 0x3EA656
            kind == ItemVisualKind.CHEST && n.contains("ender") -> 0x4FE0CE
            kind == ItemVisualKind.BUCKET && n.contains("water") -> 0x3078EB
            kind == ItemVisualKind.BUCKET && n.contains("lava") -> 0xF25C19
            kind == ItemVisualKind.BLOCK && n.contains("grass") -> 0x5DBE4B
            n.contains("lime") -> 0x8CF25A
            n.contains("green") && (n.contains("glass") || n.contains("wool") || n.contains("concrete")) -> 0x5ED94C
            n.contains("red") && (n.contains("glass") || n.contains("wool") || n.contains("concrete")) -> 0xF2685E
            else -> secondary
        }
        return ItemVisualSpec(kind, finalPrimary, finalSecondary)
    }

    private fun materialPalette(n: String): Pair<Int, Int> = when {
        n.contains("netherite") -> 0x4E474C to 0x857880
        n.contains("diamond") -> 0x4CE0D2 to 0x299E96
        n.contains("gold") || n.contains("golden") -> 0xF4C430 to 0xB88718
        n.contains("emerald") -> 0x3BD66B to 0x1D8C42
        n.contains("iron") || n.contains("chain") || n.contains("anvil") -> 0xC8CCD0 to 0x858A91
        n.contains("leather") || n.contains("wood") || n.contains("oak") || n.contains("spruce") ||
            n.contains("plank") || n.contains("log") || n.contains("dirt") -> 0x9E6F43 to 0x6A4829
        n.contains("lapis") -> 0x2E5CB8 to 0x1C3B7A
        n.contains("redstone") -> 0xC82E25 to 0x821812
        n.contains("obsidian") || n.contains("portal") -> 0x34204A to 0x633B8F
        n.contains("grass") -> 0x8A6340 to 0x5DBE4B
        n.contains("sand") -> 0xE6D896 to 0xC2B26B
        n.contains("water") -> 0x347AEB to 0x1F4FB0
        n.contains("lava") -> 0xF25C19 to 0xF2B138
        n.contains("glass") || n.contains("pane") -> 0xB8DCEB to 0xE6F5FA
        n.contains("snow") -> 0xEEF5F8 to 0xC4D6E0
        n.contains("ice") -> 0x7AB8FF to 0xB8DAFF
        n.contains("netherrack") || n.contains("crimson") -> 0x8C3232 to 0x5E1E1E
        n.contains("red") -> 0xC84320 to 0x8A2812
        n.contains("green") || n.contains("lime") -> 0x52B848 to 0x337A2D
        n.contains("blue") || n.contains("cyan") || n.contains("aqua") -> 0x3E82C8 to 0x225180
        n.contains("purple") || n.contains("magenta") || n.contains("amethyst") -> 0x9A5CC6 to 0x64358A
        n.contains("yellow") -> 0xE5C13A to 0xA8881E
        n.contains("stone") || n.contains("cobble") || n.contains("gravel") || n.contains("deepslate") -> 0x868A91 to 0x5C6066
        n.contains("white") || n.contains("quartz") || n.contains("diorite") || n.contains("bone") -> 0xDCDCD8 to 0xABA9A2
        else -> 0xA89B84 to 0x6E6454
    }

    /**
     * Returns a clean human-readable item name for Minecraft 1.21.11 item IDs,
     * preferring custom/renamed component names when present.
     */
    fun resolveItemName(itemId: Int, customName: String?): String {
        if (!customName.isNullOrBlank()) return customName.trim()
        val mat = resolveMaterialId(itemId)
        if (mat.isNotBlank()) {
            return mat.split('_').joinToString(" ") { w ->
                w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }
        return COMMON_ITEMS[itemId] ?: "Item #$itemId"
    }

    /**
     * Short 3-5 char badge for compact fallback labels.
     */
    fun shortLabel(name: String): String {
        val clean = MinecraftChatFormatter.stripCodes(name).trim()
        if (clean.startsWith("Item #")) return clean.removePrefix("Item ")
        val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            words.size >= 2 -> "${words[0].take(2)}${words[1].take(2)}"
            clean.length <= 4 -> clean
            else -> clean.take(4)
        }
    }

    // Core Minecraft 1.21 item registry IDs for instant human-readable labels
    private val COMMON_ITEMS: Map<Int, String> = mapOf(
        1 to "Stone",
        2 to "Granite",
        4 to "Diorite",
        6 to "Andesite",
        8 to "Deepslate",
        9 to "Cobbled Deepslate",
        15 to "Grass Block",
        16 to "Dirt",
        17 to "Coarse Dirt",
        22 to "Cobblestone",
        23 to "Oak Planks",
        24 to "Spruce Planks",
        25 to "Birch Planks",
        26 to "Jungle Planks",
        27 to "Acacia Planks",
        28 to "Cherry Planks",
        29 to "Dark Oak Planks",
        33 to "Bedrock",
        44 to "Sand",
        46 to "Red Sand",
        48 to "Gravel",
        49 to "Coal Ore",
        51 to "Iron Ore",
        53 to "Copper Ore",
        55 to "Gold Ore",
        57 to "Redstone Ore",
        59 to "Emerald Ore",
        61 to "Lapis Ore",
        63 to "Diamond Ore",
        67 to "Raw Iron",
        69 to "Raw Gold",
        112 to "Oak Log",
        113 to "Spruce Log",
        114 to "Birch Log",
        157 to "Glass",
        180 to "White Wool",
        195 to "Red Wool",
        252 to "Torch",
        254 to "Chest",
        255 to "Crafting Table",
        257 to "Furnace",
        267 to "Obsidian",
        310 to "Netherrack",
        313 to "Glowstone",
        332 to "Ender Chest",
        347 to "Beacon",
        367 to "Shulker Box",
        389 to "Terracotta",
        742 to "Iron Shovel",
        743 to "Iron Pickaxe",
        744 to "Iron Axe",
        745 to "Iron Hoe",
        747 to "Diamond Shovel",
        748 to "Diamond Pickaxe",
        749 to "Diamond Axe",
        750 to "Diamond Hoe",
        752 to "Netherite Shovel",
        753 to "Netherite Pickaxe",
        754 to "Netherite Axe",
        755 to "Netherite Hoe",
        756 to "Flint & Steel",
        757 to "Apple",
        758 to "Bow",
        759 to "Arrow",
        760 to "Coal",
        761 to "Charcoal",
        762 to "Diamond",
        763 to "Emerald",
        764 to "Lapis Lazuli",
        765 to "Quartz",
        767 to "Raw Iron",
        768 to "Iron Ingot",
        770 to "Copper Ingot",
        772 to "Gold Ingot",
        773 to "Netherite Ingot",
        774 to "Netherite Scrap",
        775 to "Wooden Sword",
        780 to "Stone Sword",
        785 to "Golden Sword",
        790 to "Iron Sword",
        795 to "Diamond Sword",
        800 to "Netherite Sword",
        805 to "Stick",
        806 to "Bowl",
        808 to "String",
        809 to "Feather",
        810 to "Gunpowder",
        811 to "Wheat Seeds",
        812 to "Wheat",
        813 to "Bread",
        814 to "Leather Helmet",
        815 to "Leather Chestplate",
        816 to "Leather Leggings",
        817 to "Leather Boots",
        822 to "Iron Helmet",
        823 to "Iron Chestplate",
        824 to "Iron Leggings",
        825 to "Iron Boots",
        826 to "Diamond Helmet",
        827 to "Diamond Chestplate",
        828 to "Diamond Leggings",
        829 to "Diamond Boots",
        834 to "Netherite Helmet",
        835 to "Netherite Chestplate",
        836 to "Netherite Leggings",
        837 to "Netherite Boots",
        843 to "Golden Apple",
        844 to "Enchanted Golden Apple",
        851 to "Bucket",
        852 to "Water Bucket",
        853 to "Lava Bucket",
        855 to "Compass",
        856 to "Clock",
        859 to "Ender Pearl",
        860 to "Blaze Rod",
        864 to "Gold Nugget",
        866 to "Potion",
        871 to "Ender Eye",
        882 to "Cooked Porkchop",
        884 to "Cooked Beef",
        886 to "Cooked Chicken",
        887 to "Rotten Flesh",
        894 to "Carrot",
        895 to "Potato",
        896 to "Baked Potato",
        900 to "Golden Carrot",
        916 to "Firework Rocket",
        919 to "Enchanted Book",
        925 to "Cooked Salmon",
        941 to "Elytra",
        960 to "Name Tag",
        962 to "Saddle",
        1041 to "Shield",
        1043 to "Totem of Undying",
        1045 to "Splash Potion",
        1049 to "Chorus Fruit",
        1055 to "Trident",
        1060 to "Crossbow",
        1075 to "Mace"
    )
}
