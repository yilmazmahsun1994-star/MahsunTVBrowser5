@file:Suppress("SetJavaScriptEnabled")

package com.mahsuntv05.browser

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

// ============================================================
// REKLAM ENGELLEYİCİ
// ============================================================
class AdBlocker {
    private val adDomains = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "ads.yahoo.com",
        "adnxs.com",
        "popads.net",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com"
    )

    fun isAd(url: String): Boolean {
        val host = Uri.parse(url).host?.lowercase() ?: return false
        return adDomains.any { host == it || host.endsWith(".$it") }
    }
}

// ============================================================
// VİDEO YAKALAYICI
// ============================================================
class VideoSniffer {
    private val videoExtensions = listOf(".m3u8", ".mp4", ".webm", ".mkv", ".mpd")
    private val videos = mutableStateListOf<String>()

    fun isVideo(url: String): Boolean =
        videoExtensions.any { url.substringBefore('?').endsWith(it, ignoreCase = true) }

    // Yalnızca ana iş parçacığından çağrılmalı.
    fun add(url: String) {
        videos.remove(url)
        videos.add(0, url)
        if (videos.size > 20) videos.removeAt(videos.lastIndex)
    }

    fun getVideos(): List<String> = videos.toList()
}

// ============================================================
// GEÇMİŞ VE SON KULLANILANLAR YÖNETİCİSİ
// ============================================================
class HistoryManager(context: Context) {
    private val preferences = context.getSharedPreferences("browser_data", Context.MODE_PRIVATE)
    private val history = mutableStateListOf<String>().apply {
        addAll(preferences.getString("history", "").orEmpty().lines().filter(String::isNotBlank))
    }

    fun add(url: String) {
        if (url.isNotBlank()) {
            history.remove(url)
            history.add(0, url)
            if (history.size > 50) history.removeAt(history.lastIndex)
            preferences.edit().putString("history", history.joinToString("\n")).apply()
        }
    }

    fun getHistory(): List<String> = history.toList()
    fun getRecent(): List<String> = history.take(5)
}

class BookmarkManager(context: Context) {
    private val preferences = context.getSharedPreferences("browser_data", Context.MODE_PRIVATE)
    private val bookmarks = mutableStateListOf<String>().apply {
        addAll(preferences.getString("bookmarks", "").orEmpty().lines().filter(String::isNotBlank))
    }

    fun getBookmarks(): List<String> = bookmarks.toList()

    fun contains(url: String): Boolean = url in bookmarks

    fun toggle(url: String) {
        if (url.isBlank()) return
        if (!bookmarks.remove(url)) bookmarks.add(0, url)
        preferences.edit().putString("bookmarks", bookmarks.joinToString("\n")).apply()
    }
}

// ============================================================
// ANA AKTİVİTE
// ============================================================
class MainActivity : ComponentActivity() {
    private val cursor = CursorController { event -> super.dispatchTouchEvent(event) }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        cursor.onKey(event) || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) cursor.release()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var showIntro by remember { mutableStateOf(true) }
            var showBrowser by remember { mutableStateOf(false) }
            var showExit by remember { mutableStateOf(false) }

            when {
                showIntro -> IntroSplash {
                    showIntro = false
                    showBrowser = true
                }
                showBrowser -> BrowserScreen(
                    cursor = cursor,
                    onExit = {
                        showBrowser = false
                        showExit = true
                    }
                )
                showExit -> ExitSplash {
                    finish()
                }
            }
        }
    }
}

// ============================================================
// GİRİŞ ANİMASYONU
// ============================================================
@Composable
fun IntroSplash(onFinished: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition()
    val offsetX by infiniteTransition.animateFloat(
        initialValue = -300f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )

    LaunchedEffect(Unit) {
        delay(4500)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "MAHSUN TV SPORTS SUNAR",
            color = Color(0xFFFFD700),
            fontSize = 42.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.offset(x = offsetX.dp)
        )
    }
}

