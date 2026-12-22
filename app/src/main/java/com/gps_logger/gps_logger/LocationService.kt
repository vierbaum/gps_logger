package com.gps_logger.gps_logger

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException

/** Foreground service that saves the position every second, independent of the UI. */
class LocationService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var csvLogger: CsvLogger
    private lateinit var exclusions: List<Exclusion>

    /** Location callbacks run here, to keep file access off the main thread. */
    private val locationThread = HandlerThread("location")

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (location in result.locations) {
                if (exclusions.any { it.contains(location.latitude, location.longitude) }) {
                    Log.i(TAG, "Location discarded: inside an exclusion")
                    _lastDiscardedAt.value = System.currentTimeMillis()
                    continue
                }
                Log.i(
                    TAG,
                    "lat=${location.latitude} lon=${location.longitude} " +
                        "accuracy=${location.accuracy}m altitude=${location.altitude}m " +
                        "speed=${location.speed}m/s time=${location.time}"
                )
                save(location)
            }
        }
    }

    private fun save(location: Location) {
        val now = System.currentTimeMillis()
        try {
            csvLogger.append(
                timeMillis = now,
                latitude = location.latitude,
                longitude = location.longitude,
                altitude = if (location.hasAltitude()) location.altitude else null,
                accuracy = if (location.hasAccuracy()) location.accuracy else null,
                velocity = if (location.hasSpeed()) location.speed else null
            )
            _lastSaved.value = SavedPosition(now, location.latitude, location.longitude)
        } catch (e: IOException) {
            // Keep running, so logging continues once e.g. storage space is available again.
            Log.e(TAG, "Could not save location", e)
        }
    }

    private fun loadExclusions(): List<Exclusion> = try {
        Exclusion.parse(assets.open(Exclusion.ASSET_NAME).bufferedReader().use { it.readText() })
    } catch (e: FileNotFoundException) {
        Log.w(TAG, "No ${Exclusion.ASSET_NAME} in this build, all positions are saved")
        emptyList()
    }

    override fun onCreate() {
        super.onCreate()
        csvLogger = CsvLogger.create(this)
        exclusions = loadExclusions()
        locationThread.start()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        // Keeps the CPU awake so updates still arrive every second with the screen off.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gps_logger:location")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (_isRunning.value) return START_STICKY

        try {
            startForeground(
                NOTIFICATION_ID,
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            startLocationUpdates()
        } catch (e: RuntimeException) {
            // SecurityException: location permission is missing, or Android restarted us in the
            // background without ACCESS_BACKGROUND_LOCATION.
            // ForegroundServiceStartNotAllowedException: background start was refused.
            Log.e(TAG, "Could not start location logging", e)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    // The permission is requested in MainActivity; a SecurityException is handled by the caller.
    // The wake lock has no timeout on purpose: it is held until the user stops logging.
    @SuppressLint("MissingPermission", "WakelockTimeout")
    private fun startLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, INTERVAL_MS)
            .setMinUpdateIntervalMillis(INTERVAL_MS)
            .build()
        fusedLocationClient
            .requestLocationUpdates(request, locationCallback, locationThread.looper)
            .addOnFailureListener { e ->
                Log.e(TAG, "Requesting location updates failed", e)
                stopSelf()
            }
        wakeLock.acquire()
        _isRunning.value = true
        Log.i(TAG, "Location logging started")
    }

    override fun onDestroy() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
        locationThread.quitSafely()
        if (wakeLock.isHeld) wakeLock.release()
        _isRunning.value = false
        Log.i(TAG, "Location logging stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_location)
            .setContentTitle(getString(R.string.notification_title))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "GpsLogger"
        private const val CHANNEL_ID = "location"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 1000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastSaved = MutableStateFlow<SavedPosition?>(null)
        val lastSaved: StateFlow<SavedPosition?> = _lastSaved.asStateFlow()

        private val _lastDiscardedAt = MutableStateFlow<Long?>(null)
        val lastDiscardedAt: StateFlow<Long?> = _lastDiscardedAt.asStateFlow()

        /** Loads the last position from the CSV files, unless this process already saved one. */
        suspend fun restoreLastSaved(context: Context) = withContext(Dispatchers.IO) {
            if (_lastSaved.value != null) return@withContext
            try {
                _lastSaved.compareAndSet(null, CsvLogger.create(context).readLast())
            } catch (e: IOException) {
                Log.e(TAG, "Could not read the last position", e)
            }
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, LocationService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationService::class.java))
        }
    }
}
