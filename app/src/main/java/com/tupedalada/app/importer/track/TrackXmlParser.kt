package com.tupedalada.app.importer.track

import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.excel.TablaImporter
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import javax.xml.parsers.SAXParserFactory

/**
 * Lector de GPX 1.1 y TCX (Garmin Training Center) en streaming. Reconoce las extensiones de
 * Garmin (TrackPointExtension: hr, cad, atemp; TPX: Speed, Watts).
 */
object TrackXmlParser {

    fun parse(input: InputStream): TrackFile {
        val h = Handler()
        val f = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
        f.newSAXParser().parse(input, h)
        val format = if (h.isTcx) "TCX" else "GPX"
        val sportLabel = h.sportText ?: "Desconocida"
        val sport = h.sportText?.let { TablaImporter.sportOf(it) }
        val summary = if (h.isTcx && (h.lapDistance > 0 || h.lapTime > 0)) TrackSummary(
            startMs = h.points.firstOrNull()?.epochMs,
            timerSec = h.lapTime.toInt().takeIf { it > 0 },
            distanceM = h.lapDistance.takeIf { it > 0 },
            calories = h.lapCalories.takeIf { it > 0 },
            maxSpeedMs = h.lapMaxSpeed.takeIf { it > 0 },
        ) else null
        return TrackFile(format, sport, sportLabel, h.name, h.creator, summary, h.points)
    }

    private fun local(q: String) = q.substringAfter(':')

    private class Handler : DefaultHandler() {
        val points = ArrayList<TrackPoint>(4096)
        var isTcx = false
        var name: String? = null
        var creator: String? = null
        var sportText: String? = null
        var lapDistance = 0.0; var lapTime = 0.0; var lapCalories = 0; var lapMaxSpeed = 0.0

        private val text = StringBuilder()
        private val path = ArrayList<String>()
        // Punto en construcción
        private var inPoint = false
        private var lat: Double? = null; private var lon: Double? = null; private var ele: Double? = null
        private var time: Long? = null; private var hr: Int? = null; private var cad: Int? = null
        private var dist: Double? = null; private var speed: Double? = null; private var power: Int? = null; private var temp: Double? = null

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            val n = local(qName)
            path += n
            text.setLength(0)
            when (n) {
                "TrainingCenterDatabase" -> isTcx = true
                "gpx" -> creator = a.getValue("creator")
                "Activity" -> if (isTcx) sportText = a.getValue("Sport")
                "trkpt", "rtept", "Trackpoint" -> {
                    inPoint = true
                    lat = a.getValue("lat")?.toDoubleOrNull(); lon = a.getValue("lon")?.toDoubleOrNull()
                    ele = null; time = null; hr = null; cad = null; dist = null; speed = null; power = null; temp = null
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val n = local(qName)
            val t = text.toString().trim()
            val parent = path.getOrNull(path.size - 2)
            if (inPoint) when (n) {
                "ele", "AltitudeMeters" -> ele = t.toDoubleOrNull()
                "time", "Time" -> time = parseTime(t)
                "hr" -> hr = t.toDoubleOrNull()?.toInt()
                "Value" -> if (parent == "HeartRateBpm") hr = t.toDoubleOrNull()?.toInt()
                "cad", "Cadence", "RunCadence" -> cad = t.toDoubleOrNull()?.toInt()
                "atemp" -> temp = t.toDoubleOrNull()
                "DistanceMeters" -> dist = t.toDoubleOrNull()
                "Speed", "speed" -> speed = t.toDoubleOrNull()
                "Watts", "power" -> power = t.toDoubleOrNull()?.toInt()
                "LatitudeDegrees" -> lat = t.toDoubleOrNull()
                "LongitudeDegrees" -> lon = t.toDoubleOrNull()
                "trkpt", "rtept", "Trackpoint" -> {
                    points += TrackPoint(time, lat, lon, ele, hr, cad, dist, speed, power, temp)
                    inPoint = false
                }
            } else when (n) {
                "name" -> if (name == null && (parent == "trk" || parent == "metadata")) name = t.ifBlank { null }
                "type" -> if (parent == "trk" && sportText == null) sportText = t.ifBlank { null }
                "TotalTimeSeconds" -> if (parent == "Lap") lapTime += t.toDoubleOrNull() ?: 0.0
                "DistanceMeters" -> if (parent == "Lap") lapDistance += t.toDoubleOrNull() ?: 0.0
                "Calories" -> if (parent == "Lap") lapCalories += t.toDoubleOrNull()?.toInt() ?: 0
                "MaximumSpeed" -> if (parent == "Lap") lapMaxSpeed = maxOf(lapMaxSpeed, t.toDoubleOrNull() ?: 0.0)
                "Name" -> if (isTcx && parent == "Creator") creator = t
            }
            path.removeAt(path.size - 1)
            text.setLength(0)
        }
    }

    fun parseTime(t: String): Long? = try {
        OffsetDateTime.parse(if (t.endsWith("Z") || t.contains('+') || t.lastIndexOf('-') > 9) t else "${t}Z").toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) { null }
}
