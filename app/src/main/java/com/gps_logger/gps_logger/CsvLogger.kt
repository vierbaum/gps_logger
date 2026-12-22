package com.gps_logger.gps_logger

import java.io.File
import java.time.Instant
import java.time.ZoneOffset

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

    private companion object {
        const val HEADER = "time,lat,lon,alt,acc,vel\n"

        /** Files are split at midnight UTC+1, regardless of the phone's timezone. */
        val DAY_OFFSET: ZoneOffset = ZoneOffset.ofHours(1)
    }
}
