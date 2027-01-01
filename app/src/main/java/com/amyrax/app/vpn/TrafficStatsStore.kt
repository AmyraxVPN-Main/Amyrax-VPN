package com.amyrax.app.vpn

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrafficStats(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val uploadBytesPerSecond: Long = 0L,
    val downloadBytesPerSecond: Long = 0L,
)


object TrafficStatsStore {
    private val mutableStats = MutableStateFlow(TrafficStats())
    val stats: StateFlow<TrafficStats> = mutableStats.asStateFlow()

    private val lookers = MutableStateFlow(0)

    /** Whether somebody has the speed before their eyes. Then it is read every second instead of now and then. */
    val watched: Flow<Boolean> = lookers.map { it > 0 }.distinctUntilChanged()

    fun look(begins: Boolean) = lookers.update { (it + if (begins) 1 else -1).coerceAtLeast(0) }

    @Volatile
    var monthlySink: ((Long, Long) -> Unit)? = null

    private var previousUpload = 0L
    private var previousDownload = 0L
    private var previousTimestampMs = 0L

    @Synchronized
    fun reset() {
        previousUpload = 0L
        previousDownload = 0L
        previousTimestampMs = 0L
        mutableStats.value = TrafficStats()
    }

    @Synchronized
    fun update(native: TunStats, timestampMs: Long) {
        val upload = native.txBytes.coerceAtLeast(0L)
        val download = native.rxBytes.coerceAtLeast(0L)
        val elapsed = timestampMs - previousTimestampMs
        val countersAdvanced = upload >= previousUpload && download >= previousDownload
        val uploadRate = if (previousTimestampMs > 0L && elapsed > 0L && countersAdvanced) {
            ((upload - previousUpload) * 1_000L / elapsed).coerceAtLeast(0L)
        } else 0L
        val downloadRate = if (previousTimestampMs > 0L && elapsed > 0L && countersAdvanced) {
            ((download - previousDownload) * 1_000L / elapsed).coerceAtLeast(0L)
        } else 0L
        if (previousTimestampMs > 0L && countersAdvanced) {
            val uploadDelta = (upload - previousUpload).coerceAtLeast(0L)
            val downloadDelta = (download - previousDownload).coerceAtLeast(0L)
            if (uploadDelta > 0L || downloadDelta > 0L) {
                monthlySink?.invoke(uploadDelta, downloadDelta)
            }
        }

        previousUpload = upload
        previousDownload = download
        previousTimestampMs = timestampMs
        mutableStats.value = TrafficStats(
            uploadBytes = upload,
            downloadBytes = download,
            uploadBytesPerSecond = uploadRate,
            downloadBytesPerSecond = downloadRate,
        )
    }
}
