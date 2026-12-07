package com.team8.soundwalk.ui.components

import android.annotation.SuppressLint
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.team8.soundwalk.R
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.ui.theme.WRAPPED_TONE
import com.team8.soundwalk.ui.theme.toneColors
import java.io.IOException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 프로토타입의 mulberry32 와 같은 시드 기반 난수. 같은 시드면 항상 같은 그림이 나온다. */
class SeededRng(seed: Int) {
    private var t = if (seed == 0) 1 else seed

    fun next(): Float {
        t += 0x6D2B79F5
        var e = (t xor (t ushr 15)) * (1 or t)
        e = (e + (e xor (e ushr 7)) * (61 or e)) xor e
        return ((e xor (e ushr 14)).toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }
}

/**
 * 장르·온도 구간·시드로 만드는 생성형 커버 아트(100×100 좌표계).
 * 장르마다 그림이 다르고(발라드=해와 물결, 힙합=막대, 재즈=동심원, 팝=격자, 인디=선) 색은 온도 구간을 따른다.
 */
@Composable
fun Cover(spec: CoverSpec, modifier: Modifier = Modifier) {
    val sensorId = spec.sensorId
    if (sensorId != null) {
        val photo = rememberSensorPhoto(sensorId)
        if (photo != null) {
            SensorPhotoCover(photo, spec, modifier)
            return
        }
    }

    if (spec.useShoeFallback) {
        WalkingShoeCover(modifier)
        return
    }

    val c = toneColors(spec.tone)
    Canvas(modifier.aspectRatio(1f)) {
        val s = size.width / 100f
        drawRect(c.bg, size = size)
        val r = SeededRng(spec.seed)
        if (spec.tone == WRAPPED_TONE) wrapped(s, c.b, c.bg) else when (spec.genre) {
            "ballad" -> ballad(s, r, c.a, c.b)
            "hiphop" -> hiphop(s, r, c.a, c.b)
            "jazz" -> jazz(s, r, c.a, c.b, c.bg)
            "pop" -> pop(s, r, c.a, c.b)
            else -> indie(s, r, c.a, c.b)
        }
    }
}

private fun DrawScope.ballad(s: Float, r: SeededRng, a: Color, b: Color) {
    val sunX = 26 + r.next() * 48
    val sunY = 22 + r.next() * 8
    val waves = (0..2).map { i ->
        val base = 46 + i * 17
        val amp = 5 + r.next() * 5
        val phase = r.next() * 6
        val freq = 0.8f + r.next() * 0.8f
        Triple(i, Path().apply {
            moveTo(0f, 100f * s)
            var x = 0
            while (x <= 100) {
                lineTo(x * s, (base + amp * sin(phase + x / 100f * 2 * PI.toFloat() * freq)) * s)
                x += 5
            }
            lineTo(100f * s, 100f * s)
            close()
        }, i)
    }
    drawCircle(a, radius = (10 + r.next() * 4) * s, center = Offset(sunX * s, sunY * s))
    waves.forEach { (i, path, _) ->
        drawPath(path, if (i == 1) b else a, alpha = if (i == 0) 0.55f else 1f)
    }
}

private fun DrawScope.hiphop(s: Float, r: SeededRng, a: Color, b: Color) {
    val cx = 30 + r.next() * 40
    val cy = 34 + r.next() * 8
    val hi = (r.next() * 7).toInt()
    val bars = (0 until 7).map { 18 + r.next() * 52 }
    drawCircle(b, radius = 25 * s, center = Offset(cx * s, cy * s))
    bars.forEachIndexed { i, h ->
        drawRect(
            if (i == hi) Color.White else a,
            topLeft = Offset((6.5f + i * 13) * s, (100 - h) * s),
            size = Size(9 * s, h * s),
        )
    }
}

private fun DrawScope.jazz(s: Float, r: SeededRng, a: Color, b: Color, bg: Color) {
    val corner = (r.next() * 4).toInt()
    val ox = if (corner % 2 == 0) 0f else 100f
    val oy = if (corner < 2) 100f else 0f
    listOf(96f to a, 74f to bg, 52f to b, 28f to a).forEach { (rad, col) ->
        drawCircle(col, radius = rad * s, center = Offset(ox * s, oy * s))
    }
    val dx = 100 - ox + if (ox == 0f) -20 else 20
    val dy = 100 - oy + if (oy == 0f) -20 else 20
    drawCircle(Color.White, radius = (9 + r.next() * 4) * s, center = Offset(dx * s, dy * s))
}

private fun DrawScope.pop(s: Float, r: SeededRng, a: Color, b: Color) {
    for (n in 0 until 4) for (m in 0 until 4) {
        val size = 6 + r.next() * 5
        val col = if ((n + m) % 2 == 0) a else b
        val cx = (12.5f + n * 25) * s
        val cy = (12.5f + m * 25) * s
        if (r.next() > 0.7f) {
            drawRect(col, Offset(cx - size * s, cy - size * s), Size(size * 2 * s, size * 2 * s))
        } else {
            drawCircle(col, size * s, Offset(cx, cy))
        }
    }
}

private fun DrawScope.indie(s: Float, r: SeededRng, a: Color, b: Color) {
    val lines = (0 until 6).map { i -> Triple(i, 10 + r.next() * 22, 90 - r.next() * 22) }
    val cx = 42 + r.next() * 16
    drawCircle(a, radius = 20 * s, center = Offset(cx * s, 36 * s), style = Stroke(3 * s))
    lines.forEach { (i, x1, x2) ->
        val y = (62 + i * 6) * s
        drawLine(if (i % 3 == 2) b else a, Offset(x1 * s, y), Offset(x2 * s, y), 3 * s, StrokeCap.Round)
    }
}

private fun DrawScope.wrapped(s: Float, ink: Color, bg: Color) {
    listOf(44f, 31f, 18f).forEach {
        drawCircle(ink, radius = it * s, center = Offset(50 * s, 50 * s), style = Stroke(7 * s))
    }
    drawCircle(ink, radius = 6 * s, center = Offset(50 * s, 50 * s))
}

@Composable
private fun WalkingShoeCover(modifier: Modifier) {
    val shoe = rememberStickerArtwork(R.drawable.wrapped_walk_shoe)
    Box(
        modifier.aspectRatio(1f).background(Color(0xFFDB6A2A)),
        contentAlignment = Alignment.Center,
    ) {
        if (shoe != null) {
            Image(shoe, contentDescription = null, modifier = Modifier.fillMaxSize(.86f))
        }
    }
}

@Composable
internal fun rememberStickerArtwork(imageId: Int, preserveWhiteDetails: Boolean = true): ImageBitmap? {
    val resources = LocalResources.current
    return remember(resources, imageId, preserveWhiteDetails) {
        BitmapFactory.decodeResource(resources, imageId)?.let {
            trimSticker(it, preserveWhiteDetails).asImageBitmap()
        }
    }
}

private fun trimSticker(bitmap: Bitmap, preserveWhiteDetails: Boolean): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val whiteMatte = listOf(0, width - 1, pixels.size - width, pixels.lastIndex).all {
        AndroidColor.alpha(pixels[it]) == 255 && isNearWhite(pixels[it])
    }
    if (whiteMatte && preserveWhiteDetails) removeOuterWhiteMatte(pixels, width, height)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    pixels.forEachIndexed { index, pixel ->
        if (whiteMatte && !preserveWhiteDetails && isNearWhite(pixel)) pixels[index] = AndroidColor.TRANSPARENT
        if (AndroidColor.alpha(pixels[index]) > 16) {
            val x = index % width
            val y = index / width
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
        }
    }
    if (right < left || bottom < top) return bitmap
    return Bitmap.createBitmap(
        pixels, top * width + left, width, right - left + 1, bottom - top + 1,
        Bitmap.Config.ARGB_8888,
    )
}

