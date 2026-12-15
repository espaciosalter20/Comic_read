package com.comicreader.app.core.sync

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

/**
 * Progreso de un título tal como viaja entre dispositivos. El título se
 * reconoce por su huella (FileFingerprint), no por la ruta: así coincide
 * aunque cada dispositivo lo guarde en una carpeta o con un nombre distinto.
 */
data class SyncEntry(
    @SerializedName("fp") val fingerprint: String,
    @SerializedName("title") val title: String,
    @SerializedName("page") val page: Int,
    @SerializedName("panel") val panel: Int,
    @SerializedName("total") val totalPages: Int,
    /** Posición de Readium en JSON, solo en los EPUB. */
    @SerializedName("epub") val epubLocator: String? = null,
    /** Momento de la última lectura (ms desde 1970), del reloj del dispositivo. */
    @SerializedName("ts") val timestamp: Long
)

/** Archivo de progreso de un dispositivo: uno por dispositivo, nunca se pisan entre sí. */
data class DeviceProgress(
    @SerializedName("v") val version: Int = VERSION,
    @SerializedName("device") val deviceId: String,
    @SerializedName("name") val deviceName: String,
    @SerializedName("saved") val savedAt: Long,
    @SerializedName("entries") val entries: List<SyncEntry>
) {
    companion object {
        const val VERSION = 1
    }
}

/** Progreso local de un título, lo justo para compararlo. */
data class LocalProgress(
    val id: Long,
    val fingerprint: String,
    val timestamp: Long
)

/** Cambio que hay que aplicar a un título local con lo leído en otro dispositivo. */
data class ProgressUpdate(val comicId: Long, val entry: SyncEntry)

object ProgressMerge {

    private val gson = Gson()

    fun encode(progress: DeviceProgress): String = gson.toJson(progress)

    /** null si el archivo está dañado o es de una versión futura que no se entiende. */
    fun decode(json: String): DeviceProgress? = runCatching {
        gson.fromJson(json, DeviceProgress::class.java)
    }.getOrNull()?.takeIf {
        // Gson deja a null los campos que faltan aunque Kotlin diga lo contrario
        @Suppress("SENSELESS_COMPARISON")
        it.entries != null && it.version <= DeviceProgress.VERSION
    }?.let { p ->
        @Suppress("SENSELESS_COMPARISON")
        p.copy(entries = p.entries.filter { it != null && it.fingerprint != null && it.timestamp > 0 })
    }

    /** La lectura más reciente de cada título entre todos los dispositivos. */
    fun newestByFingerprint(devices: List<DeviceProgress>): Map<String, SyncEntry> {
        val newest = HashMap<String, SyncEntry>()
        for (device in devices) for (entry in device.entries) {
            val current = newest[entry.fingerprint]
            if (current == null || entry.timestamp > current.timestamp) newest[entry.fingerprint] = entry
        }
        return newest
    }

    /**
     * Títulos locales que otro dispositivo leyó después. Si dos títulos locales
     * comparten huella (copias del mismo archivo), se actualizan los dos.
     */
    fun updatesFor(local: List<LocalProgress>, remote: Map<String, SyncEntry>): List<ProgressUpdate> =
        local.mapNotNull { l ->
            val r = remote[l.fingerprint] ?: return@mapNotNull null
            if (r.timestamp > l.timestamp) ProgressUpdate(l.id, r) else null
        }
}
