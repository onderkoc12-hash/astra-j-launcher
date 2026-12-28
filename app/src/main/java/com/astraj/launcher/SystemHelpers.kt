package com.astraj.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast

data class InstalledApp(
    val label: String,
    val packageName: String
)

object SystemHelpers {

    fun sendMediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    fun launchPackage(context: Context, packageName: String): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun launchFirstAvailable(context: Context, candidates: List<String>, fallbackMsg: String) {
        for (pkg in candidates) {
            if (launchPackage(context, pkg)) return
        }
        Toast.makeText(context, fallbackMsg, Toast.LENGTH_SHORT).show()
    }

    fun launchGoogleMapsNavigation(context: Context, query: String) {
        val uri = Uri.parse("google.navigation:q=${Uri.encode(query)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(webIntent)
            } catch (_: Exception) {
                Toast.makeText(context, "Google Haritalar bulunamadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openHvacApp(context: Context) {
        val saved = LauncherPrefs.loadHvacPackage(context)
        if (!saved.isNullOrBlank() && launchPackage(context, saved)) return

        // Topway TS10 / Srnubi T10 cihazlarda yaygin klima/CANBUS paket adlari
        val candidates = listOf(
            "com.tw.air",
            "com.ts.MainUI",
            "com.syu.canbus",
            "com.car.ac",
            "com.qf.aircondition",
            "com.android.aircondition",
            "com.topway.air"
        )
        for (pkg in candidates) {
            if (launchPackage(context, pkg)) return
        }
        Toast.makeText(
            context,
            "Klima uygulaması eşleştirilmedi. A/C butonuna uzun basıp listeden T10 Klima/Araç uygulamasını seçin.",
            Toast.LENGTH_LONG
        ).show()
    }

    fun getInstalledApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val list = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return list
            .map {
                InstalledApp(
                    label = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}
