package id.arus.app.feature.withdraw

import id.arus.app.core.network.ApiJson
import java.net.URI
import java.net.URISyntaxException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The Saridana page (open account, withdrawal) tells how it ended by postMessage, as in the web's
// components/SaridanaIframeModal. The app shows it in a WebView and listens with a bridge script.

/** How the Saridana page ended. */
enum class SaridanaEvent { Success, Cancel, Failed, NeedConfirmation }

private val EVENTS = mapOf(
    "SARIDANA_SIGN_CONTRACT_SUCCESS" to SaridanaEvent.Success,
    "SARIDANA_WITHDRAWAL_SUCCESS" to SaridanaEvent.Success, // status authorized or succeeded
    "SARIDANA_SIGN_CONTRACT_CANCEL" to SaridanaEvent.Cancel,
    "SARIDANA_WITHDRAWAL_CANCEL" to SaridanaEvent.Cancel,
    "SARIDANA_WITHDRAWAL_FAILED" to SaridanaEvent.Failed,
    "SARIDANA_WITHDRAWAL_NEED_CONFIRMATION" to SaridanaEvent.NeedConfirmation, // awaits HRD approval
)

/** The event in a posted message (JSON, or a string holding JSON); null for anything else. */
fun saridanaEvent(message: String): SaridanaEvent? {
    var element = parse(message) ?: return null
    val inner = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (inner != null) element = parse(inner) ?: return null
    val type = ((element as? JsonObject)?.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.content
    return EVENTS[type]
}

private fun parse(text: String): JsonElement? =
    try {
        ApiJson.parseToJsonElement(text)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

/** Whether [pageUrl] is on the same origin (scheme, host, port) as the Saridana page. */
fun sameOrigin(pageUrl: String?, saridanaUrl: String): Boolean {
    val page = origin(pageUrl ?: return false) ?: return false
    return page == origin(saridanaUrl)
}

private fun origin(url: String): Triple<String, String, Int>? {
    val uri = try {
        URI(url)
    } catch (e: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val port = when {
        uri.port != -1 -> uri.port
        scheme == "https" -> 443
        scheme == "http" -> 80
        else -> -1
    }
    return Triple(scheme, host, port)
}

/** Name of the JavascriptInterface the bridge script posts to. */
const val SARIDANA_BRIDGE_NAME = "ArusSaridana"

/**
 * Run at the start of each Saridana document. A top-level WebView has `parent === window`, so the
 * page's `parent.postMessage(data, origin)` lands here whatever origin it targets.
 */
val SARIDANA_BRIDGE_JS: String = """
(function () {
  if (window.__arusSaridana) return;
  window.__arusSaridana = true;
  var original = window.postMessage.bind(window);
  window.postMessage = function (data, origin, transfer) {
    try { $SARIDANA_BRIDGE_NAME.post(typeof data === 'string' ? data : JSON.stringify(data)); } catch (e) {}
    try { return original(data, origin, transfer); } catch (e) {}
  };
})();
""".trimIndent()

/** What the Saridana page does with a navigation. */
enum class SaridanaNavigation { Stay, Browser, Block }

/**
 * Saridana's own pages, and redirects (a signing provider's hand-off, as in the web's iframe), stay
 * in the page; a link the user taps to another website opens in the browser; anything that is not
 * a website (intent://, file:, javascript:) is blocked.
 */
fun saridanaNavigation(target: String, saridanaUrl: String, userTap: Boolean): SaridanaNavigation {
    if (sameOrigin(target, saridanaUrl)) return SaridanaNavigation.Stay
    val scheme = origin(target)?.first
    if (scheme != "https" && scheme != "http") return SaridanaNavigation.Block
    return if (userTap) SaridanaNavigation.Browser else SaridanaNavigation.Stay
}

/** Camera and microphone go only to the Saridana page itself (web: the iframe's `allow`, which covers its src origin). */
fun saridanaMayCapture(requestOrigin: String?, saridanaUrl: String): Boolean = sameOrigin(requestOrigin, saridanaUrl)

/** "scheme://host[:port]" of the Saridana page, the origin rule of the bridge script; null if malformed. */
fun saridanaOriginRule(url: String): String? {
    val (scheme, host, port) = origin(url) ?: return null
    val defaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80) || port == -1
    return if (defaultPort) "$scheme://$host" else "$scheme://$host:$port"
}
