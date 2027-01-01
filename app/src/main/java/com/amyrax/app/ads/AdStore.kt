package com.amyrax.app.ads

import android.content.Context
import com.amyrax.app.BuildConfig
import com.amyrax.app.core.Brand
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.update.UpdateOpener
import com.amyrax.app.update.currentUpdateRoutes
import com.amyrax.app.update.firstWorkingRoute
import com.amyrax.app.update.openUpdateConnection
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the [AdList] of the app's GitHub page up to date while the app is open. It asks for the same file whoever asks,
 * sends nothing about anyone, and counts nothing. Pictures come from the same place, before the ad is shown.
 */
internal class AdStore(
    private val folder: File,
    private val routes: () -> List<UpdateOpener>,
    private val memory: Memory,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** What outlives the app: when something happened, by name. */
    interface Memory {
        fun time(key: String): Long
        fun remember(key: String, time: Long)
    }

    /** The list, and how often an ad was closed since the start, so that the pages look again. */
    data class Shown(val list: AdList = AdList.NONE, val closed: Int = 0)

    private val shown = MutableStateFlow(Shown())
    private val working = Mutex()
    private val file = File(folder, "ads.json")
    private var triedAt = Long.MIN_VALUE / 2
    private var opened = false

    val state: StateFlow<Shown> = shown.asStateFlow()

    /** One draw for each place and start of the app. */
    private val draws = AdPlace.entries.associateWith { Random.nextDouble() }

    fun pick(place: AdPlace, who: AdReader): Ad? {
        val now = clock()
        if (now - memory.time(KEY_CLOSED) in 0..QUIET_MS) return null
        return shown.value.list.pick(place, who, now, draws.getValue(place)) { ad -> now - memory.time(KEY_AD + ad.id) in 0..ad.restDays * DAY_MS }
    }

    /** Someone does not want it: this ad rests for days, and no other one takes its place today. */
    fun close(ad: Ad) {
        memory.remember(KEY_AD + ad.id, clock())
        memory.remember(KEY_CLOSED, clock())
        shown.value = shown.value.let { it.copy(closed = it.closed + 1) }
    }

    fun picture(name: String): File = File(folder, name.replace('/', '~'))

    /** What is known from the last time, so that nothing has to move once the page stands. */
    suspend fun open() = withContext(Dispatchers.IO) {
        working.withLock {
            if (opened) return@withLock
            opened = true
            kept()?.let { shown.value = shown.value.copy(list = it) }
        }
    }

    /** Asks GitHub if the last answer is no longer fresh. */
    suspend fun refresh(system: String) = withContext(Dispatchers.IO) {
        working.withLock {
            val now = clock()
            if (now - memory.time(KEY_FETCHED) in 0 until FRESH_MS || now - triedAt in 0 until RETRY_MS) return@withLock
            triedAt = now
            val open = routes()
            val answer = runCatching { firstWorkingRoute(open) { fetch(it, FILE, MOST_BYTES) } }.getOrElse {
                // Not reached. What is known holds for a few days more.
                if (kept() == null) shown.value = shown.value.copy(list = AdList.NONE)
                return@withLock
            }
            val list = if (answer == null) AdList.NONE else AdList.parse(answer.decodeToString()) ?: return@withLock
            folder.mkdirs()
            val wanted = list.ads.filter { it.systems == null || system in it.systems }.flatMapTo(linkedSetOf(), Ad::pictures)
            wanted.filterNot { picture(it).isFile }.forEach { name ->
                runCatching { firstWorkingRoute(open) { fetch(it, name, MOST_PICTURE_BYTES) } }.getOrNull()?.let { save(picture(name), it) }
            }
            val keep = wanted.mapTo(hashSetOf(file.name)) { picture(it).name }
            folder.listFiles()?.filterNot { it.name in keep }?.forEach(File::delete)
            if (answer == null) file.delete() else save(file, answer)
            memory.remember(KEY_FETCHED, clock())
            shown.value = shown.value.copy(list = list)
        }
    }

    /** An ad must not live on for ever on a device that never hears that it is over. */
    private fun kept(): AdList? {
        if (clock() - memory.time(KEY_FETCHED) !in 0..KEEP_MS) return null
        return runCatching { AdList.parse(file.readText()) }.getOrNull()
    }

    private fun save(target: File, bytes: ByteArray) {
        val part = File(folder, target.name + ".part")
        part.writeBytes(bytes)
        if (!part.renameTo(target)) {
            target.delete()
            part.renameTo(target)
        }
    }

    /** Null when there is no such file. */
    private fun fetch(open: UpdateOpener, name: String, most: Int): ByteArray? {
        val connection = open(BASE_URL + name)
        try {
            return when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.use { input ->
                    val all = ByteArrayOutputStream()
                    val part = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(part)
                        if (count < 0) break
                        all.write(part, 0, count)
                        check(all.size() <= most) { "$name is too large" }
                    }
                    all.toByteArray()
                }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> error("GitHub returned HTTP $status")
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** A branch of its own, so that changing an ad never touches the code of the app. */
        const val BASE_URL = "https://raw.githubusercontent.com/${Brand.REPOSITORY}/live/"
        const val FILE = "ads.json"
        const val FRESH_MS = 15 * 60_000L
        const val RETRY_MS = 60_000L
        const val KEEP_MS = 7 * 86_400_000L
        const val QUIET_MS = 12 * 3_600_000L
        private const val DAY_MS = 86_400_000L
        private const val MOST_BYTES = 64 * 1024
        private const val MOST_PICTURE_BYTES = 400 * 1024
        private const val KEY_FETCHED = "fetched_at"
        private const val KEY_CLOSED = "closed_at"
        private const val KEY_AD = "closed_ad_"

        @Volatile private var instance: AdStore? = null

        fun get(context: Context): AdStore = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(app: Context): AdStore {
            val prefs = app.getSharedPreferences("ads_state", Context.MODE_PRIVATE)
            return AdStore(
                folder = File(app.filesDir, "ads"),
                routes = {
                    currentUpdateRoutes(app).map { route ->
                        { address: String -> openUpdateConnection(address, route, "${Brand.FILE_PREFIX}/${BuildConfig.VERSION_NAME}") }
                    }
                },
                memory = object : Memory {
                    override fun time(key: String): Long = prefs.getLong(key, 0L)
                    override fun remember(key: String, time: Long) = prefs.edit().putLong(key, time).apply()
                },
            )
        }

        fun reader(persian: Boolean) = AdReader(PlatformFeatures.SYSTEM, BuildConfig.VERSION_NAME, persian)
    }
}