// ============================================================
// ÇIKIŞ ANİMASYONU
// ============================================================
@Composable
fun ExitSplash(onFinished: () -> Unit) {
    val offsetX by rememberInfiniteTransition().animateFloat(
        initialValue = 1200f,
        targetValue = -300f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )

    LaunchedEffect(Unit) {
        delay(3500)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "MAHSUN TV SPORTS GÜLE GÜLE",
            color = Color.White,
            fontSize = 42.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.offset(x = offsetX.dp)
        )
    }
}

// ============================================================
// TARAYICI EKRANI
// ============================================================
private enum class PanelList(val title: String) {
    RECENT("Son"), HISTORY("Geçmiş"), BOOKMARKS("Yer İmleri"), VIDEOS("Video")
}

private val PanelWidth = 120.dp
private val ListWidth = 420.dp

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(cursor: CursorController, onExit: () -> Unit) {
    var showLeftPanel by remember { mutableStateOf(false) }
    var openList by remember { mutableStateOf<PanelList?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val context = LocalContext.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val adBlocker = remember { AdBlocker() }
    val videoSniffer = remember { VideoSniffer() }
    val historyManager = remember(context) { HistoryManager(context) }
    val bookmarkManager = remember(context) { BookmarkManager(context) }
    var address by remember { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun navigate() {
        val input = address.trim()
        if (input.isBlank()) return
        val parsed = Uri.parse(input)
        val url = when {
            parsed.scheme in listOf("http", "https") && !parsed.host.isNullOrBlank() -> input
            !input.contains(' ') && (input.contains('.') || input.startsWith("localhost")) ->
                "https://$input"
            else -> "https://www.google.com/search?q=${Uri.encode(input)}"
        }
        address = url
        webView?.loadUrl(url)
        keyboardController?.hide()
        closePanel()
    }

    fun closePanel() {
        showLeftPanel = false
        openList = null
    }

    fun openPanel() {
        showLeftPanel = true
        cursor.moveTo(with(density) { (PanelWidth / 2).toPx() }, cursor.position.y)
    }

    // Geri: önce liste, sonra panel, sonra önceki sayfa; geçmiş yoksa paneli aç.
    BackHandler {
        val view = webView
        when {
            openList != null -> openList = null
            showLeftPanel -> closePanel()
            view != null && view.canGoBack() -> view.goBack()
            else -> openPanel()
        }
    }

    DisposableEffect(cursor) {
        cursor.enabled = true
        cursor.onMenu = { if (showLeftPanel) closePanel() else openPanel() }
        cursor.onMoved = { x ->
            val width = if (openList != null) PanelWidth + ListWidth else PanelWidth
            if (x <= 0f) {
                showLeftPanel = true
            } else if (showLeftPanel && x > with(density) { width.toPx() }) {
                closePanel()
            }
        }
        cursor.onEdgeScroll = { x, y, delta ->
            if (openList != null) listState.dispatchRawDelta(delta)
            else webView?.scrollAt(x, y, delta)
        }
        onDispose {
            cursor.release()
            cursor.enabled = false
            cursor.onMenu = {}
            cursor.onMoved = {}
            cursor.onEdgeScroll = { _, _, _ -> }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { cursor.setBounds(it.size, it.positionInWindow()) }
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true

                    webViewClient = object : WebViewClient() {
                        // Bu metot arka plan iş parçacığında çalışır.
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url?.toString() ?: return null
                            if (adBlocker.isAd(url)) {
                                return WebResourceResponse(
                                    "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            if (videoSniffer.isVideo(url)) {
                                view?.post { videoSniffer.add(url) }
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            url?.let {
                                address = it
                                historyManager.add(it)
                            }
                            view?.evaluateJavascript(
                                "(function(){window.open=function(){return null;};window.alert=function(){};})();",
                                null
                            )
                        }
                    }

                    loadUrl("https://www.google.com")
                    webView = this
                }
            },
            onRelease = {
                webView = null
                it.destroy()
            },
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.88f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { webView?.takeIf { it.canGoBack() }?.goBack() }) {
                Text("←", color = Color.White, fontSize = 20.sp)
            }
            TextButton(onClick = { webView?.takeIf { it.canGoForward() }?.goForward() }) {
                Text("→", color = Color.White, fontSize = 20.sp)
            }
            TextButton(onClick = { webView?.reload() }) {
                Text("↻", color = Color.White, fontSize = 20.sp)
            }
            TextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Adres veya ara") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigate() })
            )
            TextButton(onClick = { navigate() }) {
                Text("Git", color = Color(0xFFFFD700))
            }
            TextButton(onClick = {
                webView?.url?.let(bookmarkManager::toggle)
            }) {
                Text(
                    if (bookmarkManager.contains(webView?.url.orEmpty())) "★" else "☆",
                    color = Color(0xFFFFD700),
                    fontSize = 20.sp
                )
            }
        }

        AnimatedVisibility(
            visible = showLeftPanel,
            enter = slideInHorizontally(initialOffsetX = { -it }),
            exit = slideOutHorizontally(targetOffsetX = { -it })
        ) {
            Row(modifier = Modifier.fillMaxHeight().padding(top = 64.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(PanelWidth)
                        .background(Color.Black.copy(alpha = 0.85f))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PanelList.values().forEach { list ->
                        TextButton(onClick = { openList = if (openList == list) null else list }) {
                            Text(
                                list.title,
                                color = if (openList == list) Color(0xFFFFD700) else Color.White
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    TextButton(onClick = onExit) {
                        Text("Kapat", color = Color.Red)
                    }
                }

                openList?.let { list ->
                    UrlList(
                        urls = when (list) {
                            PanelList.RECENT -> historyManager.getRecent()
                            PanelList.HISTORY -> historyManager.getHistory()
                            PanelList.BOOKMARKS -> bookmarkManager.getBookmarks()
                            PanelList.VIDEOS -> videoSniffer.getVideos()
                        },
                        state = listState,
                        onSelect = { url ->
                            closePanel()
                            if (list == PanelList.VIDEOS) openVideo(context, url)
                            else webView?.loadUrl(url)
                        }
                    )
                }
            }
        }

        CursorOverlay(cursor, Modifier.fillMaxSize())
    }
}

@Composable
private fun UrlList(urls: List<String>, state: LazyListState, onSelect: (String) -> Unit) {
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxHeight()
            .width(ListWidth)
            .background(Color(0xF0202020))
            .padding(8.dp)
    ) {
        if (urls.isEmpty()) {
            item { Text("Kayıt yok", color = Color.Gray, modifier = Modifier.padding(12.dp)) }
        }
        items(urls) { url ->
            Text(
                text = url,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(url) }
                    .padding(12.dp)
            )
        }
    }
}

