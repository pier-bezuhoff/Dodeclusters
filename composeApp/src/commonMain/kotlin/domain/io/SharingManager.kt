package domain.io

import androidx.compose.runtime.Stable

typealias DdcContent = String
typealias UserId = String
typealias SharedId = String
typealias OwnedStatus = Boolean
typealias SharedIdAndOwnedStatus = Pair<SharedId, OwnedStatus>
typealias DdcContentAndOwnedStatus = Pair<DdcContent, OwnedStatus>

// TODO: ktor-based
@Stable
interface SharingManager {
    val sharingIsAllowed: Boolean
    var shared: SharedIdAndOwnedStatus?

    fun formatLink(sharedId: SharedId): String
    /** clears `?shared=...` and `?sample=...` url params */
    fun clearCurrentDestination()

    /** @return (ddc content, is shared link owned by the user) */
    suspend fun fetchSharedDdc(sharedId: SharedId): Result<DdcContentAndOwnedStatus>
    suspend fun shareNewDdc(content: DdcContent): Result<SharedId>
    suspend fun overwriteSharedDdc(sharedId: SharedId, content: DdcContent): Result<SharedId>
}