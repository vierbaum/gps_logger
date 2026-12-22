package com.gps_logger.gps_logger

import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CsvLoggerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun read(name: String) = File(folder.root, name).readText()

    @Test
    fun writesHeaderOnceAndAppendsAcrossInstances() {
        CsvLogger(folder.root).append(1000, 1.5, -2.5, 100.0, 3.5f, 0.5f)
        CsvLogger(folder.root).append(2000, 1.5, -2.5, null, null, null)

        assertEquals(
            "time,lat,lon,alt,acc,vel\n1000,1.5,-2.5,100.0,3.5,0.5\n2000,1.5,-2.5,,,\n",
            read("1970-01-01.csv")
        )
    }

    @Test
    fun startsNewFileAtMidnightUtcPlusOne() {
        val midnight = Instant.parse("2026-12-22T23:00:00Z").toEpochMilli()
        val logger = CsvLogger(folder.root)
        logger.append(midnight - 1, 1.0, 2.0, 3.0, 4f, 5f)
        logger.append(midnight, 1.0, 2.0, 3.0, 4f, 5f)

        val header = "time,lat,lon,alt,acc,vel\n"
        assertEquals("$header${midnight - 1},1.0,2.0,3.0,4.0,5.0\n", read("2026-12-22.csv"))
        assertEquals("$header$midnight,1.0,2.0,3.0,4.0,5.0\n", read("2026-12-23.csv"))
    }
}
