package com.pratwhou.pocketcraft.protocol

import kotlin.math.abs

/**
 * Ultra-lightweight Minecraft 1.21 item name & block-state map color lookup.
 * Uses zero bitmaps or heavy assets so VeltLauncher stays under minimal RAM/CPU.
 */
object MinecraftCatalog {

    /**
     * Returns true if a Minecraft 1.21 global block state ID is air, void_air, or cave_air.
     */
    fun isAirState(stateId: Int): Boolean =
        stateId == 0 || stateId == 12958 || stateId == 12959

    /**
     * Maps a Minecraft 1.21 global block state ID to a vivid Minecraft-style ARGB map color,
     * with topographic north-slope shading + subtle elevation shading (like in-game Minecraft maps).
     */
    fun blockStateToMapColor(stateId: Int, y: Int, northY: Int, baseY: Int): Int {
        if (isAirState(stateId)) return 0xFF12141A.toInt() // Air / void
        val base = when (stateId) {
            // Stone, Granite, Diorite, Andesite
            1 -> 0xFF83868C.toInt()
            2, 3 -> 0xFFA77462.toInt() // Granite
            4, 5 -> 0xFFD4D4D8.toInt() // Diorite
            6, 7 -> 0xFF8C8F94.toInt() // Andesite
            // Grass block (snowy=true is 8, normal lush green is 9)
            8 -> 0xFFEAF4F8.toInt()
            9 -> 0xFF5DBE4B.toInt()
            // Dirt, Coarse dirt, Podzol
            10, 11 -> 0xFF976B47.toInt()
            12, 13 -> 0xFF7B5733.toInt()
            // Cobblestone
            14 -> 0xFF73767D.toInt()
            // Planks (Oak, Spruce, Birch, Jungle, Acacia, Cherry, Dark Oak, Mangrove, Bamboo)
            15 -> 0xFFB89457.toInt()
            16 -> 0xFF7C5936.toInt()
            17 -> 0xFFD4C488.toInt()
            18 -> 0xFFAA7B58.toInt()
            19 -> 0xFFB86637.toInt()
            20 -> 0xFFE5A4B4.toInt() // Cherry planks
            21 -> 0xFF4D341E.toInt()
            22 -> 0xFF8A3E36.toInt() // Mangrove
            23 -> 0xFFCDB556.toInt() // Bamboo
            // Saplings
            in 24..84 -> 0xFF489B38.toInt()
            // Bedrock
            85 -> 0xFF3A3D45.toInt()
            // Water (levels 0..15) — vivid Minecraft ocean blue
            in 86..101 -> 0xFF2E72E8.toInt()
            // Lava (levels 0..15) — glowing magma orange
            in 102..117 -> 0xFFF25C19.toInt()
            // Sand / Suspicious Sand / Red Sand
            in 118..120 -> 0xFFE8DC9A.toInt()
            121, 122 -> 0xFFC96B35.toInt()
            // Gravel
            123 -> 0xFF8C8885.toInt()
            // Ores (Gold, Iron, Coal, Nether Gold)
            in 124..145 -> 0xFF7C8089.toInt()
            // Logs & Wood
            in 146..230 -> 0xFF7A5A39.toInt()
            // Leaves (vibrant forest & cherry foliage)
            in 231..550 -> 0xFF3E912E.toInt()
            // Sponge, Glass, Lapis, Sandstone
            in 551..620 -> 0xFFDDD197.toInt()
            // Flowers, Tall grass, Crops, Wool, Terracotta
            in 1400..2400 -> 0xFF56B046.toInt()
            // Snow layer & snow block
            in 4300..4650 -> 0xFFEEF6FA.toInt()
            // Ice / Packed Ice / Blue Ice
            in 4651..4720 -> 0xFF7BB8FF.toInt()
            // Netherrack / Soul Sand / Basalt / Crimson / Warped
            in 4900..5400 -> 0xFF8E3636.toInt()
            // Deepslate / Tuff / Copper
            in 20000..23500 -> 0xFF525661.toInt()
            else -> {
                // Vivid, cohesive Minecraft terrain palette for any other block state
                val palette = intArrayOf(
                    0xFF5DBE4B.toInt(), // Lush Grass
                    0xFF83868C.toInt(), // Stone
                    0xFFB89457.toInt(), // Oak Wood
                    0xFF3E912E.toInt(), // Forest Leaves
                    0xFF976B47.toInt(), // Rich Dirt
                    0xFF3A7BE0.toInt(), // Water / Lapis
                    0xFFE5D793.toInt(), // Sand / Sandstone
                    0xFFB35D43.toInt(), // Terracotta / Brick
                    0xFF6B7280.toInt(), // Cobble / Slate
                    0xFFD89A3C.toInt()  // Gold / Hay / Acacia
                )
                palette[abs(stateId / 3) % palette.size]
            }
        }

        // Classic Minecraft map shading: brighter when higher than north neighbor, darker in valleys
        val slopeShade = when {
            y > northY -> 1.13f
            y < northY -> 0.87f
            else -> 1.0f
        }
        val elevShade = 1.0f + ((y - baseY).coerceIn(-16, 16) * 0.008f)
        val factor = slopeShade * elevShade
        val r = (((base shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((base shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((base and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Returns a clean human-readable item name for Minecraft 1.21 item IDs,
     * preferring custom/renamed component names when present.
     */
    fun resolveItemName(itemId: Int, customName: String?): String {
        if (!customName.isNullOrBlank()) return customName.trim()
        return COMMON_ITEMS[itemId] ?: "Item #$itemId"
    }

    /**
     * Short 3-5 char badge for compact inventory grid cells.
     */
    fun shortLabel(name: String): String {
        val clean = name.replace(Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE), "").trim()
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
        252 to "Torch",
        254 to "Chest",
        255 to "Crafting Table",
        257 to "Furnace",
        267 to "Obsidian",
        310 to "Netherrack",
        313 to "Glowstone",
        332 to "Ender Chest",
        367 to "Shulker Box",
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
        859 to "Ender Pearl",
        860 to "Blaze Rod",
        864 to "Gold Nugget",
        866 to "Potion",
        871 to "Ender Eye",
        884 to "Cooked Beef",
        886 to "Cooked Chicken",
        887 to "Rotten Flesh",
        894 to "Carrot",
        895 to "Potato",
        896 to "Baked Potato",
        900 to "Golden Carrot",
        916 to "Firework Rocket",
        919 to "Enchanted Book",
        941 to "Elytra",
        1041 to "Shield",
        1043 to "Totem of Undying",
        1060 to "Crossbow"
    )
}