private fun openVideo(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Video oynatıcı bulunamadı (ör. VLC kurun)", Toast.LENGTH_LONG).show()
    }
}

// Fare tekerleği olayı, sayfa içindeki kaydırılabilir alanlarda da çalışır.
private fun WebView.scrollAt(x: Float, y: Float, delta: Float) {
    val now = SystemClock.uptimeMillis()
    val properties = MotionEvent.PointerProperties().apply {
        id = 0
        toolType = MotionEvent.TOOL_TYPE_MOUSE
    }
    val coords = MotionEvent.PointerCoords().apply {
        this.x = x.coerceIn(1f, (width - 2f).coerceAtLeast(1f))
        this.y = y.coerceIn(1f, (height - 2f).coerceAtLeast(1f))
        setAxisValue(
            MotionEvent.AXIS_VSCROLL,
            -delta / ViewConfiguration.get(context).scaledVerticalScrollFactor
        )
    }
    val event = MotionEvent.obtain(
        now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(properties), arrayOf(coords),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
    )
    dispatchGenericMotionEvent(event)
    event.recycle()
}

// ============================================================
// KUMANDA İLE YÖNETİLEN İMLEÇ
// ============================================================
class CursorController(private val dispatchTouch: (MotionEvent) -> Unit) {
    var enabled = false
    var onMenu: () -> Unit = {}
    var onMoved: (x: Float) -> Unit = {}
    var onEdgeScroll: (x: Float, y: Float, delta: Float) -> Unit = { _, _, _ -> }

