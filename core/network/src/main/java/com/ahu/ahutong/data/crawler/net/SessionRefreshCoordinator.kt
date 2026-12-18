package com.ahu.ahutong.data.crawler.net

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.Request

/**
 * Coordinates one first-party re-login for a burst of expired requests.
 *
 * 只负责"请求代号"：标记请求发出时的会话 generation，并保证并发失效时只真正续期一次。
 * 登录态的写入（过期 / 已认证）不在这里 —— 那是会话层的职责，网络层经 [SessionExpiryHook] 通知，
 * 会话层在自己的实现里写 AhuSessionState。
 */
object SessionRefreshCoordinator {

    /**
     * 一次续期尝试的结局。
     *
     * 失败按确认程度处理：
     * - [TRANSIENT]：网络抖动、超时、上游 5xx 等可自愈失败。封禁带冷却窗
     *   （[TRANSIENT_COOLDOWN_MS]），窗外第一个请求获准再试——旧实现（0492acc 之前）
     *   正是靠"下个请求再试"自愈的，永久封禁会把一次校园网抖动变成强制重新登录；
     * - [REJECTED]：调用方只观察到一次拒绝。冷却窗后允许一次重探，
     *   再被拒绝才封禁到下一次真实登录（[onAuthenticated]）；单次拒绝**不是**证据，
     *   跨轮确认（[isRejectionConfirmed]）也只停止自动重试，不宣告会话过期；
     * - [CREDENTIALS_REJECTED]：确认本机没有凭据，或调用方已在本轮有界恢复中确认
     *   连续拒绝。直接停止自动尝试，避免协调器再次开放密码重试。
     */
    enum class RefreshOutcome {
        SUCCESS, TRANSIENT, REJECTED,
        /** The credential is missing or has already been rejected by a bounded confirmation. */
        CREDENTIALS_REJECTED
    }

    enum class FailureKind { TRANSIENT, REJECTED }

    // A failed academic login must not suppress Wisdom QR or campus-card CAS recovery.
    enum class Scope { ACADEMIC, WISDOM, CENTRAL_CAS }

    private val stateMutex = Mutex()
    private val refreshLocks = Scope.entries.associateWith { Mutex() }
    @Volatile private var generations = Scope.entries.associateWith { 0L }

    // Service sessions survive routine CAS refreshes, but never a manual login/logout.
    @Volatile private var identityGeneration = 0L

    fun currentIdentityGeneration(): Long = identityGeneration

    /**
     * 失败记忆：防惊群（同一代的并发 401 只真正续期一轮）。
     * [TRANSIENT] 失败过了冷却窗就放行一次新尝试；[REJECTED] 在更长的冷却窗后
     * 也放行一次重探，连续两次或已经确认的拒绝封到人工重登（见 [MAX_REJECTED_ATTEMPTS]）。
     */
    private data class Failure(
        val kind: FailureKind,
        val atMillis: Long,
        val attempts: Int = 1,
        /** 本机没有可用凭据（账号/密码读不到），而不是校方拒绝了凭据。 */
        val credentialMissing: Boolean = false
    )
    private val failures = mutableMapOf<Scope, Failure>()

    /** 登出后置真：匿名代号禁止自动续期，直到下一次真实登录。 */
    @Volatile
    private var refreshDisabled = false

    fun currentGeneration(scope: Scope = Scope.ACADEMIC): Long = generations.getValue(scope)

    /** Unlike the unhydrated UI status at cold start, this flag represents an explicit sign-out. */
    fun isExplicitlySignedOut(): Boolean = refreshDisabled

    /**
     * 一次真正的登录刚刚成功（用户手动登录或完成 Web 验证）：推进代号并清掉失败记忆。
     * 推进代号会让登录前发出的慢响应变成旧响应，避免它在新会话上再次触发自动续期。
     * 与自动续期共用同一把锁，防止较早启动的失败续期在新登录之后重新写回失败记忆。
     */
    suspend fun onAuthenticated(action: () -> Unit = {}) = identityBarrier {
        val nextGeneration = generations.values.max() + 1
        generations = generations.mapValues { nextGeneration }
        identityGeneration += 1
        failures.clear()
        refreshDisabled = false
        action()
    }

