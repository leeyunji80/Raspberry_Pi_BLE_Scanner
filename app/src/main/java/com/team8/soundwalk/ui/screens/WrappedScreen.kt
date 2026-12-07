package com.team8.soundwalk.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.R
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.mock.soundtrackTrack
import com.team8.soundwalk.mock.walkAverage
import com.team8.soundwalk.mock.wrappedStats
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.components.rememberSensorPhoto
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.WRAPPED_TONE
import com.team8.soundwalk.ui.theme.toneColors
import kotlin.random.Random

/** 캠퍼스 랩드: 한 학기 걷기를 6장의 카드로 보여 준다(옆으로 넘김). */
@Composable
fun WrappedScreen(vm: AppViewModel) {
    val stats = remember(vm.walks, vm.heard) { vm.campus.wrappedStats(vm.walks, vm.heard.size) }
    val pager = rememberPagerState { 6 }
    val soundtrack = remember(stats.favorite) { soundtrackTrack(stats.favorite) }

    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val entrance = remember(page) { Animatable(0f) }
            val isSelected = pager.settledPage == page
            LaunchedEffect(isSelected) {
                if (isSelected) {
                    entrance.animateTo(1f, tween(durationMillis = 540, easing = LinearEasing))
                } else {
                    entrance.snapTo(0f)
                }
            }

            val entranceProgress = remember(entrance) { { entrance.value } }
            CompositionLocalProvider(LocalWrappedEntrance provides entranceProgress) {
                if (page == 1) {
                    WalkingTimeCard(stats.totalSeconds / 60, stats.count, stats.heardCount)
                    return@CompositionLocalProvider
                }
                if (page == 2) {
                    TopSensorsCard(stats.top)
                    return@CompositionLocalProvider
                }
                if (page == 3) {
                    val walk = stats.coldest
                    ColdestWalkCard(walk?.title, walk?.let { vm.campus.walkAverage(it) })
                    return@CompositionLocalProvider
                }
                if (page == 4) {
                    GenreCard(stats.genres)
                    return@CompositionLocalProvider
                }

                if (page == 5) {
                    SoundtrackCard(soundtrack.title, soundtrack.duration) {
                        vm.play(listOf(soundtrack))
                        vm.changeWrappedOpen(false)
                        vm.changePlayerOpen(true)
                    }
                    return@CompositionLocalProvider
                }

                Box(Modifier.fillMaxSize().background(Color(0xFF4385D7)).padding(horizontal = 28.dp, vertical = 96.dp)) {
                    Card(toneColors(0).on, "2026 가을 학기", "나의\n캠퍼스 사운드워크", "${stats.count}번 걸으며 캠퍼스의 소리를 모았어요") {
                        Cover(CoverSpec(WRAPPED_TONE, stats.favorite, 99), Modifier.reveal(.29f).fillMaxWidth(.7f).clip(RoundedCornerShape(10.dp)))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 44.dp, start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(6) { i ->
                    Box(
                        Modifier.weight(1f).height(3.dp).clip(CircleShape)
                            .background(if (i <= pager.currentPage) Color.White else Color.White.copy(alpha = .3f)),
                    )
                }
            }
            SwIconButton(Icons.Filled.Close, "랩드 닫기", { vm.changeWrappedOpen(false) })
        }
    }
}

private val LocalWrappedEntrance = staticCompositionLocalOf { { 1f } }

@Composable
private fun Modifier.reveal(delayFraction: Float): Modifier {
    val entrance = LocalWrappedEntrance.current
    return graphicsLayer {
        val fraction = ((entrance() - delayFraction) / (1f - delayFraction)).coerceIn(0f, 1f)
        val eased = LinearOutSlowInEasing.transform(fraction)
        // The default alpha buffer clips rotated artwork to its unrotated bounds.
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = eased
        translationY = (1f - eased) * 12.dp.toPx()
    }
}

@Composable
private fun RevealText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    delayFraction: Float = .04f,
) {
    Text(
        text, modifier = modifier.reveal(delayFraction), color = color, fontSize = fontSize,
        fontWeight = fontWeight, lineHeight = lineHeight, textAlign = textAlign,
    )
}

