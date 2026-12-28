package com.ahu.ahutong.data.preview

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Preview requires both account-scoped consent and current server membership. */
class EarlyAccessRepository(
    private val api: EarlyAccessApi,
    private val identities: EarlyAccessIdentitySource,
    private val choices: EarlyAccessChoiceStore
) {
    private val stateLock = Any()
    private val requestMutex = Mutex()
    private var activeIdentity: EarlyAccessIdentity? = null
    private val mutableState = MutableStateFlow(EarlyAccessState())
    val state: StateFlow<EarlyAccessState> = mutableState.asStateFlow()

    /** Call when login/logout changes, so an old account's membership disappears immediately. */
    fun synchronizeIdentity(): EarlyAccessState = synchronized(stateLock) {
        synchronizeIdentityLocked()
    }

    suspend fun refresh(observed: EarlyAccessIdentity = identities.current()): Result<EarlyAccessState> {
        val localResult = synchronized(stateLock) {
            val current = synchronizeIdentityLocked()
            when {
                current.subject == null -> Result.success(current)
                activeIdentity != observed -> Result.failure(
                    IllegalStateException("Account changed before early access refresh")
                )
                current.choice == EarlyAccessChoice.PendingLeave -> null
                current.choice != EarlyAccessChoice.Yes -> Result.success(current)
                else -> null
            }
        }
        if (localResult != null) return localResult
        return request(observed, expectedJoined = null)
    }

    suspend fun join(observed: EarlyAccessIdentity = identities.current()): Result<EarlyAccessState> =
        request(observed, expectedJoined = true)

    suspend fun leave(observed: EarlyAccessIdentity = identities.current()): Result<EarlyAccessState> =
        request(observed, expectedJoined = false)

    /** A cached yes alone never unlocks a preview update before server confirmation. */
    fun eligibleUpdateSubject(): String? = synchronized(stateLock) {
        val current = synchronizeIdentityLocked()
        current.subject?.takeIf {
            current.choice == EarlyAccessChoice.Yes && current.joined == true
        }
    }

    private suspend fun request(
        observed: EarlyAccessIdentity,
        expectedJoined: Boolean?
    ): Result<EarlyAccessState> {
        synchronizeIdentity()
        val subject = observed.subject
            ?: return Result.failure(IllegalStateException("Early access requires a signed-in account"))
        return requestMutex.withLock {
            try {
                val operation = synchronized(stateLock) {
                    val current = synchronizeIdentityLocked()
                    checkCurrentIdentity(observed)
                    // Decide after taking the mutex: a queued cleanup must not undo a new join.
                    val operation = expectedJoined ?: when (current.choice) {
                        EarlyAccessChoice.Yes -> null
                        EarlyAccessChoice.PendingLeave -> false
                        else -> return@withLock Result.success(current)
                    }
                    if (operation == false) {
                        mutableState.value = current.copy(choice = EarlyAccessChoice.PendingLeave, joined = false, isLoading = true)
                        choices.write(checkNotNull(observed.userId), EarlyAccessChoice.PendingLeave)
                    } else {
                        mutableState.value = current.copy(isLoading = true)
                    }
                    operation
                }
                val response = when (operation) {
                    true -> api.join(subject)
                    false -> api.leave(subject)
                    null -> api.membership(subject)
                }
                currentCoroutineContext().ensureActive()
                synchronized(stateLock) {
                    synchronizeIdentityLocked()
                    checkCurrentIdentity(observed)
                    check(response.subject == null || response.subject == subject) { "Early access response has a different subject" }
                    val joined = checkNotNull(response.joined) { "Early access response is missing joined" }
                    check(operation == null || joined == operation) {
                        "Early access membership change was not confirmed"
                    }
                    val choice = if (joined) EarlyAccessChoice.Yes else EarlyAccessChoice.No
                    if (choice != mutableState.value.choice) {
                        choices.write(checkNotNull(observed.userId), choice)
                    }
                    // Recheck after synchronous persistence before publishing an account's state.
                    checkCurrentIdentity(observed)
                    val next = mutableState.value.copy(
                        choice = choice,
                        joined = joined,
                        isLoading = false,
                    )
                    mutableState.value = next
                    Result.success(next)
                }
            } catch (error: CancellationException) {
                finishRequest(observed)
                throw error
            } catch (error: Exception) {
                finishRequest(observed)
                Result.failure(error)
            }
        }
    }

    private fun finishRequest(observed: EarlyAccessIdentity) = synchronized(stateLock) {
        synchronizeIdentityLocked()
        if (activeIdentity == observed) {
            mutableState.value = mutableState.value.copy(isLoading = false)
        }
    }

    private fun checkCurrentIdentity(observed: EarlyAccessIdentity) {
        check(activeIdentity == observed && identities.current() == observed) {
            "Account changed during early access request"
        }
    }

    private fun synchronizeIdentityLocked(): EarlyAccessState {
        val current = identities.current()
        if (activeIdentity != current) {
            activeIdentity = current
            val subject = current.subject
            mutableState.value = if (subject == null) {
                EarlyAccessState()
            } else {
                val choice = choices.read(checkNotNull(current.userId))
                EarlyAccessState(
                    subject = subject,
                    choice = choice,
                    joined = if (choice == EarlyAccessChoice.Yes) null else false,
                )
            }
        }
        return mutableState.value
    }
}