    /** 主动登出同样推进代号，使所有已发出的请求与在途续期立即失去提交资格。 */
    suspend fun onSignedOut(action: () -> Unit = {}) = identityBarrier {
        val nextGeneration = generations.values.max() + 1
        generations = generations.mapValues { nextGeneration }
        identityGeneration += 1
        // 退出后的匿名代号禁止自动续期；否则残留清理完成前的新请求还能拿旧凭据重登。
        // 下一次真实登录会由 onAuthenticated 推进代号并解除这道闸。
        refreshDisabled = true
        failures.clear()
        action()
    }

    // Manual account transitions retain the original barrier against old login
    // operations writing cookies into a new account. Ordinary service refreshes
    // never acquire another service's network lock.
    private suspend fun identityBarrier(action: () -> Unit) {
        refreshLocks.getValue(Scope.ACADEMIC).withLock {
            refreshLocks.getValue(Scope.WISDOM).withLock {
                refreshLocks.getValue(Scope.CENTRAL_CAS).withLock {
                    stateMutex.withLock { action() }
                }
            }
        }
    }

    /** 只让仍属于当前会话代号的结果提交副作用；与手动登录的代号推进原子互斥。 */
    suspend fun commitIfCurrent(
        observedGeneration: Long,
        scope: Scope = Scope.ACADEMIC,
        action: suspend () -> Unit
    ): Boolean =
        stateMutex.withLock {
            if (currentGeneration(scope) != observedGeneration) return@withLock false
            action()
            true
        }

    /**
     * Pins the session generation that was current when a request actually left the client.
     * A slow response from the old session can otherwise arrive just after a successful refresh
     * and incorrectly start another full login.
     */
    fun tagRequest(request: Request, scope: Scope = Scope.ACADEMIC): Request {
        if (request.tag(SessionRequestGeneration::class.java) != null) return request
        return request.newBuilder()
            .tag(SessionRequestGeneration::class.java, SessionRequestGeneration(currentGeneration(scope), scope))
            .build()
    }

    fun observedGeneration(request: Request): Long =
        request.tag(SessionRequestGeneration::class.java)?.value ?: currentGeneration()

    fun observedScope(request: Request): Scope =
        request.tag(SessionRequestGeneration::class.java)?.scope ?: Scope.ACADEMIC

