package id.arus.app.feature.withdraw.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import id.arus.app.core.ui.reportsUserActivity
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.withdraw.SARIDANA_BRIDGE_JS
import id.arus.app.feature.withdraw.SARIDANA_BRIDGE_NAME
import id.arus.app.feature.withdraw.SaridanaEvent
import id.arus.app.feature.withdraw.SaridanaNavigation
import id.arus.app.feature.withdraw.saridanaEvent
import id.arus.app.feature.withdraw.saridanaMayCapture
import id.arus.app.feature.withdraw.saridanaNavigation
import id.arus.app.feature.withdraw.sameOrigin
import id.arus.app.feature.withdraw.saridanaOriginRule

/**
 * A Saridana page over the screen (web: SaridanaIframeModal). Drawn inside the screen, not in a
 * dialog, so its touches reach MainActivity and keep the idle logout from running out.
 * ✕ and Back ask "Batalkan pengajuan?" first; "Ya, Batalkan" calls [onClose].
 */
@Composable
fun SaridanaWebPage(url: String, onEvent: (SaridanaEvent) -> Unit, onClose: () -> Unit) {
    var loaded by remember(url) { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    val currentOnEvent by rememberUpdatedState(onEvent)

    BackHandler { confirmClose = true }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x73000000)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.95f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(Color.White),
        ) {
            SaridanaWebView(
                url = url,
                onLoaded = { loaded = true },
                onMessage = { message -> saridanaEvent(message)?.let { currentOnEvent(it) } },
                modifier = Modifier.fillMaxSize(),
            )
            if (!loaded) {
                CircularProgressIndicator(color = ArusColors.Primary, modifier = Modifier.align(Alignment.Center))
            }
            IconButton(
                onClick = { confirmClose = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 16.dp)
                    .size(32.dp)
                    .background(Color(0x73000000), CircleShape),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Tutup", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }

    if (confirmClose) {
        CloseConfirmDialog(
            onCancelProcess = {
                confirmClose = false
                onClose()
            },
            onContinue = { confirmClose = false },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SaridanaWebView(
    url: String,
    onLoaded: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val currentOnMessage by rememberUpdatedState(onMessage)
    val currentOnLoaded by rememberUpdatedState(onLoaded)
    var pendingPermission by remember { mutableStateOf<PermissionRequest?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingPermission?.let { request -> grantAllowed(context, request) }
        pendingPermission = null
    }

    val webView = remember(url) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            val main = Handler(Looper.getMainLooper())
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun post(message: String?) {
                        // A JavaBridge call with JS null/undefined must not crash the app.
                        if (message == null) return
                        main.post {
                            // Only the Saridana page itself may report how it ended.
                            if (sameOrigin(this@apply.url, url)) currentOnMessage(message)
                        }
                    }
                },
                SARIDANA_BRIDGE_NAME,
            )
            // A malformed URL from the backend gets no script (and the page fails to load) instead of a crash.
            val originRule = saridanaOriginRule(url)
            val documentStart = originRule != null &&
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            if (documentStart) {
                WebViewCompat.addDocumentStartJavaScript(this, SARIDANA_BRIDGE_JS, setOf(originRule!!))
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url.toString()
                    val userTap = request.isForMainFrame && request.hasGesture() && !request.isRedirect
                    return when (saridanaNavigation(target, url, userTap)) {
                        SaridanaNavigation.Stay -> false
                        SaridanaNavigation.Browser -> {
                            openInBrowser(context, request.url)
                            true
                        }
                        SaridanaNavigation.Block -> true
                    }
                }

                override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
                    if (!documentStart && sameOrigin(pageUrl, url)) view.evaluateJavascript(SARIDANA_BRIDGE_JS, null)
                }

                override fun onPageFinished(view: WebView, pageUrl: String?) {
                    if (!documentStart && sameOrigin(pageUrl, url)) view.evaluateJavascript(SARIDANA_BRIDGE_JS, null)
                    currentOnLoaded()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    if (!saridanaMayCapture(request.origin?.toString(), url)) {
                        request.deny()
                        return
                    }
                    val needed = request.resources.mapNotNull(::androidPermission)
                    val missing = needed.filter {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        grantAllowed(context, request)
                    } else {
                        pendingPermission?.deny()
                        pendingPermission = request
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                }
            }
            loadUrl(url)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            pendingPermission?.deny()
            webView.stopLoading()
            webView.destroy()
        }
    }

    AndroidView(factory = { webView }, modifier = modifier)
}

/** Opens [uri] in a browser; nothing happens if the phone has none. */
private fun openInBrowser(context: Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No app can open it: the page simply stays where it is.
    }
}

/** Grants the camera / microphone the user allowed; the rest of the request is refused. */
private fun grantAllowed(context: Context, request: PermissionRequest) {
    val allowed = request.resources.filter { resource ->
        val permission = androidPermission(resource) ?: return@filter false
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
    if (allowed.isEmpty()) request.deny() else request.grant(allowed.toTypedArray())
}

private fun androidPermission(resource: String): String? = when (resource) {
    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
    else -> null
}

/** web: the "Batalkan pengajuan?" modal of SaridanaIframeModal. */
@Composable
private fun CloseConfirmDialog(onCancelProcess: () -> Unit, onContinue: () -> Unit) {
    Dialog(onDismissRequest = onContinue) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .reportsUserActivity(),
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "Batalkan pengajuan?",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ArusColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Proses yang sedang berjalan akan dihentikan.",
                    fontSize = 14.sp,
                    color = ArusColors.TextMuted,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogButton("Ya, Batalkan", ArusColors.Danger, onCancelProcess)
                    DialogButton("Lanjutkan Proses", ArusColors.Primary, onContinue)
                }
            }
        }
    }
}

@Composable
internal fun DialogButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
