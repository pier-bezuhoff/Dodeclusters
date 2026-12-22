@file:OptIn(ExperimentalWasmJsInterop::class)

package domain.io

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import get
import getStringProperty
import jsonStringify
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.w3c.dom.url.URL
import org.w3c.dom.url.URLSearchParams
import org.w3c.fetch.Response
import kotlin.js.Promise
import kotlin.random.Random
import kotlin.random.nextULong

object SearchParamKeys {
    const val THEME = "theme"
    // MAYBE: use "url#id" instead
    const val SHARED_ID = "shared"
    const val SHARE_PERM = "share_perm"
    const val SAMPLE = "sample"
}

/** Local storage namespace is shared within the domain, so it's better
 * to prefix keys with 'ddc-' */
object LocalStorageKeys {
    const val USER_ID = "ddc-user-id"
    /** Presently unused */
    const val SHARE_PERMISSION = "ddc-share-perm"
}

// MAYBE: persist it
private fun generateDk(): Promise<JsString> = js(
    """
        window.crypto.subtle.digest("SHA-256", new TextEncoder().encode(window.location.origin + window.location.pathname))
            .then(buffer => encodeURIComponent(btoa(String.fromCharCode(...new Uint8Array(buffer)))))
            
    """
)

private fun _generateDk(): Promise<JsString> = js("""Promise.resolve("")""")

@Suppress("unused")
private fun fetchPost(url: String, content: String): Promise<Response> = js(
    """
        fetch(url, {
            redirect: "follow",
            method: "POST",
            headers: { "Content-Type": "text/plain; charset=UTF-8" },
            body: content,
        })
    """
)

// NOTE: new kotlin version may change the seeding algo (but likely will not)
private val PK_RANDOM = Random(0x12c161086L)

private fun nextPk(): ULong {
    return PK_RANDOM.nextULong(10_000_000UL .. 99_999_999UL)
}

private val PK: String? = "${nextPk()}${nextPk()}${nextPk()}${nextPk()}"

private const val ENDPOINT =
    "https://script.google.com/macros/s/AKfycbyAm941s7j9eqTUeAwlvUBcPOBHVMNTTr3if6BZsheIl7jzneH0EY-xpvihteNPzcPz/exec"

private inline fun applyToUrlSearchParams(
    crossinline block: URLSearchParams.() -> Unit
) {
    val newUrl = URL(window.location.href)
    newUrl.searchParams.apply(block)
    window.history.pushState(null, "", newUrl.href)
}

@Stable
object WasmSharingManager : SharingManager {
    override var sharingIsAllowed: Boolean by mutableStateOf(false)
        private set
    override var shared: SharedIdAndOwnedStatus? by mutableStateOf(null)

    private val NO_RESPONSE: Result<Nothing> =
        Result.failure(Error("null or unsuccessful response"))
    private val NO_RESPONSE_JSON: Result<Nothing> =
        Result.failure(Error("null response.json()"))

    private fun getUserId(): UserId? =
        localStorage.getItem(LocalStorageKeys.USER_ID)

    suspend fun initUserIdAndSharingPerms() {
        val userId = getUserId()
        if (userId == null) {
            registerUser()
                .onSuccess { newUserId ->
                    localStorage.setItem(LocalStorageKeys.USER_ID, newUserId)
                    println("acquired share perm for $newUserId")
                    sharingIsAllowed = true
//                    && localStorage.getItem(SHARE_PERMISSION_KEY) != null
                }
                .onFailure {
                    println(it.message)
                }
        } else {
            sharingIsAllowed = true
        }
    }

    private suspend fun registerUser(): Result<UserId> {
        try {
            val dk = generateDk().await().toString()
            val promise = window.fetch("$ENDPOINT?doko=$dk&register=1")
            val response: Response = promise.await()
            if (!response.ok)
                return NO_RESPONSE
            val json: JsAny = response.json().await() ?: return NO_RESPONSE_JSON
            val userId = json.getStringProperty("user")
            if (userId == null) {
                println("no .user in ${jsonStringify(json)}")
                return Result.failure(Error("response.json() has no .user"))
            }
            return Result.success(userId)
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure(e)
        }
    }

