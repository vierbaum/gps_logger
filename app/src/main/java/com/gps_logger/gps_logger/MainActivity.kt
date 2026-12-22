package com.gps_logger.gps_logger

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gps_logger.gps_logger.ui.theme.Gps_loggerTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Gps_loggerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    LoggerScreen(Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private val PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.POST_NOTIFICATIONS
)

private fun Context.hasPermission(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun LoggerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isRunning by LocationService.isRunning.collectAsState()
    val lastSaved by LocationService.lastSaved.collectAsState()
    val lastDiscardedAt by LocationService.lastDiscardedAt.collectAsState()
    LaunchedEffect(Unit) { LocationService.restoreLastSaved(context) }
    var permissionDenied by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }

    // Background location only lets Android restart the service after killing it, so logging
    // starts whether or not it was granted.
    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        LocationService.start(context)
    }

    // Already granted permissions are returned immediately without showing a dialog.
    // Logging also works without the notification permission, so only location is checked.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        permissionDenied = !granted
        if (granted) {
            // Android requires background location to be requested separately, after this one.
            if (context.hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                LocationService.start(context)
            } else {
                showBackgroundDialog = true
            }
        }
    }

    if (showBackgroundDialog) {
        AlertDialog(
            onDismissRequest = { showBackgroundDialog = false },
            title = { Text(stringResource(R.string.background_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.background_text,
                        context.packageManager.backgroundPermissionOptionLabel
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBackgroundDialog = false
                        backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                ) {
                    Text(stringResource(R.string.background_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBackgroundDialog = false
                        LocationService.start(context)
                    }
                ) {
                    Text(stringResource(R.string.background_skip))
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(if (isRunning) R.string.status_running else R.string.status_stopped))
        Button(
            onClick = {
                if (isRunning) LocationService.stop(context)
                else permissionLauncher.launch(PERMISSIONS)
            }
        ) {
            Text(stringResource(if (isRunning) R.string.stop else R.string.start))
        }
        LastUpdate(lastSaved, lastDiscardedAt)
        if (permissionDenied) {
            Text(
                text = stringResource(R.string.permission_needed),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun LastUpdate(lastSaved: SavedPosition?, lastDiscardedAt: Long?) {
    Text(
        text = if (lastSaved == null) {
            stringResource(R.string.nothing_saved)
        } else {
            stringResource(
                R.string.last_saved,
                String.format(Locale.US, "%.6f, %.6f", lastSaved.latitude, lastSaved.longitude),
                formatTime(lastSaved.timeMillis)
            )
        },
        textAlign = TextAlign.Center
    )
    if (lastDiscardedAt != null && (lastSaved == null || lastDiscardedAt > lastSaved.timeMillis)) {
        Text(
            text = stringResource(R.string.last_discarded, formatTime(lastDiscardedAt)),
            textAlign = TextAlign.Center
        )
    }
}

/** Date and time in the phone's timezone and language. */
private fun formatTime(timeMillis: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(timeMillis))
