package com.gps_logger.gps_logger

/** Area in which positions are discarded. [radius] is in degrees, like the coordinates. */
data class Exclusion(val latitude: Double, val longitude: Double, val radius: Double) {

    fun contains(latitude: Double, longitude: Double): Boolean {
        val dLat = this.latitude - latitude
        val dLon = this.longitude - longitude
        return dLat * dLat + dLon * dLon <= radius * radius
    }

    companion object {
        /**
         * Asset with the exclusions. It is ignored by git to keep the coordinates private, so it
         * has to be created by hand after cloning: app/src/main/assets/exclusions.csv
         */
        const val ASSET_NAME = "exclusions.csv"

        /**
         * Parses one "lat,lon,radius" per line. Empty lines and lines starting with # are skipped.
         * Throws on malformed lines, so that a typo cannot silently disable an exclusion.
         */
        fun parse(text: String): List<Exclusion> = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { line ->
                val values = line.split(",").map { it.trim().toDouble() }
                require(values.size == 3) { "Expected lat,lon,radius in $ASSET_NAME" }
                Exclusion(values[0], values[1], values[2])
            }
    }
}