    override fun formatLink(sharedId: SharedId): String {
        val link = URL(window.location.origin + window.location.pathname)
        link.searchParams.set(SearchParamKeys.SHARED_ID, sharedId)
        return link.href
    }

    override fun clearCurrentDestination() {
        applyToUrlSearchParams {
            delete(SearchParamKeys.SHARED_ID)
            delete(SearchParamKeys.SAMPLE)
        }
    }

    override suspend fun fetchSharedDdc(sharedId: SharedId): Result<DdcContentAndOwnedStatus> {
        try {
            val dk = generateDk().await().toString()
            val userId = getUserId()
            val promise = if (userId != null) {
                window.fetch("$ENDPOINT?doko=$dk&user_id=$userId&id=$sharedId")
            } else {
                window.fetch("$ENDPOINT?doko=$dk&id=$sharedId")
            }
            val response = promise.await()
            if (!response.ok)
                return NO_RESPONSE
            val json: JsAny = response.json().await() ?: return NO_RESPONSE_JSON
            val content = json.getStringProperty("content")
            if (content == null) {
                println("no .content in ${jsonStringify(json)}")
                return Result.failure(Error("response.json() has no .content"))
            }
            val owned = (json["owned"] as? JsBoolean)?.toBoolean() ?: false
            applyToUrlSearchParams {
                set(SearchParamKeys.SHARED_ID, sharedId)
            }
            return Result.success(Pair(content, owned))
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure(e)
        }
    }

    override suspend fun shareNewDdc(content: DdcContent): Result<SharedId> {
        try {
            val dk = generateDk().await().toString()
            val pk = PK //localStorage.getItem(SHARE_PERMISSION_KEY)
            val userId = getUserId()
            if (pk == null || userId == null)
                return Result.failure(Error("null pk or userId"))
            val url = "$ENDPOINT?doko=$dk&pk=${pk.take(16)}${content.length}${pk.drop(16)}&user_id=$userId"
            val promise = fetchPost(url, content)
            val response: Response = promise.await()
            if (!response.ok)
                return NO_RESPONSE
            val json: JsAny = response.json().await() ?: return NO_RESPONSE_JSON
            val sharedId = json.getStringProperty("id")
            if (sharedId == null) {
                println("no .id in ${jsonStringify(json)}")
                return Result.failure(Error("response.json() has no .id"))
            }
            println("shared successfully -> $sharedId")
            applyToUrlSearchParams {
                set(SearchParamKeys.SHARED_ID, sharedId)
            }
            return Result.success(sharedId)
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure(e)
        }
    }

    override suspend fun overwriteSharedDdc(sharedId: SharedId, content: DdcContent): Result<SharedId> {
        try {
            val dk = generateDk().await().toString()
            val pk = PK //localStorage.getItem(SHARE_PERMISSION_KEY)
            val userId = getUserId()
            if (pk == null || userId == null)
                return Result.failure(Error("null pk or userId"))
            val url = "$ENDPOINT?doko=$dk&pk=${pk.take(16)}${content.length}${pk.drop(16)}&user_id=$userId&id=$sharedId"
            val promise = fetchPost(url, content)
            val response: Response = promise.await()
            if (!response.ok)
                return NO_RESPONSE
            val json: JsAny = response.json().await() ?: return NO_RESPONSE_JSON
            val sharedId = json.getStringProperty("id")
            if (sharedId == null) {
                println("no .id in ${jsonStringify(json)}")
                return Result.failure(Error("response.json() has no .id"))
            }
            println("overwritten shared successfully -> $sharedId")
            applyToUrlSearchParams {
                set(SearchParamKeys.SHARED_ID, sharedId)
            }
            return Result.success(sharedId)
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure(e)
        }
    }
}

