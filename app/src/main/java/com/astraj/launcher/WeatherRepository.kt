package com.astraj.launcher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HourlyForecast(
    val timeLabel: String,
    val tempC: Int,
    val icon: String
)

data class DailyForecast(
    val dayLabel: String,
    val minC: Int,
    val maxC: Int,
    val icon: String
)

data class WeatherData(
    val city: String = "Mersin • Merkez",
    val source: String = "MGM",
    val tempC: Int = 18,
    val conditionText: String = "Yükleniyor...",
    val icon: String = "⛅",
    val humidity: Int = 60,
    val windKmh: Int = 12,
    val pressureHpa: Int = 1015,
    val updatedAt: String = "--:--",
    val hourly: List<HourlyForecast> = emptyList(),
    val daily: List<DailyForecast> = emptyList()
)

object WeatherRepository {

    // Mersin Merkez MGM istasyon/merkez kodu: 93301
    private const val MGM_MERKEZ_ID = "93301"
    private const val MERSIN_LAT = 36.8121
    private const val MERSIN_LON = 34.6415

    suspend fun fetchMersinWeather(): WeatherData = withContext(Dispatchers.IO) {
        val nowStr = SimpleDateFormat("HH:mm", Locale("tr", "TR")).format(Date())
        // 1. Oncelikle Devlet Meteoroloji Genel Mudurlugu (MGM) servisini dene
        try {
            val mgmData = fetchFromMgm(nowStr)
            if (mgmData != null) return@withContext mgmData
        } catch (_: Exception) {
            // MGM baglanti veya baslik engeli olursa sessizce Open-Meteo yedegine gec
        }

        // 2. Yedek servis: Open-Meteo (ucretsiz, anahtarsiz, kesintisiz)
        try {
            val fallback = fetchFromOpenMeteo(nowStr)
            if (fallback != null) return@withContext fallback
        } catch (_: Exception) {
        }

        WeatherData(
            city = "Mersin • Merkez",
            source = "Çevrimdışı",
            tempC = 18,
            conditionText = "İnternet bekleniyor",
            icon = "⛅",
            updatedAt = nowStr
        )
    }