    suspend fun refreshIfNeeded(
        observedGeneration: Long,
        timeoutMillis: Long = REFRESH_TIMEOUT_MS,
        transientCooldownMillis: Long = TRANSIENT_COOLDOWN_MS,
        nowMillis: () -> Long = System::currentTimeMillis,
        scope: Scope = Scope.ACADEMIC,
        rejectedCooldownMillis: Long = REJECTED_RETRY_DELAY_MS,
        refresh: suspend () -> RefreshOutcome
    ): Boolean = refreshLocks.getValue(scope).withLock serviceLock@{
        val expectedIdentity = stateMutex.withLock {
            if (refreshDisabled) return@serviceLock false
            if (currentGeneration(scope) != observedGeneration) return@serviceLock true
            failures[scope]?.let { failure ->
                when (failure.kind) {
                    FailureKind.REJECTED -> {
                        val elapsed = nowMillis() - failure.atMillis
                        // 派生作用域（WISDOM / CENTRAL_CAS）不触发全局过期弹窗，避免永久锁死需杀后台恢复。
                        val derivedExpired = scope != Scope.ACADEMIC && elapsed >= DERIVED_SCOPE_LOCKOUT_DECAY_MS
                        // 教务被拒的锁同样会衰减：网页验证和校方抖动都可能被误读成拒绝，不能让用户等到重启。
                        val academicExpired = scope == Scope.ACADEMIC && elapsed >= ACADEMIC_LOCKOUT_DECAY_MS
                        if (!derivedExpired && !academicExpired &&
                            (failure.attempts >= MAX_REJECTED_ATTEMPTS || elapsed < rejectedCooldownMillis)
                        ) {
                            return@serviceLock false
                        }
                    }
                    FailureKind.TRANSIENT ->
                        if (nowMillis() - failure.atMillis < transientCooldownMillis) {
                            return@serviceLock false
                        }
                }
            }
            identityGeneration
        }

        // Network work holds only this service's lock. Slow academic/CAS recovery
        // cannot occupy the Wisdom QR lane.
        val outcome = withTimeoutOrNull(timeoutMillis) { refresh() } ?: RefreshOutcome.TRANSIENT
        stateMutex.withLock {
            if (identityGeneration != expectedIdentity || refreshDisabled) return@withLock false
            when (outcome) {
                RefreshOutcome.SUCCESS -> {
                    generations = generations + (scope to (currentGeneration(scope) + 1))
                    failures.remove(scope)
                    true
                }
                RefreshOutcome.TRANSIENT -> {
                    failures[scope] = Failure(FailureKind.TRANSIENT, nowMillis())
                    false
                }
                RefreshOutcome.REJECTED, RefreshOutcome.CREDENTIALS_REJECTED -> {
                    val previous = failures[scope]
                    val attempts = if (outcome == RefreshOutcome.CREDENTIALS_REJECTED) {
                        MAX_REJECTED_ATTEMPTS
                    } else if (previous?.kind == FailureKind.REJECTED) {
                        previous.attempts + 1
                    } else {
                        1
                    }
                    failures[scope] = Failure(
                        FailureKind.REJECTED, nowMillis(), attempts,
                        credentialMissing = outcome == RefreshOutcome.CREDENTIALS_REJECTED
                    )
                    false
                }
            }
        }
    }

    /** 供会话层区分「这次失败要不要宣告过期」：只有 [FailureKind.REJECTED] 才该弹重新登录。 */
    suspend fun failureKindOf(
        observedGeneration: Long,
        scope: Scope = Scope.ACADEMIC
    ): FailureKind? = stateMutex.withLock {
        if (currentGeneration(scope) == observedGeneration) failures[scope]?.kind else null
    }

    /**
     * 该 scope 当前失败记忆还要冷却多久（毫秒），供调用方在重试前等待而不是撞上瞬时短路。
     * 0 = 没有冷却；[LOCKED] = 已连续被拒，本轮等待没有意义（教务的锁过了
     * [ACADEMIC_LOCKOUT_DECAY_MS] 后，新请求仍会放行一次重探）。
     */
    suspend fun cooldownRemaining(
        scope: Scope = Scope.ACADEMIC,
        nowMillis: () -> Long = System::currentTimeMillis
    ): Long = stateMutex.withLock {
        val failure = failures[scope] ?: return@withLock 0L
        val elapsed = (nowMillis() - failure.atMillis).coerceAtLeast(0L)
        val window = when (failure.kind) {
            FailureKind.TRANSIENT -> TRANSIENT_COOLDOWN_MS
            FailureKind.REJECTED -> when {
                failure.attempts < MAX_REJECTED_ATTEMPTS -> REJECTED_RETRY_DELAY_MS
                // 派生作用域的拒绝锁会随时间衰减（与 refreshIfNeeded 的判定一致），学业教务则需人工重登
                scope == Scope.ACADEMIC -> return@withLock LOCKED
                else -> DERIVED_SCOPE_LOCKOUT_DECAY_MS
            }
        }
        (window - elapsed).coerceAtLeast(0L)
    }

    const val LOCKED = -1L

