package com.astraj.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var locationManager: LocationManager? = null
    private val currentLat = mutableStateOf(36.8000)
    private val currentLon = mutableStateOf(34.6333)
    private val currentSpeedKmh = mutableStateOf(0)
    private val maxSpeedKmh = mutableStateOf(0)
    private val avgSpeedKmh = mutableStateOf(0)
    private val tripKm = mutableStateOf(0f)
    private val odoKm = mutableStateOf(128450f)
    private val driveSeconds = mutableStateOf(0L)

    private var lastLocation: Location? = null
    private var speedSum = 0L
    private var speedSamples = 0L

    private val locationListener = LocationListener { loc ->
        currentLat.value = loc.latitude
        currentLon.value = loc.longitude

        val spd = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt().coerceAtLeast(0) else 0
        currentSpeedKmh.value = spd
        if (spd > maxSpeedKmh.value) maxSpeedKmh.value = spd
        if (spd > 2) {
            speedSum += spd
            speedSamples++
            avgSpeedKmh.value = (speedSum / speedSamples).toInt()
        }

        val prev = lastLocation
        if (prev != null) {
            val distMeters = prev.distanceTo(loc)
            if (distMeters in 2f..500f) {
                val addKm = distMeters / 1000f
                tripKm.value += addKm
                odoKm.value += addKm
                LauncherPrefs.saveTripKm(this, tripKm.value)
                LauncherPrefs.saveOdoKm(this, odoKm.value)
            }
        }
        lastLocation = loc
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            startGpsUpdates()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tripKm.value = LauncherPrefs.loadTripKm(this)
        odoKm.value = LauncherPrefs.loadOdoKm(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        requestLocationPermissionIfNeeded()

        setContent {
            AstraJLauncherScreen(
                lat = currentLat.value,
                lon = currentLon.value,
                speedKmh = currentSpeedKmh.value,
                maxSpeed = maxSpeedKmh.value,
                avgSpeed = avgSpeedKmh.value,
                tripKm = tripKm.value,
                odoKm = odoKm.value,
                driveSeconds = driveSeconds.value,
                onTickDriveSecond = {
                    if (currentSpeedKmh.value > 2) driveSeconds.value += 1L
                },
                onResetTrip = {
                    tripKm.value = 0f
                    maxSpeedKmh.value = 0
                    avgSpeedKmh.value = 0
                    speedSum = 0L
                    speedSamples = 0L
                    driveSeconds.value = 0L
                    LauncherPrefs.saveTripKm(this, 0f)
                    Toast.makeText(this, "Trip A sıfırlandı", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    private fun requestLocationPermissionIfNeeded() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED) {
            startGpsUpdates()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsUpdates() {
        try {
            locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, locationListener)
        } catch (_: Exception) {
        }
        try {
            locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, locationListener)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
    }
}

@Composable
fun AstraJLauncherScreen(
    lat: Double,
    lon: Double,
    speedKmh: Int,
    maxSpeed: Int,
    avgSpeed: Int,
    tripKm: Float,
    odoKm: Float,
    driveSeconds: Long,
    onTickDriveSecond: () -> Unit,
    onResetTrip: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var theme by remember { mutableStateOf(LauncherPrefs.loadTheme(context)) }
    var cells by remember { mutableStateOf(LauncherPrefs.loadLayout(context)) }
    var editMode by remember { mutableStateOf(false) }
    var speedLimit by remember { mutableStateOf(LauncherPrefs.loadSpeedLimit(context)) }

    var weather by remember { mutableStateOf(WeatherData()) }
    var weatherLoading by remember { mutableStateOf(false) }

    var showAppsDrawer by remember { mutableStateOf(false) }
    var showHvacPicker by remember { mutableStateOf(false) }
    val installedApps = remember(showAppsDrawer, showHvacPicker) {
        if (showAppsDrawer || showHvacPicker) SystemHelpers.getInstalledApps(context) else emptyList()
    }

    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = SimpleDateFormat("HH:mm • dd MMM EEE", Locale("tr", "TR")).format(Date())
            onTickDriveSecond()
            delay(1000L)
        }
    }

    fun refreshWeather() {
        scope.launch {
            weatherLoading = true
            weather = WeatherRepository.fetchMersinWeather()
            weatherLoading = false
        }
    }

    // Acilista ve her 15 dakikada bir MGM Mersin hava durumunu guncelle
    LaunchedEffect(Unit) {
        while (true) {
            refreshWeather()
            delay(15 * 60 * 1000L)
        }
    }

    fun updateCell(updated: WidgetCell) {
        val next = cells.map { if (it.type == updated.type) updated else it }
        cells = next
        LauncherPrefs.saveLayout(context, next)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.bg)
    ) {
        // Ust Durum & Kontrol Cubugu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ASTRA J", color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.Black)
                Text(clockText, color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TopPillButton(
                    text = theme.label.split(" ").first(),
                    active = false,
                    theme = theme
                ) {
                    val entries = LauncherTheme.entries
                    val next = entries[(entries.indexOf(theme) + 1) % entries.size]
                    theme = next
                    LauncherPrefs.saveTheme(context, next)
                }

                TopPillButton(
                    text = if (editMode) "✓ Bitti" else "✎ Düzenle",
                    active = editMode,
                    theme = theme
                ) {
                    editMode = !editMode
                }

                if (editMode) {
                    TopPillButton(text = "↺ Sıfırla", active = false, theme = theme) {
                        cells = GridDefaults.defaultLayout()
                        LauncherPrefs.saveLayout(context, cells)
                    }
                }
            }
        }

        // 6x8 Ozellestirilebilir Izgara Alani
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val gap = 8.dp
            val cellW = (maxWidth - gap * (GridDefaults.COLS - 1)) / GridDefaults.COLS
            val cellH = (maxHeight - gap * (GridDefaults.ROWS - 1)) / GridDefaults.ROWS

            cells.forEach { cell ->
                val x = (cellW + gap) * cell.col
                val y = (cellH + gap) * cell.row
                val w = cellW * cell.colSpan + gap * (cell.colSpan - 1)
                val h = cellH * cell.rowSpan + gap * (cell.rowSpan - 1)

                Surface(
                    modifier = Modifier
                        .offset(x = x, y = y)
                        .size(width = w, height = h),
                    color = theme.cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (editMode) 2.dp else 1.dp,
                        color = if (editMode) theme.accent else theme.border
                    )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (cell.type) {
                            WidgetType.MAP -> MapWidgetContent(theme, lat, lon, speedKmh)
                            WidgetType.SPEED -> SpeedometerWidgetContent(
                                theme = theme,
                                speedKmh = speedKmh,
                                speedLimit = speedLimit,
                                tripKm = tripKm,
                                odoKm = odoKm,
                                maxSpeed = maxSpeed,
                                avgSpeed = avgSpeed,
                                driveSeconds = driveSeconds,
                                onCycleSpeedLimit = {
                                    val opts = listOf(50, 70, 90, 110, 120)
                                    val next = opts[(opts.indexOf(speedLimit) + 1) % opts.size]
                                    speedLimit = next
                                    LauncherPrefs.saveSpeedLimit(context, next)
                                },
                                onResetTrip = onResetTrip
                            )
                            WidgetType.WEATHER -> WeatherWidgetContent(
                                theme = theme,
                                weather = weather,
                                isLoading = weatherLoading,
                                onRefresh = { refreshWeather() }
                            )
                            WidgetType.MEDIA -> MediaAndShortcutsWidgetContent(
                                theme = theme,
                                onOpenApps = { showAppsDrawer = true }
                            )
                        }

                        // Duzenle Modu: Dokunmatik tasima ve boyutlandirma kontrol katmani
                        if (editMode) {
                            EditOverlayControls(
                                cell = cell,
                                theme = theme,
                                onChange = { updateCell(it) }
                            )
                        }
                    }
                }
            }
        }

        // En Alt Sabit Astra J Klima Bari (Eski Bluetooth barinin yerine)
        AstraJHvacBar(
            theme = theme,
            onPickHvacApp = { showHvacPicker = true }
        )
    }

    if (showAppsDrawer) {
        AppPickerDialog(
            title = "Tüm Uygulamalar",
            apps = installedApps,
            theme = theme,
            onDismiss = { showAppsDrawer = false },
            onSelect = { app ->
                showAppsDrawer = false
                SystemHelpers.launchPackage(context, app.packageName)
            }
        )
    }

    if (showHvacPicker) {
        AppPickerDialog(
            title = "T10 Klima (A/C) Uygulamasını Seç",
            apps = installedApps,
            theme = theme,
            onDismiss = { showHvacPicker = false },
            onSelect = { app ->
                showHvacPicker = false
                LauncherPrefs.saveHvacPackage(context, app.packageName)
                Toast.makeText(context, "Klima barı eşleştirildi: ${app.label}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun EditOverlayControls(
    cell: WidgetCell,
    theme: LauncherTheme,
    onChange: (WidgetCell) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA080C12))
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(cell.type.title, color = theme.accent, fontSize = 13.sp, fontWeight = FontWeight.Black)

            // Tasima yon tuslari
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditChip("◀") {
                    if (cell.col > 0) onChange(cell.copy(col = cell.col - 1))
                }
                EditChip("▲") {
                    if (cell.row > 0) onChange(cell.copy(row = cell.row - 1))
                }
                EditChip("▼") {
                    if (cell.row + cell.rowSpan < GridDefaults.ROWS) onChange(cell.copy(row = cell.row + 1))
                }
                EditChip("▶") {
                    if (cell.col + cell.colSpan < GridDefaults.COLS) onChange(cell.copy(col = cell.col + 1))
                }
            }

            // Genislik / Yukseklik boyutlandirma
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditChip("G-") {
                    if (cell.colSpan > 2) onChange(cell.copy(colSpan = cell.colSpan - 1))
                }
                EditChip("G+") {
                    if (cell.col + cell.colSpan < GridDefaults.COLS) onChange(cell.copy(colSpan = cell.colSpan + 1))
                }
                EditChip("Y-") {
                    if (cell.rowSpan > 1) onChange(cell.copy(rowSpan = cell.rowSpan - 1))
                }
                EditChip("Y+") {
                    if (cell.row + cell.rowSpan < GridDefaults.ROWS) onChange(cell.copy(rowSpan = cell.rowSpan + 1))
                }
            }
        }
    }
}

@Composable
private fun EditChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1F2937))
            .border(1.dp, Color(0xFF4B5563), RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TopPillButton(
    text: String,
    active: Boolean,
    theme: LauncherTheme,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) theme.accent else theme.cardBg)
            .border(1.dp, if (active) theme.accent else theme.border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = if (active) Color.White else theme.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