    private fun httpGet(urlStr: String, mgmHeaders: Boolean = false): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36")
            if (mgmHeaders) {
                setRequestProperty("Origin", "https://www.mgm.gov.tr")
                setRequestProperty("Referer", "https://www.mgm.gov.tr/")
                setRequestProperty("Accept", "application/json")
            }
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                throw RuntimeException("HTTP ${conn.responseCode}")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFromMgm(nowStr: String): WeatherData? {
        val currentRaw = httpGet(
            "https://servis.mgm.gov.tr/web/sondurumlar?merkezid=$MGM_MERKEZ_ID",
            mgmHeaders = true
        )
        val arr = JSONArray(currentRaw)
        if (arr.length() == 0) return null
        val cur = arr.getJSONObject(0)

        val temp = cur.optDouble("sicaklik", Double.NaN)
        if (temp.isNaN() || temp < -50.0) return null

        val humidity = cur.optInt("nem", 60).takeIf { it in 0..100 } ?: 60
        val wind = cur.optDouble("ruzgarHiz", 10.0).toInt().coerceAtLeast(0)
        val pressure = cur.optDouble("aktuelBasinc", 1015.0).toInt().takeIf { it in 850..1100 } ?: 1015
        val hadiseCode = cur.optString("hadiseKodu", "PB")

        val hourlyList = mutableListOf<HourlyForecast>()
        try {
            val hourlyRaw = httpGet(
                "https://servis.mgm.gov.tr/web/tahminler/saatlik?istno=$MGM_MERKEZ_ID",
                mgmHeaders = true
            )
            val hArr = JSONArray(hourlyRaw)
            if (hArr.length() > 0) {
                val tahmin = hArr.getJSONObject(0).optJSONArray("tahmin")
                if (tahmin != null) {
                    for (i in 0 until minOf(6, tahmin.length())) {
                        val item = tahmin.getJSONObject(i)
                        val tStr = item.optString("tarih", "")
                        val hhmm = if (tStr.length >= 16) tStr.substring(11, 16) else "${(i + 1) * 3}:00"
                        hourlyList.add(
                            HourlyForecast(
                                timeLabel = hhmm,
                                tempC = item.optDouble("sicaklik", temp).toInt(),
                                icon = mgmCodeToEmoji(item.optString("hadise", hadiseCode))
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        val dailyList = mutableListOf<DailyForecast>()
        try {
            val dailyRaw = httpGet(
                "https://servis.mgm.gov.tr/web/tahminler/gunluk?istno=$MGM_MERKEZ_ID",
                mgmHeaders = true
            )
            val dArr = JSONArray(dailyRaw)
            if (dArr.length() > 0) {
                val d = dArr.getJSONObject(0)
                val dayNames = listOf("Gün 1", "Gün 2", "Gün 3", "Gün 4", "Gün 5")
                for (i in 1..5) {
                    val dateStr = d.optString("tarihGun$i", "")
                    val label = parseTurkishDayShort(dateStr) ?: dayNames[i - 1]
                    dailyList.add(
                        DailyForecast(
                            dayLabel = label,
                            minC = d.optInt("enDusukGun$i", temp.toInt() - 4),
                            maxC = d.optInt("enYuksekGun$i", temp.toInt() + 2),
                            icon = mgmCodeToEmoji(d.optString("hadiseGun$i", hadiseCode))
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        return WeatherData(
            city = "Mersin • Merkez",
            source = "MGM",
            tempC = temp.toInt(),
            conditionText = mgmCodeToText(hadiseCode),
            icon = mgmCodeToEmoji(hadiseCode),
            humidity = humidity,
            windKmh = wind,
            pressureHpa = pressure,
            updatedAt = nowStr,
            hourly = hourlyList,
            daily = dailyList
        )
    }

    private fun fetchFromOpenMeteo(nowStr: String): WeatherData? {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$MERSIN_LAT&longitude=$MERSIN_LON" +
            "&current=temperature_2m,relative_humidity_2m,weather_code,surface_pressure,wind_speed_10m" +
            "&hourly=temperature_2m,weather_code&forecast_hours=12" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=5" +
            "&timezone=Europe%2FIstanbul"
        val raw = httpGet(url, mgmHeaders = false)
        val root = JSONObject(raw)
        val cur = root.getJSONObject("current")
        val temp = cur.getDouble("temperature_2m").toInt()
        val humidity = cur.optInt("relative_humidity_2m", 60)
        val wind = cur.optDouble("wind_speed_10m", 10.0).toInt()
        val pressure = cur.optDouble("surface_pressure", 1015.0).toInt()
        val code = cur.optInt("weather_code", 2)

        val hourlyList = mutableListOf<HourlyForecast>()
        val hObj = root.optJSONObject("hourly")
        if (hObj != null) {
            val times = hObj.getJSONArray("time")
            val temps = hObj.getJSONArray("temperature_2m")
            val codes = hObj.getJSONArray("weather_code")
            for (i in 0 until minOf(6, times.length())) {
                val idx = (i * 2).coerceAtMost(times.length() - 1)
                val t = times.getString(idx)
                val hhmm = if (t.length >= 16) t.substring(11, 16) else t
                hourlyList.add(
                    HourlyForecast(
                        timeLabel = hhmm,
                        tempC = temps.getDouble(idx).toInt(),
                        icon = wmoToEmoji(codes.getInt(idx))
                    )
                )
            }
        }

        val dailyList = mutableListOf<DailyForecast>()
        val dObj = root.optJSONObject("daily")
        if (dObj != null) {
            val dates = dObj.getJSONArray("time")
            val mins = dObj.getJSONArray("temperature_2m_min")
            val maxs = dObj.getJSONArray("temperature_2m_max")
            val codes = dObj.getJSONArray("weather_code")
            for (i in 0 until minOf(5, dates.length())) {
                dailyList.add(
                    DailyForecast(
                        dayLabel = parseTurkishDayShort(dates.getString(i)) ?: "G${i + 1}",
                        minC = mins.getDouble(i).toInt(),
                        maxC = maxs.getDouble(i).toInt(),
                        icon = wmoToEmoji(codes.getInt(i))
                    )
                )
            }
        }

        return WeatherData(
            city = "Mersin • Merkez",
            source = "Open-Meteo",
            tempC = temp,
            conditionText = wmoToText(code),
            icon = wmoToEmoji(code),
            humidity = humidity,
            windKmh = wind,
            pressureHpa = pressure,
            updatedAt = nowStr,
            hourly = hourlyList,
            daily = dailyList
        )
    }

    private fun parseTurkishDayShort(isoDate: String): String? {
        return try {
            val clean = isoDate.take(10)
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(clean) ?: return null
            SimpleDateFormat("EEE", Locale("tr", "TR")).format(date)
        } catch (_: Exception) {
            null
        }
    }

    private fun mgmCodeToText(code: String): String = when (code.uppercase()) {
        "A" -> "Açık"
        "AB" -> "Az Bulutlu"
        "PB" -> "Parçalı Bulutlu"
        "CB" -> "Çok Bulutlu"
        "HY", "Y", "KY" -> "Yağmurlu"
        "SY", "KSY", "MSY" -> "Sağanak Yağışlı"
        "GSY" -> "Gökgürültülü Sağanak"
        "SIS", "PUS" -> "Sisli / Puslu"
        "R" -> "Rüzgarlı"
        else -> "Parçalı Bulutlu"
    }

    private fun mgmCodeToEmoji(code: String): String = when (code.uppercase()) {
        "A" -> "☀️"
        "AB" -> "🌤️"
        "PB" -> "⛅"
        "CB" -> "☁️"
        "HY", "Y", "KY", "SY", "KSY", "MSY" -> "🌧️"
        "GSY" -> "⛈️"
        "SIS", "PUS" -> "🌫️"
        "R" -> "💨"
        else -> "⛅"
    }

    private fun wmoToText(code: Int): String = when (code) {
        0 -> "Açık"
        1, 2 -> "Parçalı Bulutlu"
        3 -> "Çok Bulutlu"
        45, 48 -> "Sisli"
        in 51..67, in 80..82 -> "Yağmurlu"
        in 95..99 -> "Gökgürültülü"
        else -> "Parçalı Bulutlu"
    }

    private fun wmoToEmoji(code: Int): String = when (code) {
        0 -> "☀️"
        1 -> "🌤️"
        2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 95..99 -> "⛈️"
        else -> "⛅"
    }
}