    /**
     * 是否已经**跨轮确认**了凭据被拒（ADR 0002 的"连续两次明确拒绝"）。
     *
     * 单轮拒绝只记 [FailureKind.REJECTED] + 一次冷却；冷却窗内的 false 只是"暂时不放行"，
     * 不是证据。连续被拒只用于停止自动重试，**不**宣告会话过期——校方拒绝、网页验证
     * 这类失败对用户必须无感；宣告过期要看 [isCredentialMissingConfirmed]。
     */
    suspend fun isRejectionConfirmed(
        observedGeneration: Long,
        scope: Scope = Scope.ACADEMIC
    ): Boolean = stateMutex.withLock {
        if (currentGeneration(scope) != observedGeneration) return@withLock false
        val failure = failures[scope] ?: return@withLock false
        failure.kind == FailureKind.REJECTED && failure.attempts >= MAX_REJECTED_ATTEMPTS
    }

    /** 本机凭据缺失导致的封禁（账号或密码读不到）：只有它才有理由请用户重新登录。 */
    suspend fun isCredentialMissingConfirmed(
        observedGeneration: Long,
        scope: Scope = Scope.ACADEMIC
    ): Boolean = stateMutex.withLock {
        currentGeneration(scope) == observedGeneration && failures[scope]?.credentialMissing == true
    }

    /** 单次续期的总预算：一次完整登录的合理上限，超了就不再等（ADR 0002）。 */
    const val REFRESH_TIMEOUT_MS = 30_000L

    /**
     * 教务续期可能要「清 CAS Cookie 重试 + 设备确认 + 研究生兜底」，预算放宽；
     * 每一步仍有单请求 OkHttp 超时兜底。
     */
    const val ACADEMIC_REFRESH_TIMEOUT_MS = 90_000L

    fun timeoutMillis(scope: Scope = Scope.ACADEMIC): Long =
        if (scope == Scope.ACADEMIC) ACADEMIC_REFRESH_TIMEOUT_MS else REFRESH_TIMEOUT_MS

    /** 瞬时失败的冷却窗：窗内同代请求快速失败防惊群，窗外放行一次自愈尝试。 */
    const val TRANSIENT_COOLDOWN_MS = 15_000L

    /** 凭据被拒后的重探冷却窗：给上游抖动/误判留一次自愈机会，又不会高频重试密码。 */
    const val REJECTED_RETRY_DELAY_MS = 30_000L

    /** 连续被拒达到此次数后暂停自动重试；教务作用域过了 [ACADEMIC_LOCKOUT_DECAY_MS] 仍会放行一次重探。 */
    const val MAX_REJECTED_ATTEMPTS = 2

    /**
     * 教务连续被拒后的封禁时长：到点后放行一次重探，手动登录仍可随时解除。
     * 网页验证和校方抖动都可能被误读成拒绝，封到重启会让本可自愈的会话一直失效。
     */
    const val ACADEMIC_LOCKOUT_DECAY_MS = 30 * 60_000L

    /** 派生作用域（一卡通/微门户）拒绝锁定自动衰减时间，避免长期需要杀后台才恢复。 */
    const val DERIVED_SCOPE_LOCKOUT_DECAY_MS = 120_000L
}

internal data class SessionRequestGeneration(
    val value: Long,
    val scope: SessionRefreshCoordinator.Scope = SessionRefreshCoordinator.Scope.ACADEMIC
)

internal object SessionRefreshPolicy {
    const val EXPIRED_RESPONSE_HEADER = "X-AHUTong-Session-Expired"

    fun isMarkedExpired(responseHeader: String?): Boolean = responseHeader == "1"

    fun isFirstPartyLoginRedirect(requestUrl: HttpUrl, location: String?): Boolean {
        val target = location?.let(requestUrl::resolve) ?: return false
        val host = target.host.lowercase()
        if (host != "ahu.edu.cn" && !host.endsWith(".ahu.edu.cn")) return false

        val path = target.encodedPath.lowercase()
        val hasLoginPath = path.contains("tologin") ||
            path.contains("/login") ||
            path.contains("/cas/")
        return hasLoginPath
    }
}