private fun removeOuterWhiteMatte(pixels: IntArray, width: Int, height: Int) {
    val pending = IntArray(pixels.size)
    var head = 0
    var tail = 0
    fun enqueue(index: Int) {
        val pixel = pixels[index]
        if (AndroidColor.alpha(pixel) == 255 && isNearWhite(pixel)) {
            pixels[index] = AndroidColor.TRANSPARENT
            pending[tail++] = index
        }
    }

    for (x in 0 until width) {
        enqueue(x)
        enqueue((height - 1) * width + x)
    }
    for (y in 0 until height) {
        enqueue(y * width)
        enqueue(y * width + width - 1)
    }
    while (head < tail) {
        val index = pending[head++]
        val x = index % width
        if (x > 0) enqueue(index - 1)
        if (x < width - 1) enqueue(index + 1)
        if (index >= width) enqueue(index - width)
        if (index < pixels.size - width) enqueue(index + width)
    }
}

private fun isNearWhite(pixel: Int): Boolean =
    AndroidColor.red(pixel) >= 245 && AndroidColor.green(pixel) >= 245 && AndroidColor.blue(pixel) >= 245

private val sensorPhotoId = Regex("[sx][0-9]{1,2}")

@Composable
internal fun rememberSensorPhoto(sensorId: String): ImageBitmap? {
    if (!sensorPhotoId.matches(sensorId)) return null
    val assets = LocalContext.current.assets
    val photo = remember(assets, sensorId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(assets, sensorId) {
        photo.value = withContext(Dispatchers.IO) { loadSensorPhoto(assets, sensorId) }
    }
    return photo.value
}

private fun loadSensorPhoto(assets: AssetManager, sensorId: String): ImageBitmap? {
    val number = com.team8.soundwalk.data.CampusMapper.labOf(sensorId)
        ?.removePrefix("sensor ")?.toIntOrNull() ?: return null
    val path = "sensor_photos/$number.png"
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    return try {
        assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        assets.open(path).use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
    } catch (_: IOException) {
        null
    }
}

@Composable
private fun SensorPhotoCover(photo: ImageBitmap, spec: CoverSpec, modifier: Modifier) {
    val resources = LocalResources.current
    val packageName = LocalContext.current.packageName
    val temperatureId = when (spec.stickerTone) {
        1 -> R.drawable.wrapped_weather_snowflake
        2 -> R.drawable.wrapped_weather_wind
        3 -> R.drawable.wrapped_weather_sun
        4 -> R.drawable.wrapped_weather_heat
        5 -> R.drawable.wrapped_weather_flame
        else -> remember(resources, packageName) { optionalUnknownSticker(resources, packageName) }
    }
    val genreId = when (spec.genre) {
        "ballad" -> R.drawable.wrapped_genre_ballad
        "hiphop" -> R.drawable.wrapped_genre_hiphop
        "jazz" -> R.drawable.wrapped_genre_jazz
        "pop" -> R.drawable.wrapped_genre_pop
        "indie" -> R.drawable.wrapped_genre_indie
        else -> null
    }
    val temperature = if (temperatureId != 0) ImageBitmap.imageResource(temperatureId) else null
    val genre = if (genreId != null) ImageBitmap.imageResource(genreId) else null
    val temperatureBounds = remember(temperature) { temperature?.visibleBounds() }
    val genreBounds = remember(genre) { genre?.visibleBounds() }
    val (temperaturePlacement, genrePlacement) = remember(spec.seed) {
        val random = SeededRng(spec.seed)
        val corner = (random.next() * 4).toInt().coerceAtMost(3)
        random.stickerPlacement(corner, .34f) to random.stickerPlacement(3 - corner, .38f)
    }
    val textMeasurer = rememberTextMeasurer()

    Box(modifier.aspectRatio(1f).clipToBounds()) {
        Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Canvas(Modifier.fillMaxSize()) {
            if (temperature != null && temperatureBounds != null) {
                drawSticker(temperature, temperatureBounds, temperaturePlacement)
            } else {
                val label = textMeasurer.measure(
                    "?",
                    style = TextStyle(
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (size.width * .21f).toSp(),
                    ),
                )
                val labelSize = Size(label.size.width.toFloat(), label.size.height.toFloat())
                val center = temperaturePlacement.center(size, labelSize)
                rotate(temperaturePlacement.angle, center) {
                    drawText(label, topLeft = center - Offset(labelSize.width / 2f, labelSize.height / 2f))
                }
            }
            if (genre != null && genreBounds != null) drawSticker(genre, genreBounds, genrePlacement)
        }
    }
}

// This drawable is optional until the photographer adds it.
@SuppressLint("DiscouragedApi")
private fun optionalUnknownSticker(resources: Resources, packageName: String): Int =
    resources.getIdentifier("sensor_temp_unknown", "drawable", packageName)

private data class StickerPlacement(
    val onLeft: Boolean,
    val onTop: Boolean,
    val widthFraction: Float,
    val edgeX: Float,
    val edgeY: Float,
    val angle: Float,
) {
    fun center(size: Size, artwork: Size): Offset {
        val radians = angle * PI / 180
        val cosAngle = abs(cos(radians)).toFloat()
        val sinAngle = abs(sin(radians)).toFloat()
        val halfWidth = (artwork.width * cosAngle + artwork.height * sinAngle) / 2
        val halfHeight = (artwork.width * sinAngle + artwork.height * cosAngle) / 2
        val insetX = size.width * edgeX + halfWidth
        val insetY = size.width * edgeY + halfHeight
        return Offset(if (onLeft) insetX else size.width - insetX, if (onTop) insetY else size.height - insetY)
    }
}

private fun SeededRng.stickerPlacement(corner: Int, widthFraction: Float) = StickerPlacement(
    onLeft = corner % 2 == 0,
    onTop = corner < 2,
    widthFraction = widthFraction,
    edgeX = .04f + next() * .02f,
    edgeY = .04f + next() * .02f,
    angle = -15f + next() * 30f,
)

private val stickerShadow = ColorFilter.tint(Color.Black)
private val shadowSamples = listOf(
    Offset(-1f, -1f), Offset(0f, -1f), Offset(1f, -1f),
    Offset(-1f, 0f), Offset.Zero, Offset(1f, 0f),
    Offset(-1f, 1f), Offset(0f, 1f), Offset(1f, 1f),
)

private fun ImageBitmap.visibleBounds(): IntRect? {
    val pixels = IntArray(width * height)
    readPixels(pixels)
    var left = width
    var top = height
    var right = 0
    var bottom = 0
    pixels.forEachIndexed { index, pixel ->
        if ((pixel ushr 24) != 0) {
            val x = index % width
            val y = index / width
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x + 1)
            bottom = maxOf(bottom, y + 1)
        }
    }
    return if (left < right && top < bottom) IntRect(left, top, right, bottom) else null
}