@Composable
private fun TopSensorsCard(sensors: List<Pair<MockSensor, Int>>) {
    val primary = Color.White
    val secondary = primary.copy(alpha = .8f)
    val leader = sensors.firstOrNull()
    val rowCount = (sensors.size - 1).coerceAtLeast(0)
    val rowGap = 12.dp
    val thumbnailSize = 56.dp
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(toneColors(2).bg)
            .navigationBarsPadding().padding(top = 96.dp, bottom = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val contentMaxWidth = 560.dp
        val photoWidth = (minOf(maxWidth, contentMaxWidth) - 48.dp).coerceAtLeast(0.dp)
        val rowHeight = with(density) { maxOf(thumbnailSize, 40.sp.toDp()) }
        val textHeight = with(density) { 112.sp.toDp() }
        val listHeight = if (rowCount == 0) 0.dp else rowHeight * rowCount + rowGap * (rowCount - 1) + 25.dp
        val photoHeight = minOf(photoWidth / 1.4f, maxOf(112.dp, maxHeight - textHeight - 38.dp - listHeight))

        Column(
            modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            RevealText("MY SOUNDWALK", color = secondary, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            RevealText(
                "가장 많이 들은 센서", color = primary, fontSize = 28.sp, lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold, delayFraction = .10f,
            )
            Spacer(Modifier.height(14.dp))

            if (leader == null) {
                RevealText("아직 감상한 센서가 없어요", color = secondary, fontSize = 16.sp)
            } else {
                val (sensor, count) = leader
                Box(Modifier.fillMaxWidth().height(photoHeight).reveal(.20f).clip(RoundedCornerShape(14.dp))) {
                    RankedSensorPhoto(sensor.id, Modifier.fillMaxSize())
                    Text(
                        "TOP 1", color = primary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF123F3B)).padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    sensor.name, color = primary, fontSize = 32.sp, lineHeight = 38.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.reveal(.25f),
                )
                Spacer(Modifier.height(2.dp))
                RevealText("${count}번 감상", color = secondary, fontSize = 16.sp, lineHeight = 23.sp, delayFraction = .28f)

                if (rowCount > 0) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(primary.copy(alpha = .2f)))
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
                        sensors.drop(1).forEachIndexed { index, (rankedSensor, plays) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().reveal(.30f + index * .035f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    (index + 2).toString(), color = primary, fontSize = 23.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(22.dp),
                                )
                                RankedSensorPhoto(rankedSensor.id, Modifier.size(thumbnailSize).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        rankedSensor.name, color = primary, fontSize = 17.sp, lineHeight = 22.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "캠퍼스 사운드워크", color = secondary, fontSize = 12.sp, lineHeight = 17.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    "${plays}번", color = primary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankedSensorPhoto(sensorId: String, modifier: Modifier) {
    val photo = rememberSensorPhoto(sensorId)
    if (photo != null) {
        Image(photo, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Sw.Surface2))
    }
}

@Composable
private fun SoundtrackCard(title: String, duration: Int, onPlay: () -> Unit) {
    val ink = Color(0xFF292015)
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFFFFC83F)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 96.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RevealText("CAMPUS SOUNDWALK", color = ink.copy(alpha = .72f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            RevealText(
                title, color = ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, delayFraction = .10f,
            )
            Spacer(Modifier.height(14.dp))
            SoundtrackAlbum(Modifier.fillMaxWidth(.90f).aspectRatio(1.26f))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                RevealText(
                    duration.toString(), color = ink, fontSize = 78.sp, lineHeight = 82.sp,
                    fontWeight = FontWeight.ExtraBold, delayFraction = .37f, modifier = Modifier.alignByBaseline(),
                )
                RevealText(
                    "초", color = ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                    delayFraction = .37f, modifier = Modifier.alignByBaseline(),
                )
            }
            RevealText(
                "한 학기의 소리를 한 곡으로 모았어요", color = ink, fontSize = 16.sp,
                textAlign = TextAlign.Center, delayFraction = .43f,
            )
            Spacer(Modifier.height(16.dp))
            SoundtrackWave(ink.copy(alpha = .48f), Modifier.reveal(.49f).fillMaxWidth(.65f).height(44.dp))
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onPlay,
                modifier = Modifier.reveal(.55f).fillMaxWidth(.64f).height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = Color.White),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("들어 보기", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SoundtrackAlbum(modifier: Modifier) {
    val entrance = LocalWrappedEntrance.current
    val coverReady = remember(entrance) { derivedStateOf { entrance() >= 1f } }
    val recordSlide = remember { Animatable(0f) }
    LaunchedEffect(coverReady.value) {
        if (coverReady.value) {
            recordSlide.animateTo(1f, tween(durationMillis = 900, easing = LinearOutSlowInEasing))
        } else {
            recordSlide.snapTo(0f)
        }
    }
    val albumAlignment = BiasAlignment(-.75f, 0f)
    Box(modifier) {
        Canvas(
            Modifier.align(albumAlignment).fillMaxWidth(.62f).aspectRatio(1f).graphicsLayer {
                val slide = recordSlide.value
                alpha = (slide * 8f).coerceAtMost(1f)
                translationX = size.width * .51f * slide
            },
        ) {
            val radius = size.minDimension / 2
            drawCircle(Color(0xFF22232D), radius)
            for (groove in 0..6) {
                drawCircle(
                    Color(0xFF666775), radius * (.43f + .085f * groove),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            drawCircle(Color(0xFFFFDA76), radius * .29f)
            drawCircle(Color(0xFF22232D), radius * .04f)
        }
        Column(
            modifier = Modifier.align(albumAlignment).fillMaxWidth(.62f).rotate(-9f).reveal(.17f)
                .clip(RoundedCornerShape(9.dp)).background(Color(0xFFFFF7DC)).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .clip(RoundedCornerShape(3.dp)).background(Color(0xFF72BDE8)),
            ) {
                Image(
                    painter = painterResource(R.drawable.wrapped_soundtrack_cover),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("MY SOUNDWALK", color = Color(0xFF292015), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun SoundtrackWave(color: Color, modifier: Modifier) {
    val heights = listOf(.22f, .38f, .64f, .44f, .83f, .59f, 1f, .68f, .44f, .79f, .48f, .29f, .61f, .38f, .20f)
    Canvas(modifier) {
        heights.forEachIndexed { index, fraction ->
            val x = size.width * (index + .5f) / heights.size
            val halfHeight = size.height * fraction / 2
            drawLine(
                color, Offset(x, center.y - halfHeight), Offset(x, center.y + halfHeight),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun WalkingTimeCard(minutes: Int, walks: Int, sensors: Int) {
    val shoe = rememberStickerArtwork(R.drawable.wrapped_walk_shoe)
    val minutesText = minutes.toString()
    val timeSize = if (minutesText.length <= 4) 94.sp else 64.sp

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFFDB6A2A))
            .verticalScroll(rememberScrollState())
            .padding(top = 132.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.padding(horizontal = 28.dp)) {
            RevealText("나의 캠퍼스 사운드워크", color = Color.White, fontSize = 17.sp)
            Spacer(Modifier.height(18.dp))
            RevealText("총 걸은 시간", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RevealText(
                    minutesText, delayFraction = .14f, color = Color.White, fontSize = timeSize, lineHeight = timeSize,
                    fontWeight = FontWeight.ExtraBold, modifier = Modifier.alignByBaseline(),
                )
                RevealText("분", delayFraction = .14f, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline())
            }
        }

        Box(Modifier.fillMaxWidth().aspectRatio(1.45f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.reveal(.24f).fillMaxSize()) {
                val w = size.width
                val h = size.height
                val route = Path().apply {
                    moveTo(-.03f * w, .87f * h)
                    cubicTo(.13f * w, .99f * h, .42f * w, .80f * h, .38f * w, .63f * h)
                    cubicTo(.34f * w, .47f * h, .08f * w, .19f * h, .31f * w, .16f * h)
                    cubicTo(.71f * w, .10f * h, .84f * w, .60f * h, 1.01f * w, .02f * h)
                }
                drawPath(
                    path = route,
                    color = Color(0xFFFFE1A9),
                    style = Stroke(
                        width = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 10.dp.toPx())),
                    ),
                )
            }
            if (shoe != null) {
                Image(
                    bitmap = shoe, contentDescription = null,
                    modifier = Modifier.reveal(.29f).fillMaxWidth(.58f).aspectRatio(1.25f).rotate(-12f),
                )
            }
        }

        val divider = Color.White.copy(alpha = .40f)
        Column(Modifier.padding(horizontal = 36.dp)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WalkingTimeStat(walks, "번", "캠퍼스 산책", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(64.dp).background(divider))
                WalkingTimeStat(sensors, "곳", "감상한 센서", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WalkingTimeStat(value: Int, unit: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            RevealText(
                value.toString(), color = Color.White, fontSize = 42.sp,
                fontWeight = FontWeight.ExtraBold, modifier = Modifier.alignByBaseline(),
            )
            RevealText(unit, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline())
        }
        RevealText(label, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ColdestWalkCard(title: String?, average: Float?) {
    val (sticker, base) = when {
        average == null -> null to Sw.Surface2
        average < 5f -> R.drawable.wrapped_weather_snowflake to Color(0xFF1B7FB5)
        average < 15f -> R.drawable.wrapped_weather_wind to Color(0xFF1E8F7E)
        average < 23f -> R.drawable.wrapped_weather_sun to Color(0xFFC9972B)
        average < 30f -> R.drawable.wrapped_weather_heat to Color(0xFFDB6A2A)
        else -> R.drawable.wrapped_weather_flame to Color(0xFFCF3F2F)
    }
    val background = remember(base, sticker) { wrappedBackground(base, if (sticker == null) 0f else .22f) }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(background)
            .verticalScroll(rememberScrollState())
            .padding(top = 112.dp, bottom = 28.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            RevealText("가장 추웠던 걷기", color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            if (average == null) {
                RevealText("걷기 기록이 없어요", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            } else {
                RevealText(
                    title.orEmpty(), delayFraction = .12f, color = Color.White, fontSize = 64.sp, lineHeight = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(6.dp))
                Row {
                    RevealText(
                        "%.1f".format(average), delayFraction = .20f, color = Color.White, fontSize = 78.sp, lineHeight = 84.sp,
                        fontWeight = FontWeight.ExtraBold, modifier = Modifier.alignByBaseline(),
                    )
                    RevealText(
                        "°C", delayFraction = .20f, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                RevealText("걷는 동안의 평균 온도", color = Color.White, fontSize = 18.sp)
            }
        }
        if (sticker != null) {
            Spacer(Modifier.height(16.dp))
            WeatherStickers(sticker)
        }
    }
}

@Composable
private fun WeatherStickers(imageId: Int) {
    val artwork = rememberStickerArtwork(imageId, preserveWhiteDetails = false) ?: return
    val angles = remember(imageId) { List(5) { Random.nextInt(-15, 16).toFloat() } }
    val accents = remember(imageId) {
        val widths = listOf(.17f, .12f, .22f, .15f)
        listOf(-.70f to -.64f, .62f to -.84f, -.72f to .79f, .56f to .88f)
            .mapIndexed { index, (x, y) ->
                val alignment = BiasAlignment(
                    horizontalBias = x + Random.nextInt(-6, 7) / 100f,
                    verticalBias = y + Random.nextInt(-5, 6) / 100f,
                )
                alignment to (widths[index] + Random.nextInt(-1, 2) / 100f)
            }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(.88f)) {
        Image(
            bitmap = artwork,
            contentDescription = null,
            modifier = Modifier.reveal(.29f).align(Alignment.Center).fillMaxWidth(.76f).aspectRatio(1f).rotate(angles.first()),
        )
        accents.forEachIndexed { index, (alignment, width) ->
            Image(
                bitmap = artwork,
                contentDescription = null,
                modifier = Modifier.reveal(.36f + index * .04f).align(alignment).fillMaxWidth(width).aspectRatio(1f).rotate(angles[index + 1]),
            )
        }
    }
}

@Composable
private fun rememberStickerArtwork(imageId: Int, preserveWhiteDetails: Boolean = true): ImageBitmap? {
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

private fun wrappedBackground(base: Color, saturationBoost: Float): Brush {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(base.toArgb(), hsv)
    return Brush.verticalGradient(
        listOf(
            Color.hsv(hsv[0], (hsv[1] + saturationBoost / 2).coerceAtMost(1f), hsv[2]),
            Color.hsv(hsv[0], (hsv[1] + saturationBoost).coerceAtMost(1f), hsv[2]),
        ),
    )
}

private val genreColors = mapOf(
    "ballad" to Color(0xFF739BC5),
    "hiphop" to Color(0xFF34305F),
    "jazz" to Color(0xFFC9972B),
    "indie" to Color(0xFFB87948),
    "pop" to Color(0xFF9854BD),
)

@Composable
private fun GenreCard(genres: List<Triple<String, String, Int>>) {
    val leader = genres.firstOrNull()?.takeIf { it.third > 0 }
    val base = genreColors[leader?.first] ?: Sw.Surface2
    val ink = Color.White
    val background = remember(base, leader?.first) { wrappedBackground(base, if (leader == null) 0f else .22f) }
    val longest = leader?.third ?: 0
    val angles = remember(genres) { List(genres.size) { Random.nextInt(-6, 7).toFloat() } }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(background)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 44.dp),
    ) {
        RevealText("가장 많이 들은 장르", color = ink, fontSize = 18.sp)
        Spacer(Modifier.height(18.dp))
        if (leader != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    RevealText(leader.second, delayFraction = .12f, color = ink, fontSize = 64.sp, lineHeight = 68.sp, fontWeight = FontWeight.ExtraBold)
                    RevealText(
                        "${longest / 60}분",
                        color = ink, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    )
                }
                WrappedSticker(leader.first, angles.first(), Modifier.weight(1.5f).aspectRatio(1f))
            }
        } else {
            RevealText("감상 기록이 없어요", color = ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(30.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = .45f)))
        Spacer(Modifier.height(22.dp))
        RevealText("장르별 감상 시간", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            genres.forEachIndexed { index, (_, name, seconds) ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RevealText(name, color = ink, fontSize = 15.sp, modifier = Modifier.weight(1.2f))
                    Box(
                        Modifier.weight(3.6f).height(9.dp)
                            .clip(CircleShape).background(ink.copy(alpha = .22f)),
                    ) {
                        if (seconds > 0 && longest > 0) {
                            Box(
                                Modifier.fillMaxWidth(seconds.toFloat() / longest).height(9.dp)
                                    .clip(CircleShape).background(ink.copy(alpha = if (index == 0) 1f else .65f)),
                            )
                        }
                    }
                    RevealText(
                        "${seconds / 60}분", color = ink, fontSize = 15.sp,
                        textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (leader != null) {
            Spacer(Modifier.height(42.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                genres.drop(1).take(4).forEachIndexed { index, (id, _, _) ->
                    WrappedSticker(id, angles[index + 1], Modifier.weight(1f).aspectRatio(1f))
                }
            }
        }
    }
}

@Composable
private fun WrappedSticker(genreId: String, angle: Float, modifier: Modifier) {
    val imageId = when (genreId) {
        "ballad" -> R.drawable.wrapped_genre_ballad
        "hiphop" -> R.drawable.wrapped_genre_hiphop
        "jazz" -> R.drawable.wrapped_genre_jazz
        "indie" -> R.drawable.wrapped_genre_indie
        "pop" -> R.drawable.wrapped_genre_pop
        else -> null
    }
    val artwork = if (imageId != null) rememberStickerArtwork(imageId) else null
    Box(modifier, contentAlignment = Alignment.Center) {
        if (artwork != null) {
            Image(
                bitmap = artwork,
                contentDescription = null,
                // A square at 90% still fits its slot when rotated by up to 6°.
                modifier = Modifier.reveal(.29f).fillMaxSize(.90f).rotate(angle),
            )
        }
    }
}

@Composable
private fun Card(on: Color, kicker: String, big: String, sub: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        RevealText(kicker, color = on.copy(alpha = .8f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        RevealText(big, delayFraction = .14f, color = on, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 50.sp)
        if (sub.isNotEmpty()) { Spacer(Modifier.height(10.dp)); RevealText(sub, delayFraction = .24f, color = on.copy(alpha = .85f), fontSize = 16.sp) }
        Spacer(Modifier.height(28.dp))
        content()
    }
}
