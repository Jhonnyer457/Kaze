package com.kaze.app.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kaze.app.data.Account
import com.kaze.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val START = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F"
private const val DONE = "music.youtube.com"

/** Goes on after the page has closed. */
private val afterwards = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** What the page shows around Google's own window. */
private class Visit {
    var host by mutableStateOf("")
    var progress by mutableFloatStateOf(0f)
    var trouble by mutableStateOf<Trouble?>(null)
    var refused by mutableStateOf("")
    var web: WebView? = null
}

private enum class Trouble(val title: String, val note: String) {
    Refused("Google refused the sign-in window here", "Google does not always allow signing in inside another app. You can use Kaze without an account."),
    Offline("The sign-in page did not load", "Check your connection."),
    Broken("The sign-in window stopped", "Android's web view could not go on."),
    NotKept("The sign-in could not be saved", "This phone's secure storage did not answer."),
}

@Composable
fun SignInScreen() {
    val context = LocalContext.current
    var turn by remember { mutableIntStateOf(0) }
    val visit = remember(turn) { Visit() }
    BackHandler { visit.web?.takeIf { visit.trouble == null && it.canGoBack() }?.goBack() ?: leave() }
    DisposableEffect(Unit) { onDispose { forgetVisit() } }

    Column(Modifier.fillMaxSize().background(Ink.Back).systemBarsPadding().imePadding()) {
        Heading(visit)
        val trouble = visit.trouble
        if (trouble != null) Notice(trouble.title, trouble.note, "Try again") { forgetVisit(); turn++ }
        else key(turn) {
            AndroidView(
                { googleWindow(it, visit) { signedIn(context.applicationContext, visit) } },
                Modifier.weight(1f).fillMaxWidth(),
                onRelease = { visit.web = null; (it as? WebView)?.run { stopLoading(); clearHistory(); clearCache(true); destroy() }; forgetVisit() },
            )
        }
    }
}

@Composable
private fun Heading(visit: Visit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.Rounded.Close, "Close sign-in") { leave() }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text("Iniciar sesión con Google", Modifier.semantics { heading() }, style = Type.Head)
            if (visit.host.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, "Secure connection", Modifier.size(13.dp), Ink.Dim)
                // The end of a host says whose it is, so that is what stays when it is too long.
                Text(visit.host, style = Type.Small, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
        }
    }
    Text("Your password goes straight to Google. Kaze never sees it.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = Type.Small)
    if (visit.refused.isNotEmpty()) Text("${visit.refused} is not part of signing in, so it was not opened.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = Type.Small, color = Ink.Bright)
    Box(Modifier.fillMaxWidth().height(3.dp)) {
        if (visit.trouble == null && visit.progress < 1f) LinearProgressIndicator({ visit.progress }, Modifier.fillMaxSize(), color = Ink.Blood, trackColor = Ink.Line, gapSize = 0.dp, drawStopIndicator = {})
    }
}

private fun leave() { if (Nav.here == Spot.SignIn) Nav.back() }

/** Nothing of the visit stays in the web view; the session lives only in Account. */
private fun forgetVisit() {
    // Throws on phones whose web view is missing or being updated; then there is nothing to forget.
    runCatching { CookieManager.getInstance().run { removeAllCookies(null); flush() }; WebStorage.getInstance().deleteAllData() }
}

/** True when the page is done with: the session was taken, or could not be kept. */
private fun signedIn(app: Context, visit: Visit): Boolean {
    val taken = runCatching { Account.take(CookieManager.getInstance().getCookie("https://$DONE")) }.getOrElse {
        Account.signOut()
        visit.trouble = Trouble.NotKept
        return true
    }
    if (!taken) return false
    forgetVisit()
    afterwards.launch { Account.refresh() }
    leave()
    Toast.makeText(app, "Signed in", Toast.LENGTH_SHORT).show()
    return true
}

private val homes = listOf("google.com", "youtube.com", "gstatic.com", "googleusercontent.com")
/** google.de, google.co.uk, google.com.au and what is under them. */
private val national = Regex("(.+\\.)?google\\.((com|co)\\.)?[a-z]{2}")

private fun isGoogle(url: Uri): Boolean {
    val host = url.host?.lowercase() ?: return false
    return url.scheme == "https" && (homes.any { host == it || host.endsWith(".$it") } || national.matches(host))
}

/** Google hosts that show pages other people made, where a password must never be typed. */
private val notGooglesOwn = listOf("googleusercontent.com", "sites.google.com", "script.google.com", "docs.google.com")

/** What may fill the whole window. */
private fun mayFill(url: Uri): Boolean {
    val host = url.host?.lowercase() ?: return false
    return isGoogle(url) && notGooglesOwn.none { host == it || host.endsWith(".$it") }
}

private fun isRejection(url: Uri) = url.path.orEmpty().contains("/rejected") || url.toString().contains("disallowed_useragent")

/** Google's page in a web view that can reach no files and hands nothing of the page to the app. A plain view stands in when the phone has no web view. */
@SuppressLint("SetJavaScriptEnabled")
private fun googleWindow(context: Context, visit: Visit, onArrived: () -> Boolean): android.view.View {
    val web = runCatching { WebView(context) }.getOrElse { visit.trouble = Trouble.Broken; return android.view.View(context) }
    WebView.setWebContentsDebuggingEnabled(false)
    web.settings.run {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setGeolocationEnabled(false)
    }
    CookieManager.getInstance().run { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) }
    web.setBackgroundColor(android.graphics.Color.BLACK)
    web.webChromeClient = object : WebChromeClient() { override fun onProgressChanged(view: WebView, percent: Int) { visit.progress = percent / 100f } }
    web.webViewClient = GoogleOnly(visit, onArrived)
    visit.web = web
    web.loadUrl(START)
    return web
}

private class GoogleOnly(private val visit: Visit, private val onArrived: () -> Boolean) : WebViewClient() {
    private var done = false

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val stop = if (request.isForMainFrame) !mayFill(request.url) else !isGoogle(request.url) && request.url.scheme != "about"
        if (stop && request.isForMainFrame) visit.refused = request.url.host ?: "That link"
        return stop
    }

    /** Also catches what the check above is not asked about, such as posted forms. Runs off the main thread. */
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        if (request.isForMainFrame && !mayFill(request.url)) WebResourceResponse("text/plain", "utf-8", "".byteInputStream()) else null

    override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) = look(view, url)
    override fun doUpdateVisitedHistory(view: WebView, url: String, again: Boolean) = look(view, url)

    private fun look(view: WebView, url: String) {
        val at = Uri.parse(url)
        if (!mayFill(at)) { view.stopLoading(); visit.host = ""; visit.refused = at.host ?: return; return }
        visit.host = at.host.orEmpty()
        visit.refused = ""
        if (isRejection(at)) visit.trouble = Trouble.Refused
    }

    override fun onPageFinished(view: WebView, url: String) {
        if (!done && visit.trouble == null && Uri.parse(url).run { scheme == "https" && host == DONE }) done = onArrived()
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame && !done) visit.trouble = Trouble.Offline
    }

    /** A bad certificate is never accepted. */
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        if (!done && error.url == view.url) visit.trouble = Trouble.Offline
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { visit.trouble = Trouble.Broken; return true }
}
