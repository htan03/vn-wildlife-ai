package org.vnwildlife.vn_wildlife_frontend

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var cancelLocationRequest: (() -> Unit)? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val authStorage = AuthSessionStorage(applicationContext)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "vn_wildlife/auth_session")
            .setMethodCallHandler { call, result ->
                try {
                    when (call.method) {
                        "read" -> result.success(authStorage.read())
                        "write" -> {
                            authStorage.write(call.arguments as String)
                            result.success(null)
                        }
                        "clear" -> {
                            authStorage.clear()
                            result.success(null)
                        }
                        else -> result.notImplemented()
                    }
                } catch (_: Exception) {
                    result.error("AUTH_STORAGE", "Không truy cập được vùng lưu phiên.", null)
                }
            }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "vn_wildlife/capture_location")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "getFreshLocation" -> getFreshLocation(result)
                    else -> result.notImplemented()
                }
            }
    }

    private fun getFreshLocation(result: MethodChannel.Result) {
        cancelLocationRequest?.invoke()
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        // Khi demo trên máy ảo, chờ GPS nhận điểm Set Location thay vì lấy fused trả sớm.
        val debugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val emulatorGpsOnly = debugBuild && (Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        if (!fine && (emulatorGpsOnly || !coarse)) {
            result.success(null)
            return
        }

        val manager = getSystemService(LocationManager::class.java)
        if (manager == null) {
            result.success(null)
            return
        }
        val handler = Handler(Looper.getMainLooper())
        val startedAt = SystemClock.elapsedRealtimeNanos()
        var completed = false
        lateinit var listener: LocationListener
        lateinit var timeout: Runnable

        fun finish(location: Location?) {
            if (completed) return
            completed = true
            cancelLocationRequest = null
            handler.removeCallbacks(timeout)
            manager.removeUpdates(listener)
            result.success(location?.let {
                mapOf(
                    "latitude" to it.latitude,
                    "longitude" to it.longitude,
                    "accuracyMeters" to if (it.hasAccuracy()) it.accuracy.toDouble() else null,
                    "recordedAtMillis" to it.time,
                )
            })
        }

        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                // Bỏ qua tọa độ cũ được provider phát lại từ bộ nhớ đệm.
                if (location.elapsedRealtimeNanos >= startedAt && location.time > 0) {
                    finish(location)
                }
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Chỉ dùng cho các phiên bản Android cũ.")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        timeout = Runnable { finish(null) }
        cancelLocationRequest = { finish(null) }

        val providers = manager.getProviders(true).filter { provider ->
            when (provider) {
                LocationManager.GPS_PROVIDER -> fine
                LocationManager.NETWORK_PROVIDER, "fused" -> !emulatorGpsOnly
                else -> false
            }
        }
        var requested = false
        for (provider in providers) {
            try {
                manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                requested = true
            } catch (_: SecurityException) {
                // Quyền có thể bị thu hồi giữa lúc kiểm tra và đăng ký.
            } catch (_: IllegalArgumentException) {
                // Provider có thể biến mất khi người dùng tắt dịch vụ vị trí.
            }
        }
        if (requested) handler.postDelayed(timeout, 4800L) else finish(null)
    }

    override fun onDestroy() {
        cancelLocationRequest?.invoke()
        super.onDestroy()
    }
}
