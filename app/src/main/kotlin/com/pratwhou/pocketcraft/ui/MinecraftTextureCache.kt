package com.pratwhou.pocketcraft.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pratwhou.pocketcraft.protocol.MinecraftCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Fetches and caches real in-game Minecraft 1.21.11 3D inventory renders (blocks as true isometric cubes,
 * translucent stained glass panes, chests, spawners, items) from mc.nerothe.com plus custom Mojang
 * player-head faces (8x8 face + 8x8 hat layer) from textures.minecraft.net, with fallback to mcasset.cloud.
 * Stored in cacheDir/mc_icons_v2 so old flat textures never linger.
 */
object MinecraftTextureCache {
    private const val NEROTHE_BASE = "https://mc.nerothe.com/img/1.21.11"
    private const val MCASSET_BASE = "https://assets.mcasset.cloud/1.21.4/assets/minecraft/textures"
    private const val MISS_TTL_MS = 12L * 60L * 60L * 1000L

    private val memoryCache = LruCache<String, ImageBitmap>(768)
    private val inFlight = ConcurrentHashMap<String, Boolean>()
    private val missTimestamps = ConcurrentHashMap<String, Long>()
    private val semaphore = Semaphore(10)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()
    }

    private fun cacheDir(context: Context): File =
        File(context.cacheDir, "mc_icons_v2").apply { mkdirs() }

    private fun customDir(context: Context): File =
        File(context.filesDir, "custom_textures")

    private val BEDROCK_ALIASES = mapOf(
        "stained_glass_pane" to "white_stained_glass_pane",
        "stained_glass" to "white_stained_glass",
        "wool" to "white_wool",
        "concrete" to "white_concrete",
        "concrete_powder" to "white_concrete_powder",
        "stained_hardened_clay" to "white_terracotta",
        "hardened_clay" to "terracotta",
        "planks" to "oak_planks",
        "log" to "oak_log",
        "log2" to "acacia_log",
        "wood" to "oak_wood",
        "leaves" to "oak_leaves",
        "leaves2" to "acacia_leaves",
        "sapling" to "oak_sapling",
        "stone_slab" to "smooth_stone_slab",
        "wooden_slab" to "oak_slab",
        "tallgrass" to "short_grass",
        "double_plant" to "sunflower",
        "skull" to "player_head",
        "lit_furnace" to "furnace",
        "monster_spawner" to "spawner",
        "mob_spawner" to "spawner",
        "grass" to "grass_block",
        "reeds" to "sugar_cane",
        "dye" to "ink_sac",
        "spawn_egg" to "pig_spawn_egg",
        "bed" to "red_bed",
        "banner" to "white_banner",
        "carpet" to "white_carpet",
        "shulker_box" to "shulker_box",
        "undyed_shulker_box" to "shulker_box",
        "enchanted_golden_apple" to "enchanted_golden_apple",
        "appleenchanted" to "enchanted_golden_apple",
        "beef" to "beef",
        "cooked_beef" to "cooked_beef",
        "steak" to "cooked_beef",
        "porkchop" to "porkchop",
        "cooked_porkchop" to "cooked_porkchop",
        "fish" to "cod",
        "cooked_fish" to "cooked_cod",
        "melon" to "melon_slice",
        "speckled_melon" to "glistering_melon_slice",
        "netherstar" to "nether_star",
        "fireworks" to "firework_rocket",
        "boat" to "oak_boat",
        "sign" to "oak_sign",
        "wooden_door" to "oak_door",
        "trapdoor" to "oak_trapdoor",
        "fence" to "oak_fence",
        "fence_gate" to "oak_fence_gate",
        "wooden_sword" to "wooden_sword",
        "gold_sword" to "golden_sword",
        "gold_pickaxe" to "golden_pickaxe",
        "gold_axe" to "golden_axe",
        "gold_shovel" to "golden_shovel",
        "gold_hoe" to "golden_hoe",
        "gold_helmet" to "golden_helmet",
        "gold_chestplate" to "golden_chestplate",
        "gold_leggings" to "golden_leggings",
        "gold_boots" to "golden_boots",
        "golden_apple" to "golden_apple",
        "totem" to "totem_of_undying",
        "ender_eye" to "ender_eye",
        "eye_of_ender" to "ender_eye",
        "flint_and_steel" to "flint_and_steel"
    )

    fun normalizeMaterialId(rawMaterial: String, rawName: String): String {
        val cleaned = if (rawMaterial.isNotBlank() && !rawMaterial.startsWith("Item #")) {
            rawMaterial
        } else {
            val stripped = MinecraftCatalog.sanitizeUiText(rawName)
            if (stripped.startsWith("Item #")) "" else stripped
        }
        val slug = cleaned
            .trim()
            .lowercase()
            .removePrefix("minecraft:")
            .replace("&", "and")
            .replace(Regex("[^a-z0-9_ ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
        return BEDROCK_ALIASES[slug] ?: slug
    }

    private fun candidateUrls(id: String): List<String> {
        if (id.isBlank()) return emptyList()
        val list = LinkedHashSet<String>()
        // 1. Primary: real pre-rendered Minecraft 1.21.11 3D inventory icons (3D blocks, translucent panes, chests, heads)
        list.add("$NEROTHE_BASE/minecraft_$id.png")
        // 2. Fallback: raw 1.21.4 item/block PNGs from mcasset.cloud
        when (id) {
            "compass" -> list.add("$MCASSET_BASE/item/compass_16.png")
            "recovery_compass" -> list.add("$MCASSET_BASE/item/recovery_compass_16.png")
            "clock" -> list.add("$MCASSET_BASE/item/clock_00.png")
            "grass_block" -> list.add("$MCASSET_BASE/block/grass_block_side.png")
            "crafting_table" -> list.add("$MCASSET_BASE/block/crafting_table_front.png")
            "furnace", "blast_furnace", "smoker" -> list.add("$MCASSET_BASE/block/${id}_front.png")
            "barrel" -> list.add("$MCASSET_BASE/block/barrel_side.png")
        }
        list.add("$MCASSET_BASE/item/$id.png")
        list.add("$MCASSET_BASE/block/$id.png")
        if (id.endsWith("_pane")) {
            list.add("$MCASSET_BASE/block/${id.removeSuffix("_pane")}.png")
        }
        list.add("$MCASSET_BASE/block/${id}_front.png")
        list.add("$MCASSET_BASE/block/${id}_side.png")
        return list.toList()
    }

    private fun decodeSquareFrame(file: File): ImageBitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val square = if (raw.height > raw.width && raw.width > 0) {
                val cropped = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.width)
                if (cropped != raw) raw.recycle()
                cropped
            } else {
                raw
            }
            square.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    private fun hashKey(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun peekMemory(key: String): ImageBitmap? {
        if (key.isBlank()) return null
        return memoryCache.get(key)
    }

    suspend fun loadHeadTexture(context: Context, rawUrl: String): ImageBitmap? {
        val safeUrl = rawUrl.trim().replaceFirst("http://", "https://")
        if (!safeUrl.startsWith("https://")) return null
        val memKey = "head_${hashKey(safeUrl)}"
        memoryCache.get(memKey)?.let { return it }

        val now = System.currentTimeMillis()
        val lastMiss = missTimestamps[memKey]
        if (lastMiss != null && now - lastMiss < MISS_TTL_MS) return null

        val appCtx = context.applicationContext
        return withContext(Dispatchers.IO) {
            memoryCache.get(memKey)?.let { return@withContext it }
            val cachedFile = File(cacheDir(appCtx), "$memKey.png")
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                decodeSquareFrame(cachedFile)?.let {
                    memoryCache.put(memKey, it)
                    return@withContext it
                }
            }
            if (inFlight.putIfAbsent(memKey, true) != null) return@withContext null
            try {
                semaphore.withPermit {
                    memoryCache.get(memKey)?.let { return@withPermit it }
                    val req = Request.Builder()
                        .url(safeUrl)
                        .header("User-Agent", "VeltLauncher-Android")
                        .get()
                        .build()
                    val skinBytes = try {
                        http.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) null else resp.body?.bytes()
                        }
                    } catch (_: Throwable) {
                        return@withPermit null
                    }
                    if (skinBytes == null || skinBytes.size < 64) {
                        missTimestamps[memKey] = System.currentTimeMillis()
                        return@withPermit null
                    }
                    val opts = BitmapFactory.Options().apply { inScaled = false }
                    val skin = BitmapFactory.decodeByteArray(skinBytes, 0, skinBytes.size, opts)
                        ?: return@withPermit null
                    // Composite 8x8 face (8,8..16,16) + 8x8 hat layer (40,8..48,16) into a crisp 32x32 pixel-art head
                    val scale = (skin.width / 64).coerceAtLeast(1)
                    val out = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    val paint = Paint().apply {
                        isFilterBitmap = false
                        isAntiAlias = false
                    }
                    // Subtle 1px dark rim for crisp Minecraft head readability
                    val rimPaint = Paint().apply { color = 0xCC1A1A1A.toInt() }
                    canvas.drawRect(0f, 0f, 32f, 32f, rimPaint)
                    val faceSrc = Rect(8 * scale, 8 * scale, 16 * scale, 16 * scale)
                    val faceDst = Rect(2, 2, 30, 30)
                    canvas.drawBitmap(skin, faceSrc, faceDst, paint)
                    if (skin.width >= 48 * scale && skin.height >= 16 * scale) {
                        val hatSrc = Rect(40 * scale, 8 * scale, 48 * scale, 16 * scale)
                        val hatDst = Rect(1, 1, 31, 31)
                        canvas.drawBitmap(skin, hatSrc, hatDst, paint)
                    }
                    skin.recycle()
                    runCatching {
                        val tmp = File(cacheDir(appCtx), "$memKey.tmp")
                        FileOutputStream(tmp).use { fos -> out.compress(Bitmap.CompressFormat.PNG, 100, fos) }
                        tmp.renameTo(cachedFile)
                    }
                    val img = out.asImageBitmap()
                    memoryCache.put(memKey, img)
                    img
                }
            } finally {
                inFlight.remove(memKey)
            }
        }
    }

    suspend fun load(context: Context, id: String): ImageBitmap? {
        if (id.isBlank()) return null
        memoryCache.get(id)?.let { return it }

        val now = System.currentTimeMillis()
        val lastMiss = missTimestamps[id]
        if (lastMiss != null && now - lastMiss < MISS_TTL_MS) return null

        val appCtx = context.applicationContext
        return withContext(Dispatchers.IO) {
            memoryCache.get(id)?.let { return@withContext it }

            val customFile = File(customDir(appCtx), "$id.png")
            if (customFile.exists() && customFile.length() > 0L) {
                decodeSquareFrame(customFile)?.let {
                    memoryCache.put(id, it)
                    return@withContext it
                }
            }

            val cachedFile = File(cacheDir(appCtx), "$id.png")
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                decodeSquareFrame(cachedFile)?.let {
                    memoryCache.put(id, it)
                    return@withContext it
                }
            }

            val missFile = File(cacheDir(appCtx), "$id.miss")
            if (missFile.exists() && now - missFile.lastModified() < MISS_TTL_MS) {
                missTimestamps[id] = missFile.lastModified()
                return@withContext null
            }

            if (inFlight.putIfAbsent(id, true) != null) return@withContext null
            try {
                semaphore.withPermit {
                    memoryCache.get(id)?.let { return@withPermit it }
                    for (url in candidateUrls(id)) {
                        val req = Request.Builder()
                            .url(url)
                            .header("User-Agent", "VeltLauncher-Android")
                            .get()
                            .build()
                        val bytes = try {
                            http.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) null
                                else {
                                    val b = resp.body?.bytes()
                                    if (b != null && b.size in 32..262_144) b else null
                                }
                            }
                        } catch (_: Throwable) {
                            return@withPermit null
                        }
                        if (bytes != null) {
                            val tmp = File(cacheDir(appCtx), "$id.tmp")
                            tmp.writeBytes(bytes)
                            tmp.renameTo(cachedFile)
                            runCatching { missFile.delete() }
                            val decoded = decodeSquareFrame(cachedFile)
                            if (decoded != null) {
                                memoryCache.put(id, decoded)
                                return@withPermit decoded
                            }
                        }
                    }
                    missTimestamps[id] = System.currentTimeMillis()
                    runCatching { missFile.writeText("") }
                    null
                }
            } finally {
                inFlight.remove(id)
            }
        }
    }
}

@Composable
fun rememberMinecraftTexture(
    name: String,
    material: String,
    headTextureUrl: String = ""
): ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val id = remember(name, material) { MinecraftTextureCache.normalizeMaterialId(material, name) }
    val lookupKey = remember(id, headTextureUrl) {
        if (headTextureUrl.isNotBlank()) "h:$headTextureUrl" else id
    }
    var bitmap by remember(lookupKey) {
        mutableStateOf(
            if (headTextureUrl.isBlank()) MinecraftTextureCache.peekMemory(id) else null
        )
    }
    LaunchedEffect(lookupKey) {
        if (headTextureUrl.isNotBlank()) {
            val headBmp = MinecraftTextureCache.loadHeadTexture(context, headTextureUrl)
            if (headBmp != null) {
                bitmap = headBmp
                return@LaunchedEffect
            }
        }
        if (id.isNotBlank() && bitmap == null) {
            bitmap = MinecraftTextureCache.load(context, id)
        }
    }
    return bitmap
}