private fun DrawScope.drawSticker(image: ImageBitmap, visible: IntRect, placement: StickerPlacement) {
    val scale = size.width * placement.widthFraction / maxOf(image.width, image.height)
    val bounds = IntSize(
        (image.width * scale).roundToInt().coerceAtLeast(1),
        (image.height * scale).roundToInt().coerceAtLeast(1),
    )
    val scaleX = bounds.width.toFloat() / image.width
    val scaleY = bounds.height.toFloat() / image.height
    val artwork = Size(visible.width * scaleX, visible.height * scaleY)
    val center = placement.center(size, artwork)
    // Draw the original PNG at its existing scale, anchored to the visible pixels.
    val left = center.x - (visible.left + visible.width / 2f) * scaleX
    val top = center.y - (visible.top + visible.height / 2f) * scaleY

    rotate(placement.angle, center) {
        translate(left, top) {
            // Spread faint copies of the original PNG alpha silhouette to soften the shadow.
            val blur = size.width * .007f
            shadowSamples.forEach { sample ->
                translate(sample.x * blur, (sample.y + 1f) * blur) {
                    drawImage(
                        image, dstSize = bounds,
                        alpha = .014f, colorFilter = stickerShadow, filterQuality = FilterQuality.Medium,
                    )
                }
            }
            drawImage(image, dstSize = bounds, filterQuality = FilterQuality.Medium)
        }
    }
}

