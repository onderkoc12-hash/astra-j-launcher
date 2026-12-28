package com.astraj.launcher

import android.content.Context
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

enum class LauncherTheme(
    val id: String,
    val label: String,
    val bg: Color,
    val cardBg: Color,
    val border: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color
) {
    OEM(
        id = "oem",
        label = "OEM Antrasit",
        bg = Color(0xFF0A0D12),
        cardBg = Color(0xFF141922),
        border = Color(0xFF252E3D),
        accent = Color(0xFF3B82F6),
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8)
    ),
    OPC(
        id = "opc",
        label = "OPC Kırmızı",
        bg = Color(0xFF0D0A0B),
        cardBg = Color(0xFF191315),
        border = Color(0xFF362226),
        accent = Color(0xFFEF4444),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFFA1A1AA)
    ),
    ICE(
        id = "ice",
        label = "Buz Mavisi",
        bg = Color(0xFF081018),
        cardBg = Color(0xFF101D2A),
        border = Color(0xFF1E374D),
        accent = Color(0xFF06B6D4),
        textPrimary = Color(0xFFECFEFF),
        textSecondary = Color(0xFF93C5FD)
    );

    companion object {
        fun fromId(id: String?): LauncherTheme = entries.firstOrNull { it.id == id } ?: OEM
    }
}

enum class WidgetType(val id: String, val title: String) {
    MAP("map", "Harita"),
    SPEED("speed", "Hız / Yol"),
    WEATHER("weather", "MGM Hava"),
    MEDIA("media", "Medya & Kısayol")
}

data class WidgetCell(
    val type: WidgetType,
    val col: Int,     // 0..5
    val row: Int,     // 0..7
    val colSpan: Int, // 1..6
    val rowSpan: Int  // 1..8
)

object GridDefaults {
    const val COLS = 6
    const val ROWS = 8

    fun defaultLayout(): List<WidgetCell> = listOf(
        WidgetCell(WidgetType.MAP, col = 0, row = 0, colSpan = 6, rowSpan = 3),
        WidgetCell(WidgetType.SPEED, col = 0, row = 3, colSpan = 3, rowSpan = 3),
        WidgetCell(WidgetType.WEATHER, col = 3, row = 3, colSpan = 3, rowSpan = 3),
        WidgetCell(WidgetType.MEDIA, col = 0, row = 6, colSpan = 6, rowSpan = 2)
    )
}

object LauncherPrefs {
    private const val PREF_NAME = "astraj_launcher_prefs"

    fun saveLayout(context: Context, cells: List<WidgetCell>) {
        val arr = JSONArray()
        cells.forEach { cell ->
            arr.put(JSONObject().apply {
                put("type", cell.type.id)
                put("col", cell.col)
                put("row", cell.row)
                put("colSpan", cell.colSpan)
                put("rowSpan", cell.rowSpan)
            })
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("grid_layout", arr.toString()).apply()
    }

    fun loadLayout(context: Context): List<WidgetCell> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("grid_layout", null) ?: return GridDefaults.defaultLayout()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<WidgetCell>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = WidgetType.entries.firstOrNull { it.id == o.getString("type") } ?: continue
                result.add(
                    WidgetCell(
                        type = type,
                        col = o.getInt("col").coerceIn(0, GridDefaults.COLS - 1),
                        row = o.getInt("row").coerceIn(0, GridDefaults.ROWS - 1),
                        colSpan = o.getInt("colSpan").coerceIn(1, GridDefaults.COLS),
                        rowSpan = o.getInt("rowSpan").coerceIn(1, GridDefaults.ROWS)
                    )
                )
            }
            if (result.size == WidgetType.entries.size) result else GridDefaults.defaultLayout()
        } catch (_: Exception) {
            GridDefaults.defaultLayout()
        }
    }

    fun saveTheme(context: Context, theme: LauncherTheme) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("theme", theme.id).apply()
    }

    fun loadTheme(context: Context): LauncherTheme {
        val id = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("theme", "oem")
        return LauncherTheme.fromId(id)
    }

    fun saveTripKm(context: Context, km: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putFloat("trip_km", km).apply()
    }

    fun loadTripKm(context: Context): Float =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getFloat("trip_km", 0f)

    fun saveOdoKm(context: Context, km: Float) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putFloat("odo_km", km).apply()
    }

    fun loadOdoKm(context: Context): Float =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getFloat("odo_km", 128450f)

    fun saveSpeedLimit(context: Context, limit: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putInt("speed_limit", limit).apply()
    }

    fun loadSpeedLimit(context: Context): Int =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt("speed_limit", 70)

    fun saveHvacPackage(context: Context, pkg: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("hvac_pkg", pkg).apply()
    }

    fun loadHvacPackage(context: Context): String? =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString("hvac_pkg", null)
}
