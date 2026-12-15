package com.tupedalada.app.importer

import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.track.FitDecoder
import com.tupedalada.app.importer.track.TrackStats
import com.tupedalada.app.importer.track.TrackXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class TrackTest {

    /** Construye un FIT mínimo: definición de «record» y «session», dos muestras (una con marca comprimida). */
    private fun syntheticFit(): ByteArray {
        val data = ByteArrayOutputStream()
        fun u8(v: Int) = data.write(v and 0xFF)
        fun u16(v: Int) { u8(v); u8(v shr 8) }
        fun u32(v: Long) { u16((v and 0xFFFF).toInt()); u16(((v shr 16) and 0xFFFF).toInt()) }
        val ts0 = 1_100_000_000L // segundos FIT
        val lat = (-12.1 / (180.0 / 2147483648.0)).toLong()
        val lon = (-77.0 / (180.0 / 2147483648.0)).toLong()
        // Definición local 0 → global 20 (record): 253 ts u32, 0 lat s32, 1 lon s32, 2 alt u16, 3 hr u8, 5 dist u32
        u8(0x40); u8(0); u8(0); u16(20); u8(6)
        u8(253); u8(4); u8(0x86)
        u8(0); u8(4); u8(0x85)
        u8(1); u8(4); u8(0x85)
        u8(2); u8(2); u8(0x84)
        u8(3); u8(1); u8(0x02)
        u8(5); u8(4); u8(0x86)
        // Dato 1
        u8(0x00); u32(ts0); u32(lat and 0xFFFFFFFFL); u32(lon and 0xFFFFFFFFL); u16((150 + 500) * 5); u8(130); u32(0)
        // Dato 2 con cabecera comprimida: tipo local 0, desfase (ts0+10) & 31
        u8(0x80 or (((ts0 + 10) and 0x1F).toInt())); u32(0); u32(lat + 1000 and 0xFFFFFFFFL); u32(lon and 0xFFFFFFFFL); u16((160 + 500) * 5); u8(0xFF); u32(5000)
        // Definición local 1 → global 18 (session): 2 start u32, 5 sport enum, 9 dist u32, 7 elapsed u32
        u8(0x41); u8(0); u8(0); u16(18); u8(4)
        u8(2); u8(4); u8(0x86)
        u8(5); u8(1); u8(0x00)
        u8(9); u8(4); u8(0x86)
        u8(7); u8(4); u8(0x86)
        u8(0x01); u32(ts0); u8(2); u32(5000); u32(10_000)
        val body = data.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(12, 0x20, 0x00, 0x08))
        val n = body.size
        out.write(byteArrayOf((n and 0xFF).toByte(), (n shr 8 and 0xFF).toByte(), (n shr 16 and 0xFF).toByte(), (n shr 24 and 0xFF).toByte()))
        out.write(".FIT".toByteArray())
        out.write(body)
        out.write(byteArrayOf(0, 0)) // CRC (no se valida)
        return out.toByteArray()
    }

    @Test fun decodificaFit() {
        val f = FitDecoder.decode(syntheticFit())
        assertEquals(Sport.BIKE, f.sport)
        assertEquals(2, f.points.size)
        val p0 = f.points[0]
        assertEquals(-12.1, p0.lat!!, 1e-6)
        assertEquals(-77.0, p0.lon!!, 1e-6)
        assertEquals(150.0, p0.altitudeM!!, 1e-9)
        assertEquals(130, p0.hr)
        assertEquals((1_100_000_000L + 631_065_600L) * 1000, p0.epochMs)
        // La segunda muestra usa la marca de tiempo comprimida: +10 s
        assertEquals(p0.epochMs!! + 10_000, f.points[1].epochMs)
        assertNull(f.points[1].hr) // 0xFF = dato no válido
        assertEquals(50.0, f.points[1].distanceM!!, 1e-9)
        assertEquals(50.0, f.summary!!.distanceM!!, 1e-9)
        assertEquals(10, f.summary!!.elapsedSec)
    }

    @Test fun construyeActividadDesdeFit() {
        val f = FitDecoder.decode(syntheticFit())
        val b = TrackStats.build(f, Sport.BIKE, "test.fit", "FIT|x")
        assertEquals(0.05, b.activity.distanceKm!!, 1e-9)
        assertTrue(b.activity.qualityFlags.contains("distanceKm=M"))
        assertEquals(2, b.gps.size)
        assertEquals(2, b.samples.size)
        assertEquals(130, b.activity.avgHr)
        assertTrue(b.activity.qualityFlags.contains("avgHr=C"))
    }

    @Test fun noEsFit() {
        try { FitDecoder.decode(ByteArray(20)); throw AssertionError("debía fallar") } catch (_: FitDecoder.FitException) { }
    }

    @Test fun gpxConExtensionesGarmin() {
        val gpx = """<?xml version="1.0"?>
            <gpx creator="Garmin Connect" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
              <trk><name>Costa Verde</name><type>cycling</type><trkseg>
                <trkpt lat="-12.10" lon="-77.03"><ele>80</ele><time>2026-11-05T12:00:00Z</time>
                  <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>120</gpxtpx:hr><gpxtpx:cad>80</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions></trkpt>
                <trkpt lat="-12.11" lon="-77.03"><ele>95</ele><time>2026-11-05T12:05:00Z</time></trkpt>
              </trkseg></trk></gpx>"""
        val f = TrackXmlParser.parse(gpx.byteInputStream())
        assertEquals("GPX", f.format)
        assertEquals(Sport.BIKE, f.sport)
        assertEquals("Costa Verde", f.name)
        assertEquals(2, f.points.size)
        assertEquals(120, f.points[0].hr)
        assertEquals(80, f.points[0].cadence)
        val b = TrackStats.build(f, Sport.BIKE, "x.gpx", "GPX|x")
        assertEquals(1.112, b.activity.distanceKm!!, 0.01) // 0,01° de latitud ≈ 1,112 km
        assertEquals(15, b.activity.ascentM)
    }

    @Test fun tcx() {
        val tcx = """<TrainingCenterDatabase><Activities><Activity Sport="Running"><Lap StartTime="2026-11-05T11:00:00Z">
            <TotalTimeSeconds>600</TotalTimeSeconds><DistanceMeters>2000</DistanceMeters><Calories>150</Calories><Track>
            <Trackpoint><Time>2026-11-05T11:00:00Z</Time><Position><LatitudeDegrees>-12.1</LatitudeDegrees><LongitudeDegrees>-77.0</LongitudeDegrees></Position>
              <DistanceMeters>0</DistanceMeters><HeartRateBpm><Value>140</Value></HeartRateBpm></Trackpoint>
            <Trackpoint><Time>2026-11-05T11:10:00Z</Time><DistanceMeters>2000</DistanceMeters><HeartRateBpm><Value>160</Value></HeartRateBpm></Trackpoint>
            </Track></Lap></Activity></Activities></TrainingCenterDatabase>"""
        val f = TrackXmlParser.parse(tcx.byteInputStream())
        assertEquals("TCX", f.format)
        assertEquals(Sport.RUN, f.sport)
        assertEquals(2000.0, f.summary!!.distanceM!!, 1e-9)
        assertEquals(150, f.summary!!.calories)
        assertEquals(160, f.points[1].hr)
        val b = TrackStats.build(f, Sport.RUN, "x.tcx", "TCX|x")
        assertEquals(300, b.activity.avgPaceSecPerKm) // 600 s / 2 km
    }

    @Test fun calculos() {
        assertEquals(111_195.0, TrackStats.haversineM(0.0, 0.0, 1.0, 0.0), 50.0)
        val (up, down) = TrackStats.ascentDescent(listOf(100.0, 101.0, 102.0, 106.0, 104.0, 99.0, 110.0))
        assertEquals(17, up)   // 100→106 (+6), 99→110 (+11)
        assertEquals(7, down)  // 106→99
        assertEquals(0.0, TrackStats.difficulty(0.0, 0, 0.0), 1e-9)
        assertEquals(10.0, TrackStats.difficulty(100.0, 4000, 15.0), 1e-9)
    }
}
