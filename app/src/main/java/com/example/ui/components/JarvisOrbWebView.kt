package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AssistantState
import com.example.model.CaptionSpeaker
import com.example.model.CaptionState
import org.json.JSONObject

/**
 * Hosts the unchanged assets/jarvis_orb.html animation inside a WebView
 * and drives it from Kotlin using setState(), setLevel(), and say().
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun JarvisOrbWebView(
    state: AssistantState,
    audioLevel: Float,
    caption: CaptionState,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }
    var hasDrivenOnce by remember { mutableStateOf(false) }
    var lastCaptionVersion by remember { mutableLongStateOf(-1L) }

    LaunchedEffect(state, pageLoaded) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageLoaded) return@LaunchedEffect
        val jsState = when (state) {
            AssistantState.LISTENING -> "listening"
            AssistantState.THINKING -> "thinking"
            AssistantState.SPEAKING -> "speaking"
            AssistantState.IDLE -> {
                if (!hasDrivenOnce) return@LaunchedEffect
                null
            }
        }
        if (jsState != null) {
            hasDrivenOnce = true
            wv.evaluateJavascript("window.setState('$jsState');", null)
        } else {
            wv.evaluateJavascript("window.setLevel(0);", null)
        }
    }

    LaunchedEffect(audioLevel, state, pageLoaded) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageLoaded) return@LaunchedEffect
        if (state != AssistantState.IDLE || hasDrivenOnce) {
            val clamped = audioLevel.coerceIn(0f, 1f)
            wv.evaluateJavascript("window.setLevel($clamped);", null)
        }
    }

    LaunchedEffect(caption.version, caption.text, caption.speaker, pageLoaded) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageLoaded) return@LaunchedEffect
        if (caption.text.isNotBlank() && caption.version != lastCaptionVersion) {
            hasDrivenOnce = true
            lastCaptionVersion = caption.version
            val quoted = JSONObject.quote(caption.text)
            val isUser = caption.speaker == CaptionSpeaker.USER
            wv.evaluateJavascript("window.say($quoted, $isUser);", null)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> webViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier.testTag("jarvis_orb_webview"),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(Color.parseColor("#06050a"))
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = true
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        pageLoaded = true
                    }
                }

                loadUrl("file:///android_asset/jarvis_orb.html")
                webViewRef = this
            }
        },
        update = { view ->
            webViewRef = view
        }
    )
}
