@file:Suppress("SetJavaScriptEnabled")

package com.mahsuntv05.browser

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.Choreographer
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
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
        val host = url.substringAfter("://").substringBefore("/")
        return adDomains.any { host.contains(it) }
    }
}

// ============================================================
// VİDEO YAKALAYICI
// ============================================================
class VideoSniffer {
    private val videoExtensions = listOf(".m3u8", ".mp4", ".webm", ".mkv", ".mpd")

    fun check(url: String) {
        if (videoExtensions.any { url.contains(it, ignoreCase = true) }) {
            println("VIDEO_YAKALANDI: $url")
        }
    }
}

// ============================================================
// GEÇMİŞ VE SON KULLANILANLAR YÖNETİCİSİ
// ============================================================
class HistoryManager {
    private val history = mutableListOf<String>()

    fun add(url: String) {
        if (url.isNotBlank()) {
            history.remove(url)
            history.add(0, url)
            if (history.size > 50) history.removeAt(history.lastIndex)
        }
    }

    fun getHistory(): List<String> = history.toList()
    fun getRecent(): List<String> = history.take(5)
}

// ============================================================
// ANA AKTİVİTE
// ============================================================
class MainActivity : ComponentActivity() {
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
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(onExit: () -> Unit) {
    var showLeftPanel by remember { mutableStateOf(false) }

    val adBlocker = remember { AdBlocker() }
    val videoSniffer = remember { VideoSniffer() }
    val historyManager = remember { HistoryManager() }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true

                    webViewClient = object : WebViewClient() {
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
                            videoSniffer.check(url)
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            url?.let { historyManager.add(it) }
                            view?.evaluateJavascript(
                                "(function(){window.open=function(){return null;};window.alert=function(){};})();",
                                null
                            )
                        }
                    }

                    loadUrl("https://www.google.com")
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        AnimatedVisibility(
            visible = showLeftPanel,
            enter = slideInHorizontally(initialOffsetX = { -it }),
            exit = slideOutHorizontally(targetOffsetX = { -it })
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(120.dp)
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TextButton(onClick = { /* Son kullanılanlar */ }) {
                    Text("Son", color = Color.White)
                }
                TextButton(onClick = { /* Geçmiş */ }) {
                    Text("Geçmiş", color = Color.White)
                }
                TextButton(onClick = { /* Video yakalayıcı */ }) {
                    Text("Video", color = Color.White)
                }
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = { onExit() }) {
                    Text("Kapat", color = Color.Red)
                }
            }
        }

        CursorOverlay(
            modifier = Modifier.fillMaxSize(),
            onCursorMove = { x, _ ->
                showLeftPanel = x < 50f
            }
        )
    }
}

// ============================================================
// 60 FPS PÜRÜZSÜZ İMLEÇ
// ============================================================
@Composable
fun CursorOverlay(
    modifier: Modifier = Modifier,
    onCursorMove: (Float, Float) -> Unit
) {
    var cursorPos by remember { mutableStateOf(Offset(400f, 300f)) }
    val choreographer = remember { Choreographer.getInstance() }

    LaunchedEffect(Unit) {
        val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                onCursorMove(cursorPos.x, cursorPos.y)
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(frameCallback)
    }

    Canvas(modifier = modifier.pointerInput(Unit) {
        detectDragGestures { change, dragAmount ->
            change.consume()
            cursorPos += dragAmount
        }
    }) {
        drawCircle(
            color = Color.White,
            radius = 8f,
            center = cursorPos
        )
    }
}
