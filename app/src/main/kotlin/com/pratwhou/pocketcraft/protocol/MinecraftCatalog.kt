package com.pratwhou.pocketcraft.protocol

import kotlin.math.abs

/**
 * Ultra-lightweight Minecraft 1.21 item name & block-state map color lookup.
 * Uses zero bitmaps or heavy assets so VeltLauncher stays under minimal RAM/CPU.
 */
object MinecraftCatalog {

    /**
     * Maps a Minecraft 1.21 global block state ID to an ARGB Minecraft-style map color,
     * with subtle Y-level elevation shading (brighter higher up, darker lower down).
     */
    fun blockStateToMapColor(stateId: Int, y: Int, baseY: Int): Int {
        if (stateId == 0) return 0xFF16181D.toInt() // Air / void
        val base = when (stateId) {
            // Stone, Granite, Diorite, Andesite
            in 1..8 -> 0xFF7D7D7D.toInt()
            // Grass block (snowy / normal)
            9, 10 -> 0xFF6BB24C.toInt()
            // Dirt, Coarse dirt, Podzol
            11, 12, 13, 14 -> 0xFF8C6442.toInt()
            // Cobblestone
            15 -> 0xFF6E6E6E.toInt()
            // Planks (Oak, Spruce, Birch, Jungle, Acacia, Dark Oak, Mangrove, Cherry, Bamboo)
            in 16..26 -> 0xFFA48350.toInt()
            // Saplings
            in 27..46 -> 0xFF4F8E35.toInt()
            // Bedrock
            47 -> 0xFF333333.toInt()
            // Water (levels 0..15)
            in 48..63 -> 0xFF396FD8.toInt()
            // Lava (levels 0..15)
            in 64..79 -> 0xFFE65C19.toInt()
            // Sand / Red Sand
            80, 81 -> 0xFFDCD29B.toInt()
            // Gravel
            82 -> 0xFF85817E.toInt()
            // Ores (Gold, Iron, Coal, Nether Gold)
            in 83..92 -> 0xFF757575.toInt()
            // Logs & Wood
            in 93..180 -> 0xFF6B5133.toInt()
            // Leaves (all tree types)
            in 181..420 -> 0xFF3F7E29.toInt()
            // Glass / Lapis / Sandstone
            in 421..460 -> 0xFFCFC68E.toInt()
            // Tall grass, ferns, flowers, crops
            in 1400..1900 -> 0xFF5FA542.toInt()
            // Snow layer & snow block
            in 4300..4450 -> 0xFFEAF2F5.toInt()
            // Ice / Packed Ice / Blue Ice
            in 4451..4470 -> 0xFF8BB7F6.toInt()
            // Netherrack / Soul Sand / Basalt
            in 4700..4800 -> 0xFF6E2B2B.toInt()
            // Deepslate / Tuff
            in 20000..22500 -> 0xFF4C4E54.toInt()
            else -> {
                // Deterministic muted Minecraft-palette color for any other block state
                // so different materials remain visually distinguishable on the map.
                val palette = intArrayOf(
                    0xFF7D7D7D.toInt(), // Stone
                    0xFF6BB24C.toInt(), // Grass
                    0xFF9C7B4E.toInt(), // Wood
                    0xFF5A8F3E.toInt(), // Foliage
                    0xFF8B6746.toInt(), // Earth
                    0xFF6A6F78.toInt(), // Slate
                    0xFFC8BE8C.toInt(), // Sandstone
                    0xFF8F5943.toInt()  // Brick/Terracotta
                )
                palette[abs(stateId / 4) % palette.size]
            }
        }

        // Subtle Minecraft map elevation shading based on height relative to player
        val dy = (y - baseY).coerceIn(-12, 12)
        val factor = 1.0f + (dy * 0.018f)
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
