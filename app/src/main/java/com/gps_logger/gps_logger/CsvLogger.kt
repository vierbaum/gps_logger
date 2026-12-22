package com.gps_logger.gps_logger

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

/** A position as it was written to the CSV file. */
data class SavedPosition(val timeMillis: Long, val latitude: Double, val longitude: Double)

/** Appends positions to one CSV file per day (yyyy-MM-dd.csv) in [directory]. */
class CsvLogger(private val directory: File) {

    /** Values that are null (not reported for this position) are left empty. */
    fun append(
        timeMillis: Long,
        latitude: Double,
        longitude: Double,
        altitude: Double?,
        accuracy: Float?,
        velocity: Float?
    ) {
        val date = Instant.ofEpochMilli(timeMillis).atOffset(DAY_OFFSET).toLocalDate()
        val file = File(directory, "$date.csv")
        val header = if (file.length() == 0L) HEADER else ""
        val row = listOf(timeMillis, latitude, longitude, altitude, accuracy, velocity)
            .joinToString(",") { it?.toString() ?: "" }
        // Opened and closed for each row, so nothing is lost if the process is killed.
        file.appendText("$header$row\n")
    }

    /** Returns the most recently written position, or null if there is none. */
    fun readLast(): SavedPosition? {
        // The names are ISO dates, so the newest file is the last one alphabetically.
        val newest = directory.listFiles { file -> FILE_NAME.matches(file.name) }
            ?.maxByOrNull { it.name }
            ?: return null
        return newest.useLines { lines -> lines.mapNotNull(::parseRow).lastOrNull() }
    }

    private fun parseRow(line: String): SavedPosition? {
        val values = line.split(",")
        if (values.size != COLUMN_COUNT) return null
        return SavedPosition(
            timeMillis = values[0].toLongOrNull() ?: return null,
            latitude = values[1].toDoubleOrNull() ?: return null,
            longitude = values[2].toDoubleOrNull() ?: return null
        )
    }

    companion object {
        private const val COLUMN_COUNT = 6
        private val FILE_NAME = Regex("""\d{4}-\d{2}-\d{2}\.csv""")
        private const val HEADER = "time,lat,lon,alt,acc,vel\n"

        /** Files are split at midnight UTC+1, regardless of the phone's timezone. */
        private val DAY_OFFSET: ZoneOffset = ZoneOffset.ofHours(1)

        /** App-specific external storage: needs no permission and is readable with adb. */
        fun create(context: Context) =
            CsvLogger(context.getExternalFilesDir(null) ?: context.filesDir)
    }
}
