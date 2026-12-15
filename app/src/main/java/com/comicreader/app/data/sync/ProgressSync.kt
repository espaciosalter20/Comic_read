package com.comicreader.app.data.sync

import android.os.Build
import com.comicreader.app.core.sync.DeviceProgress
import com.comicreader.app.core.sync.LocalProgress
import com.comicreader.app.core.sync.ProgressMerge
import com.comicreader.app.core.sync.SyncEntry
import com.comicreader.app.data.local.ComicDao
import com.comicreader.app.data.local.ComicEntity
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.repository.ComicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Estado de la sincronización para Ajustes. */
sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    /** Google pide volver a elegir la cuenta o dar permiso (se quitó el acceso, cambió la firma…). */
    data object NeedsReconnect : SyncStatus
    data class Done(val pulled: Int) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/**
 * Sincroniza el progreso de lectura entre dispositivos a través de la carpeta
 * oculta de Google Drive.
 *
 * Cada dispositivo escribe solo su propio archivo (progress-<id>.json) con lo
 * que ha leído, y lee los de los demás: nunca hay dos dispositivos escribiendo
 * el mismo archivo. Los títulos se emparejan por huella; si otro dispositivo
 * leyó un título más tarde, su posición sustituye a la local.
 *
 * Se sincroniza al abrir la app, al salir de ella y unos segundos después de
 * dejar de leer.
 */
@Singleton
class ProgressSync @Inject constructor(
    private val dao: ComicDao,
    private val repository: ComicRepository,
    private val auth: GoogleDriveAuth,
    private val drive: DriveAppDataClient,
    private val prefs: SyncPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    val enabled = prefs.enabled
    val lastSync = prefs.lastSync

    /** Última lectura ya subida: evita volver a subir solo porque se aplicó progreso remoto. */
    @Volatile private var lastUploadedRead = -1L

    private var started = false

    /** Se llama una vez al arrancar la app. */
    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            dao.observeLastRead()
                .filterNotNull()
                .filter { it > lastUploadedRead && lastUploadedRead >= 0 }
                .debounce(AFTER_READING_MS)
                .collect { if (prefs.enabled.first()) sync() }
        }
    }

    /** Sincroniza en segundo plano si está activada (al abrir o cerrar la app). */
    fun requestSync() {
        scope.launch { if (prefs.enabled.first()) sync() }
    }

    suspend fun disable() {
        prefs.setEnabled(false)
        _status.value = SyncStatus.Idle
    }

    /** Activa la sincronización con el permiso recién concedido y sincroniza ya. */
    suspend fun enable(token: String): SyncStatus {
        prefs.setEnabled(true)
        return sync(token)
    }

    /**
     * Baja el progreso de los demás dispositivos, aplica lo que sea más
     * reciente y sube el de este. Devuelve el estado final.
     */
    suspend fun sync(knownToken: String? = null): SyncStatus = mutex.withLock {
        _status.value = SyncStatus.Running
        val result = runCatching { runSync(knownToken) }.getOrElse { e ->
            when {
                e is DriveException && (e.code == 401 || e.code == 403) -> SyncStatus.NeedsReconnect
                else -> SyncStatus.Failed(e.message ?: "Error al sincronizar")
            }
        }
        _status.value = result
        result
    }

    private suspend fun runSync(knownToken: String?): SyncStatus {
        val token = knownToken ?: when (val outcome = auth.authorize()) {
            is GoogleDriveAuth.Outcome.Granted -> outcome.token
            is GoogleDriveAuth.Outcome.NeedsUser -> return SyncStatus.NeedsReconnect
            is GoogleDriveAuth.Outcome.Failed -> return SyncStatus.Failed(outcome.message)
        }
        // Los títulos antiguos aún sin huella no se podrían emparejar
        repository.backfillFingerprints()

        val deviceId = prefs.deviceId()
        val ownName = "$PREFIX$deviceId.json"
        val files = drive.list(token, PREFIX)
        val others = files.filter { it.name != ownName }
            .mapNotNull { runCatching { ProgressMerge.decode(drive.download(token, it.id)) }.getOrNull() }

        // 1. Traer lo leído en otros dispositivos
        val local = dao.getWithFingerprint()
        val updates = ProgressMerge.updatesFor(
            local.map { LocalProgress(it.id, it.fingerprint!!, it.lastReadTimestamp) },
            ProgressMerge.newestByFingerprint(others)
        )
        val byId = local.associateBy { it.id }
        for (u in updates) {
            val entity = byId[u.comicId] ?: continue
            val isEpub = entity.format == ComicFormat.EPUB
            val page = if (isEpub || entity.totalPages <= 0) u.entry.page
            else u.entry.page.coerceIn(0, entity.totalPages - 1)
            dao.applySyncedProgress(
                id = u.comicId,
                page = page,
                panel = u.entry.panel,
                epubLocator = if (isEpub) u.entry.epubLocator else null,
                timestamp = u.entry.timestamp
            )
        }

        // 2. Subir lo leído en este
        val read = dao.getWithFingerprint().filter { it.lastReadTimestamp > 0 }
        val mine = DeviceProgress(
            deviceId = deviceId,
            deviceName = deviceName(),
            savedAt = System.currentTimeMillis(),
            entries = read.map { it.toEntry() }
        )
        val content = ProgressMerge.encode(mine)
        val own = files.firstOrNull { it.name == ownName }
        if (own != null) drive.update(token, own.id, content) else drive.create(token, ownName, content)

        lastUploadedRead = read.maxOfOrNull { it.lastReadTimestamp } ?: 0L
        prefs.setLastSync(System.currentTimeMillis())
        return SyncStatus.Done(updates.size)
    }

    private fun ComicEntity.toEntry() = SyncEntry(
        fingerprint = fingerprint!!,
        title = title,
        page = currentPage,
        panel = currentPanel,
        totalPages = totalPages,
        epubLocator = epubLocator,
        timestamp = lastReadTimestamp
    )

    private fun deviceName(): String =
        listOf(Build.MANUFACTURER, Build.MODEL).filter { !it.isNullOrBlank() }.joinToString(" ")

    private companion object {
        const val PREFIX = "progress-"
        /** Espera tras el último cambio de página antes de subir (lectura en curso). */
        const val AFTER_READING_MS = 20_000L
    }
}
