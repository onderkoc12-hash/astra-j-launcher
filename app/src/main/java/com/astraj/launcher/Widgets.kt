package com.astraj.launcher

import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

private object MapTileCache {
    val tiles = ConcurrentHashMap<String, ImageBitmap>()
    val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun key(night: Boolean, z: Int, x: Int, y: Int): String =
        "${if (night) "d" else "l"}_${z}_${x}_${y}"

    fun downloadTile(night: Boolean, z: Int, x: Int, y: Int): ImageBitmap? {
        val sub = listOf("a", "b", "c", "d")[(x + y) and 3]
        val urls = if (night) {
            listOf(
                "https://$sub.basemaps.cartocdn.com/dark_all/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
        } else {
            listOf(
                "https://$sub.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
        }

        for (urlStr in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "AstraJLauncher/1.0 (Android; Mersin)")
                    setRequestProperty("Accept", "image/png,image/*")
                }
                if (conn.responseCode in 200..299) {
                    val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        if (tiles.size > 140) tiles.clear()
                        return bmp.asImageBitmap()
                    }
                }
            } catch (_: Exception) {
                // Yedek sunucuyu dene
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }
}

@Composable
fun MapWidgetContent(
    theme: LauncherTheme,
    lat: Double,
    lon: Double,
    speedKmh: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tilePx = with(LocalDensity.current) { 210.dp.toPx() }

    var nightMap by remember { mutableStateOf(true) }
    var zoom by remember { mutableStateOf(14) }
    var panX by remember { mutableStateOf(0f) }
    var panY by remember { mutableStateOf(0f) }
    var tileVersion by remember { mutableStateOf(0) }

    val safeLat = lat.coerceIn(-85.0, 85.0)
    val n = 2.0.pow(zoom)
    val nInt = 1 shl zoom
    val centerTileX = (lon + 180.0) / 360.0 * n
    val latRad = safeLat * PI / 180.0
    val centerTileY = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n

    val effTileX = centerTileX - (panX / tilePx)
    val effTileY = centerTileY - (panY / tilePx)
    val baseX = floor(effTileX).toInt()
    val baseY = floor(effTileY).toInt()

    // Gorunur harita karolarini arka planda indir
    LaunchedEffect(nightMap, zoom, baseX, baseY) {
        for (dx in -2..2) {
            for (dy in -2..2) {
                val tx = ((baseX + dx) % nInt + nInt) % nInt
                val ty = baseY + dy
                if (ty < 0 || ty >= nInt) continue
                val k = MapTileCache.key(nightMap, zoom, tx, ty)
                if (!MapTileCache.tiles.containsKey(k) && MapTileCache.inFlight.add(k)) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val img = MapTileCache.downloadTile(nightMap, zoom, tx, ty)
                            if (img != null) {
                                MapTileCache.tiles[k] = img
                                withContext(Dispatchers.Main) {
                                    tileVersion++
                                }
                            }
                        } finally {
                            MapTileCache.inFlight.remove(k)
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(if (nightMap) Color(0xFF0B1017) else Color(0xFFE5E7EB))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    panX += dragAmount.x
                    panY += dragAmount.y
                }
            }
    ) {
        // Yerel (WebView'siz) Harita Kanvasi
        Canvas(modifier = Modifier.fillMaxSize()) {
            // tileVersion degistiginde yeniden cizimi tetikle
            @Suppress("UNUSED_VARIABLE")
            val redrawTrigger = tileVersion

            val tileSizeInt = tilePx.roundToInt() + 1
            val halfW = size.width / 2f
            val halfH = size.height / 2f

            for (dx in -2..2) {
                for (dy in -2..2) {
                    val rawX = baseX + dx
                    val ty = baseY + dy
                    if (ty < 0 || ty >= nInt) continue
                    val tx = ((rawX % nInt) + nInt) % nInt

                    val screenX = (halfW + (rawX - effTileX) * tilePx).roundToInt()
                    val screenY = (halfH + (ty - effTileY) * tilePx).roundToInt()
                    if (screenX > size.width || screenX + tileSizeInt < 0) continue
                    if (screenY > size.height || screenY + tileSizeInt < 0) continue

                    val k = MapTileCache.key(nightMap, zoom, tx, ty)
                    val img = MapTileCache.tiles[k]
                    if (img != null) {
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(screenX, screenY),
                            dstSize = IntSize(tileSizeInt, tileSizeInt)
                        )
                    } else {
                        drawRect(
                            color = if (nightMap) Color(0xFF111824) else Color(0xFFD1D5DB),
                            topLeft = Offset(screenX.toFloat(), screenY.toFloat()),
                            size = Size(tileSizeInt.toFloat(), tileSizeInt.toFloat()),
                            style = Stroke(width = 1f)
                        )
                    }
                }
            }

            // Arac GPS konum isareti
            val carPos = Offset(halfW + panX, halfH + panY)
            drawCircle(color = theme.accent.copy(alpha = 0.28f), radius = 26f, center = carPos)
            drawCircle(color = Color.White, radius = 12f, center = carPos)
            drawCircle(color = theme.accent, radius = 8f, center = carPos)
        }

        // Ust bar: Baslik + Gece/Gunduz + Tam ekran Google Haritalar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xCC0D121A),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, theme.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null, tint = theme.accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Mersin Harita • $speedKmh km/s", color = theme.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallChipButton(
                    text = if (nightMap) "🌙" else "☀️",
                    theme = theme,
                    onClick = { nightMap = !nightMap }
                )
                SmallChipButton(
                    text = "Haritalar ↗",
                    theme = theme,
                    highlight = true,
                    onClick = {
                        SystemHelpers.launchFirstAvailable(
                            context,
                            listOf("com.google.android.apps.maps"),
                            "Google Haritalar yüklü değil"
                        )
                    }
                )
            }
        }

        // Sag orta: Yakinlastir / Uzaklastir / Konuma Odaklan butonlari
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SmallChipButton(text = "+", theme = theme, onClick = {
                if (zoom < 18) {
                    zoom++
                    panX *= 2f
                    panY *= 2f
                }
            })
            SmallChipButton(text = "−", theme = theme, onClick = {
                if (zoom > 10) {
                    zoom--
                    panX /= 2f
                    panY /= 2f
                }
            })
            if (panX != 0f || panY != 0f) {
                SmallChipButton(text = "◎", theme = theme, highlight = true, onClick = {
                    panX = 0f
                    panY = 0f
                })
            }
        }

        // Alt hizli hedef cipleri (tek tikla Google Haritalar navigasyonu)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Mersin Marina" to "Mersin Marina",
                "Forum Mersin" to "Forum Mersin AVM",
                "Mezitli Sahil" to "Mezitli Sahil Mersin",
                "Gözne" to "Gözne Mersin"
            ).forEach { (label, query) ->
                SmallChipButton(
                    text = "📍 $label",
                    theme = theme,
                    onClick = { SystemHelpers.launchGoogleMapsNavigation(context, query) }
                )
            }
        }
    }
}

