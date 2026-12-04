package com.example.internet_freiheit.ui.components

import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

object AppIconCache {
    private const val MIN_CACHE_BYTES = 8L * 1024L * 1024L
    private const val MAX_CACHE_BYTES = 24L * 1024L * 1024L

    private val cacheSizeBytes: Int =
        (Runtime.getRuntime().maxMemory() / 16L).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES).toInt()

    private val cache = object : LruCache<String, ImageBitmap>(cacheSizeBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private val missingPackages: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    internal fun get(key: String): ImageBitmap? = cache.get(key)

    internal fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }

    internal fun isMissing(packageName: String): Boolean = packageName in missingPackages

    internal fun markMissing(packageName: String) {
        missingPackages.add(packageName)
    }

    fun clear() {
        cache.evictAll()
        missingPackages.clear()
    }
}

/** Real launcher icon of [packageName], loaded asynchronously from the PackageManager and cached. */
@Composable
fun AppIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val cacheKey = "$packageName@$sizePx"
    val icon by produceState(
        initialValue = if (sizePx > 0) AppIconCache.get(cacheKey) else null,
        cacheKey,
        packageName,
        sizePx,
    ) {
        if (value != null || sizePx <= 0 || AppIconCache.isMissing(packageName)) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName)
                    .toBitmap(width = sizePx, height = sizePx)
                    .asImageBitmap()
                    .also { AppIconCache.put(cacheKey, it) }
            } catch (_: PackageManager.NameNotFoundException) {
                AppIconCache.markMissing(packageName)
                null
            }
        }
    }
    val shape = remember(size) { RoundedCornerShape(size * 0.28f) }
    val current = icon
    if (current != null) {
        Image(bitmap = current, contentDescription = null, modifier = modifier.size(size).clip(shape))
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
    }
}
