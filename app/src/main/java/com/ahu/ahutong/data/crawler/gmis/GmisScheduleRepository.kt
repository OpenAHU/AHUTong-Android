package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.schedule.gmis.*

import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class GmisScheduleSnapshot(
    val terms: List<GmisTerm>,
    val selectedTerm: GmisTerm,
    val timetable: GmisTimetable
)

/** Shares a single network session and encrypted, per-account timetable cache. */
internal class GmisScheduleRepository(
    private val cache: GmisScheduleCache,
    private val newClient: (String) -> GmisScheduleClient,
    private val currentAccount: () -> String?,
    private val today: () -> java.time.LocalDate = java.time.LocalDate::now
) {
    private val mutex = Mutex()
    private var clientAccount: String? = null
    private var client: GmisScheduleClient? = null
    private val mutableRevision = MutableStateFlow(0L)
    val revision: StateFlow<Long> get() = mutableRevision

    fun cachedCurrent(accountId: String): GmisScheduleSnapshot? {
        if (currentAccount() != accountId) return null
        val terms = cache.terms(accountId) ?: return null
        if (needsNewSeason(accountId, terms)) return null
        val selected = GmisTermPolicy.current(terms, today())
        val table = cache.timetable(accountId, selected.code) ?: return null
        return GmisScheduleSnapshot(terms, selected, table)
    }

    fun currentFetchedAt(accountId: String): Long? = cachedCurrent(accountId)?.let {
        cache.fetchedAt(accountId, it.selectedTerm.code)
    }

    fun cachedForTerm(accountId: String, termCode: String): GmisTimetable? =
        if (currentAccount() == accountId) cache.timetable(accountId, termCode) else null

    suspend fun syncIfDue(
        accountId: String,
        readOnly: GmisScheduleClient? = null
    ): GmisScheduleSnapshot = mutex.withLock {
        val snapshot = cachedCurrent(accountId)
        if (snapshot != null && !com.ahu.ahutong.data.schedule.ScheduleSyncPolicy.isDue(
                cache.fetchedAt(accountId, snapshot.selectedTerm.code)
            )
        ) return@withLock snapshot
        if (readOnly != null) {
            requireCurrentAccount(accountId)
            val terms = readOnly.terms()
            val selected = GmisTermPolicy.current(terms, today())
            val table = readOnly.timetable(selected)
            requireCurrentAccount(accountId)
            cache.saveTimetable(accountId, selected.code, table)
            cache.saveTerms(accountId, terms)
            mutableRevision.value += 1
            return@withLock GmisScheduleSnapshot(terms, selected, table)
        }
        try {
            val terms = termsLocked(accountId, force = true)
            val selected = GmisTermPolicy.current(terms, today())
            GmisScheduleSnapshot(terms, selected, timetableLocked(accountId, selected, force = true))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            requireCurrentAccount(accountId)
            snapshot ?: throw error
        }
    }

    suspend fun current(accountId: String): GmisScheduleSnapshot = mutex.withLock {
        val terms = termsLocked(accountId, force = false)
        val selected = GmisTermPolicy.current(terms, today())
        GmisScheduleSnapshot(terms, selected, timetableLocked(accountId, selected, force = false))
    }

    suspend fun refresh(accountId: String, preferredTermCode: String?): GmisScheduleSnapshot =
        mutex.withLock {
            val terms = termsLocked(accountId, force = true)
            val selected = terms.firstOrNull { it.code == preferredTermCode }
                ?: GmisTermPolicy.current(terms, today())
            GmisScheduleSnapshot(terms, selected, timetableLocked(accountId, selected, force = true))
        }

    suspend fun forTerm(accountId: String, term: GmisTerm): GmisTimetable = mutex.withLock {
        val available = termsLocked(accountId, force = false)
        val known = available.firstOrNull { it.code == term.code }
            ?: throw GmisProtocolException("研究生教务学期已变化，请刷新课表")
        timetableLocked(accountId, known, force = false)
    }

    @Volatile private var checkedSeason: Pair<String, String>? = null

    private fun needsNewSeason(accountId: String, terms: List<GmisTerm>): Boolean {
        val expected = GmisTermPolicy.season(today())
        if (checkedSeason == (accountId to expected)) return false
        return terms.none { GmisTermPolicy.label(it) == expected } &&
            terms.any { GmisTermPolicy.label(it) != it.name }
    }

    private suspend fun termsLocked(accountId: String, force: Boolean): List<GmisTerm> {
        requireCurrentAccount(accountId)
        val cached = cache.terms(accountId)
        if (!force && cached != null && !needsNewSeason(accountId, cached)) return cached
        val fresh = try {
            clientFor(accountId).terms()
        } catch (e: java.io.IOException) {
            requireCurrentAccount(accountId)
            if (force || cached == null) throw e
            cached
        }
        requireCurrentAccount(accountId)
        checkedSeason = accountId to GmisTermPolicy.season(today())
        cache.saveTerms(accountId, fresh)
        mutableRevision.value += 1
        return fresh
    }

    private suspend fun timetableLocked(accountId: String, term: GmisTerm, force: Boolean): GmisTimetable {
        requireCurrentAccount(accountId)
        if (!force) cache.timetable(accountId, term.code)?.let { return it }
        val fresh = clientFor(accountId).timetable(term)
        requireCurrentAccount(accountId)
        cache.saveTimetable(accountId, term.code, fresh)
        mutableRevision.value += 1
        return fresh
    }

    private fun clientFor(accountId: String): GmisScheduleClient {
        if (clientAccount != accountId || client == null) {
            clientAccount = accountId
            client = newClient(accountId)
        }
        return requireNotNull(client)
    }

    private fun requireCurrentAccount(accountId: String) {
        if (currentAccount() != accountId) throw CancellationException("Account changed")
    }
}

internal object PostgraduateScheduleRepository {
    private val store = object : GmisScheduleCache {
        override fun terms(accountId: String): List<GmisTerm>? =
            GmisCacheCodec.decodeTerms(AHUCache.getGmisScheduleCache(accountId, "terms"))

        override fun fetchedAt(accountId: String, termCode: String): Long? =
            GmisCacheCodec.fetchedAt(
                AHUCache.getGmisScheduleCache(accountId, "term.${PostgraduateCacheKey.term(termCode)}")
            )

        override fun timetable(accountId: String, termCode: String): GmisTimetable? =
            GmisCacheCodec.decodeTimetable(
                AHUCache.getGmisScheduleCache(accountId, "term.${PostgraduateCacheKey.term(termCode)}")
            )

        override fun saveTerms(accountId: String, terms: List<GmisTerm>) {
            AHUCache.saveGmisScheduleCache(accountId, "terms", GmisCacheCodec.encodeTerms(terms))
        }

        override fun saveTimetable(accountId: String, termCode: String, timetable: GmisTimetable) {
            AHUCache.saveGmisScheduleCache(accountId,
                "term.${PostgraduateCacheKey.term(termCode)}", GmisCacheCodec.encodeTimetable(timetable))
        }
    }

    val instance = GmisScheduleRepository(
        cache = store,
        today = { com.ahu.ahutong.data.debug.DebugClock.nowLocalDate() },
        newClient = PostgraduateScheduleSource::forAccount,
        currentAccount = {
            AHUCache.getCurrentUser()
                ?.takeIf { it.academicAccountType == AcademicAccountType.POSTGRADUATE }?.xh
        }
    )
}

internal object PostgraduateCacheKey {
    fun term(code: String): String {
        require(Regex("[A-Za-z0-9_-]{1,40}").matches(code))
        return code
    }
}