@Composable
fun SpeedometerWidgetContent(
    theme: LauncherTheme,
    speedKmh: Int,
    speedLimit: Int,
    tripKm: Float,
    odoKm: Float,
    maxSpeed: Int,
    avgSpeed: Int,
    driveSeconds: Long,
    onCycleSpeedLimit: () -> Unit,
    onResetTrip: () -> Unit
) {
    val overLimit = speedKmh > speedLimit
    val gaugeColor = if (overLimit) Color(0xFFEF4444) else theme.accent

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Ust baslik ve hiz limiti rozeti
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("GPS HIZ", color = theme.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (overLimit) Color(0xFFEF4444) else Color.White)
                    .border(2.5.dp, Color(0xFFDC2626), CircleShape)
                    .clickable { onCycleSpeedLimit() }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$speedLimit",
                    color = if (overLimit) Color.White else Color.Black,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Astra J dairesel kadran
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize(0.88f)) {
                val diameter = minOf(size.width, size.height)
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)
                val strokeWidth = diameter * 0.11f

                // Arka plan yayi
                drawArc(
                    color = Color(0xFF263040),
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // Aktif hiz yayi
                val ratio = (speedKmh.coerceIn(0, 240) / 240f)
                drawArc(
                    color = gaugeColor,
                    startAngle = 140f,
                    sweepAngle = 260f * ratio,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // Ibre
                val angleDeg = 140f + 260f * ratio
                val rad = angleDeg * (PI / 180.0)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val needleLen = diameter * 0.36f
                val endX = cx + (needleLen * cos(rad)).toFloat()
                val endY = cy + (needleLen * sin(rad)).toFloat()
                drawLine(
                    color = if (overLimit) Color(0xFFEF4444) else Color.White,
                    start = Offset(cx, cy),
                    end = Offset(endX, endY),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = gaugeColor, radius = 8f, center = Offset(cx, cy))
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 34.dp)) {
                Text(
                    text = "$speedKmh",
                    color = if (overLimit) Color(0xFFEF4444) else theme.textPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black
                )
                Text("KM/S", color = theme.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Yol bilgisayari alt bilgileri
        val mins = driveSeconds / 60
        val secs = driveSeconds % 60
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Trip A: ${"%.1f".format(tripKm)} km",
                    color = theme.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onResetTrip() }
                )
                Text("↺", color = theme.accent, fontSize = 12.sp, modifier = Modifier.clickable { onResetTrip() })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("ODO: ${odoKm.toInt()} km", color = theme.textSecondary, fontSize = 10.sp)
                Text("Ort:$avgSpeed  Maks:$maxSpeed", color = theme.textSecondary, fontSize = 10.sp)
            }
            Text("Süre: %02d:%02d".format(mins, secs), color = theme.textSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
fun WeatherWidgetContent(
    theme: LauncherTheme,
    weather: WeatherData,
    isLoading: Boolean,
    onRefresh: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) } // 0 = Saatlik, 1 = 5 Gunluk

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Baslik + Yenile
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${weather.source} • MERSİN",
                    color = theme.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Güncelleme: ${weather.updatedAt}",
                    color = theme.textSecondary,
                    fontSize = 9.sp
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Yenile",
                    tint = if (isLoading) theme.accent else theme.textSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // Anlik sicaklik + detaylar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(weather.icon, fontSize = 30.sp)
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(
                        text = "${weather.tempC}°C",
                        color = theme.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = weather.conditionText,
                        color = theme.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Nem / Ruzgar / Basinc
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x55000000))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("💧%${weather.humidity}", color = theme.textSecondary, fontSize = 10.sp)
            Text("💨${weather.windKmh}km/s", color = theme.textSecondary, fontSize = 10.sp)
            Text("${weather.pressureHpa}hPa", color = theme.textSecondary, fontSize = 10.sp)
        }

        // Sekme secici: Saatlik / 5 Gunluk
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TabPill("Saatlik", selectedTab == 0, theme, Modifier.weight(1f)) { selectedTab = 0 }
            TabPill("5 Günlük", selectedTab == 1, theme, Modifier.weight(1f)) { selectedTab = 1 }
        }

        // Tahmin satiri
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selectedTab == 0) {
                val list = weather.hourly.ifEmpty {
                    listOf(
                        HourlyForecast("21:00", weather.tempC - 1, weather.icon),
                        HourlyForecast("00:00", weather.tempC - 2, "🌙"),
                        HourlyForecast("03:00", weather.tempC - 3, "🌙"),
                        HourlyForecast("09:00", weather.tempC + 1, "☀️")
                    )
                }
                list.forEach { h ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x44000000))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(h.timeLabel, color = theme.textSecondary, fontSize = 9.sp)
                        Text(h.icon, fontSize = 15.sp)
                        Text("${h.tempC}°", color = theme.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                val list = weather.daily.ifEmpty {
                    listOf(
                        DailyForecast("Yarın", weather.tempC - 5, weather.tempC + 2, "☀️"),
                        DailyForecast("Çar", weather.tempC - 4, weather.tempC + 3, "⛅"),
                        DailyForecast("Per", weather.tempC - 5, weather.tempC + 1, "🌧️")
                    )
                }
                list.forEach { d ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x44000000))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(d.dayLabel, color = theme.textSecondary, fontSize = 9.sp)
                        Text(d.icon, fontSize = 15.sp)
                        Text("${d.maxC}°/${d.minC}°", color = theme.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun MediaAndShortcutsWidgetContent(
    theme: LauncherTheme,
    onOpenApps: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Ust satir: Kompakt Medya Kontrolu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x55000000))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = theme.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text("Medya Kontrolü", color = theme.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("YT Music / Sistem Sesi", color = theme.textSecondary, fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { SystemHelpers.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Önceki", tint = theme.textPrimary)
                }
                IconButton(
                    onClick = { SystemHelpers.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(theme.accent)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Oynat/Duraklat", tint = Color.White)
                }
                IconButton(onClick = { SystemHelpers.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Sonraki", tint = theme.textPrimary)
                }
            }
        }

        // Alt satir: 5 Hizli Kisayol
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ShortcutButton("Radyo", Icons.Default.Radio, theme, Modifier.weight(1f)) {
                SystemHelpers.launchFirstAvailable(
                    context,
                    listOf("com.ts.MainUI", "com.tw.radio", "com.syu.radio", "com.android.fmradio"),
                    "T10 Radyo uygulaması bulunamadı"
                )
            }
            ShortcutButton("YT Music", Icons.Default.PlayCircle, theme, Modifier.weight(1f)) {
                SystemHelpers.launchFirstAvailable(
                    context,
                    listOf("com.google.android.apps.youtube.music", "com.google.android.youtube"),
                    "YouTube Music yüklü değil"
                )
            }
            ShortcutButton("Telefon", Icons.Default.Phone, theme, Modifier.weight(1f)) {
                SystemHelpers.launchFirstAvailable(
                    context,
                    listOf("com.tw.bt", "com.syu.bt", "com.android.dialer", "com.google.android.dialer"),
                    "Bluetooth Telefon uygulaması bulunamadı"
                )
            }
            ShortcutButton("Ses / EQ", Icons.Default.Equalizer, theme, Modifier.weight(1f)) {
                SystemHelpers.launchFirstAvailable(
                    context,
                    listOf("com.tw.eq", "com.syu.eq", "com.ts.eq", "com.android.settings"),
                    "EQ/DSP uygulaması bulunamadı"
                )
            }
            ShortcutButton("Uyg.", Icons.Default.Apps, theme, Modifier.weight(1f)) {
                onOpenApps()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AstraJHvacBar(
    theme: LauncherTheme,
    onPickHvacApp: () -> Unit
) {
    val context = LocalContext.current
    var leftTemp by remember { mutableStateOf(21.5f) }
    var rightTemp by remember { mutableStateOf(22.0f) }
    var fanLevel by remember { mutableStateOf(3) }
    var acOn by remember { mutableStateOf(true) }
    var dualZone by remember { mutableStateOf(true) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        color = theme.cardBg,
        border = BorderStroke(1.dp, theme.border),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Sol bolge sicaklik
            TempControlBlock(
                label = "SÜRÜCÜ",
                temp = leftTemp,
                theme = theme,
                onDec = { leftTemp = (leftTemp - 0.5f).coerceAtLeast(16f); SystemHelpers.openHvacApp(context) },
                onInc = { leftTemp = (leftTemp + 0.5f).coerceAtMost(29f); SystemHelpers.openHvacApp(context) }
            )

            // Orta: Fan + A/C + Dual + CANBUS Koprusu (Uzun bas -> Klima uygulamasi sec)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (acOn) theme.accent else Color(0xFF252E3D))
                            .combinedClickable(
                                onClick = {
                                    acOn = !acOn
                                    SystemHelpers.openHvacApp(context)
                                },
                                onLongClick = onPickHvacApp
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("A/C", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (dualZone) Color(0xFF253549) else Color(0xFF1B222D))
                            .clickable { dualZone = !dualZone }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(if (dualZone) "DUAL" else "MONO", color = theme.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Fan seviyesi
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "−",
                        color = theme.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { fanLevel = (fanLevel - 1).coerceAtLeast(0); SystemHelpers.openHvacApp(context) }
                            .padding(horizontal = 6.dp)
                    )
                    Text("🌀 FAN $fanLevel", color = theme.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "+",
                        color = theme.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { fanLevel = (fanLevel + 1).coerceAtMost(7); SystemHelpers.openHvacApp(context) }
                            .padding(horizontal = 6.dp)
                    )
                }
            }

            // Sag bolge sicaklik
            TempControlBlock(
                label = if (dualZone) "YOLCU" else "ORTAK",
                temp = if (dualZone) rightTemp else leftTemp,
                theme = theme,
                onDec = {
                    if (dualZone) rightTemp = (rightTemp - 0.5f).coerceAtLeast(16f)
                    else leftTemp = (leftTemp - 0.5f).coerceAtLeast(16f)
                    SystemHelpers.openHvacApp(context)
                },
                onInc = {
                    if (dualZone) rightTemp = (rightTemp + 0.5f).coerceAtMost(29f)
                    else leftTemp = (leftTemp + 0.5f).coerceAtMost(29f)
                    SystemHelpers.openHvacApp(context)
                }
            )
        }
    }
}

@Composable
private fun TempControlBlock(
    label: String,
    temp: Float,
    theme: LauncherTheme,
    onDec: () -> Unit,
    onInc: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = theme.textSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "▼",
                color = Color(0xFF60A5FA),
                fontSize = 16.sp,
                modifier = Modifier.clickable { onDec() }.padding(4.dp)
            )
            Text(
                text = "${"%.1f".format(temp)}°",
                color = theme.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                "▲",
                color = Color(0xFFF87171),
                fontSize = 16.sp,
                modifier = Modifier.clickable { onInc() }.padding(4.dp)
            )
        }
    }
}

@Composable
private fun ShortcutButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    theme: LauncherTheme,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x55000000))
            .border(1.dp, theme.border, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = theme.textPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = theme.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SmallChipButton(
    text: String,
    theme: LauncherTheme,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlight) theme.accent else Color(0xCC0D121A),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (highlight) theme.accent else theme.border),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TabPill(
    text: String,
    active: Boolean,
    theme: LauncherTheme,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) theme.accent else Color(0x44000000))
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (active) Color.White else theme.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AppPickerDialog(
    title: String,
    apps: List<InstalledApp>,
    theme: LauncherTheme,
    onDismiss: () -> Unit,
    onSelect: (InstalledApp) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.cardBg,
        titleContentColor = theme.textPrimary,
        textContentColor = theme.textSecondary,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.height(380.dp)) {
                items(apps) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(app) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, color = theme.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(app.packageName, color = theme.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = theme.accent)
                    }
                    HorizontalDivider(color = theme.border)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat", color = theme.accent)
            }
        }
    )
}