    var position by mutableStateOf(Offset.Zero)
        private set
    private var pressed by mutableStateOf(emptySet<Int>())
    val isMoving: Boolean get() = pressed.isNotEmpty()

    private var size = IntSize.Zero
    private var windowOffset = Offset.Zero
    private var touchDownTime = 0L
    private var touching = false

    fun setBounds(newSize: IntSize, offset: Offset) {
        if (size == IntSize.Zero) position = Offset(newSize.width / 2f, newSize.height / 2f)
        size = newSize
        windowOffset = offset
        moveTo(position.x, position.y)
    }

    fun moveTo(x: Float, y: Float) {
        position = Offset(
            x.coerceIn(0f, (size.width - 1f).coerceAtLeast(0f)),
            y.coerceIn(0f, (size.height - 1f).coerceAtLeast(0f))
        )
    }

    fun onKey(event: KeyEvent): Boolean {
        // Ekran klavyesinden gelen tuşlar web sayfasına gitmeli.
        if (!enabled || event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (!down) {
                    pressed = pressed - event.keyCode
                } else if (event.repeatCount == 0) {
                    pressed = pressed + event.keyCode
                    // Kısa basışta da imleç en az bir adım ilerlesin.
                    step(TAP_STEP_DP * density)
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A -> when {
                down && event.repeatCount == 0 -> sendTouch(MotionEvent.ACTION_DOWN)
                !down -> sendTouch(MotionEvent.ACTION_UP)
            }
            KeyEvent.KEYCODE_MENU -> if (down && event.repeatCount == 0) onMenu()
            else -> return false
        }
        return true
    }

    fun release() {
        pressed = emptySet()
        sendTouch(MotionEvent.ACTION_CANCEL)
    }

    var density = 1f

    /** Basılı yönlerde [distance] piksel ilerler; üst/alt kenarda sayfayı kaydırır. */
    fun step(distance: Float) {
        val dx = axis(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT) * distance
        val dy = axis(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN) * distance
        if (dx == 0f && dy == 0f) return
        val wantedY = position.y + dy
        moveTo(position.x + dx, wantedY)
        if (dx != 0f) onMoved(position.x)
        val overflow = wantedY - position.y
        if (overflow != 0f) onEdgeScroll(position.x, position.y, overflow)
        if (touching) sendTouch(MotionEvent.ACTION_MOVE)
    }

    private fun axis(negative: Int, positive: Int): Int =
        (if (positive in pressed) 1 else 0) - (if (negative in pressed) 1 else 0)

    private fun sendTouch(action: Int) {
        if (action == MotionEvent.ACTION_DOWN) {
            touching = true
            touchDownTime = SystemClock.uptimeMillis()
        } else if (!touching) {
            return
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) touching = false
        val point = position + windowOffset
        val event = MotionEvent.obtain(
            touchDownTime, SystemClock.uptimeMillis(), action, point.x, point.y, 0
        )
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        dispatchTouch(event)
        event.recycle()
    }

    private companion object {
        const val TAP_STEP_DP = 6f
    }
}

@Composable
fun CursorOverlay(cursor: CursorController, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    SideEffect { cursor.density = density }

    // Yalnızca yön tuşu basılıyken her karede çalışır; basılı tutuldukça hızlanır.
    LaunchedEffect(cursor.isMoving) {
        if (!cursor.isMoving) return@LaunchedEffect
        val start = withFrameNanos { it }
        var last = start
        while (true) {
            withFrameNanos { now ->
                val held = (now - start) / 1e9f
                val speed = (250f + 500f * held).coerceAtMost(900f) * density
                val elapsed = ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                cursor.step(speed * elapsed)
            }
        }
    }

    // Dokunma dinleyicisi yok: dokunuşlar alttaki sayfaya ve panele geçer.
    Canvas(modifier) {
        drawCircle(Color.Black, radius = 9.dp.toPx(), center = cursor.position)
        drawCircle(Color.White, radius = 7.dp.toPx(), center = cursor.position)
    }
}
