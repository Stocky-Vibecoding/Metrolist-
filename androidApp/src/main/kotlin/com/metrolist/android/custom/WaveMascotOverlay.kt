@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.metrolist.android.custom

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.metrolist.android.ui.component.AdaptiveModalBottomSheet
import com.metrolist.android.ui.component.Material3SettingsGroup
import com.metrolist.android.ui.component.Material3SettingsItem
import com.metrolist.shared.ui.components.ExpressiveSwitch
import com.metrolist.shared.ui.components.rememberModalSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.playback.SmartLoudnessController
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private object WaveRoadWarmupRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow(WaveWarmupProgress(done = 0, total = 0, isRunning = false))
    val progress: StateFlow<WaveWarmupProgress> = _progress.asStateFlow()

    @Volatile
    private var job: Job? = null

    fun start(
        engine: AiWaveEngine,
        targetCount: Int = 28,
        onFinished: (Result<Int>) -> Unit = {},
    ) {
        if (job?.isActive == true) return
        job =
            scope.launch {
                try {
                    val res =
                        engine.warmWaveForRoad(targetCount = targetCount) { p ->
                            _progress.value = p
                        }
                    withContext(Dispatchers.Main) { onFinished(res) }
                } catch (e: CancellationException) {
                    _progress.value = WaveWarmupProgress(done = 0, total = 0, isRunning = false)
                    throw e
                } catch (e: Exception) {
                    _progress.value = WaveWarmupProgress(done = 0, total = 0, isRunning = false)
                    withContext(Dispatchers.Main) { onFinished(Result.failure(e)) }
                } finally {
                    job = null
                }
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _progress.value = WaveWarmupProgress(done = 0, total = 0, isRunning = false)
    }
}

private const val VK_WEB_LOGIN_URL = "https://m.vk.ru/login"
private const val YANDEX_OAUTH_URL =
    "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"
private const val GEMINI_AI_STUDIO_URL = "https://aistudio.google.com/apikey"
private const val TELEGRAM_BOTFATHER_URL = "https://t.me/BotFather"

private const val FALLBACK_MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

private const val MASCOT_BLACK_KEY_AGSL = """
uniform shader content;
uniform float2 iResolution;

float maxRgb(float2 p) {
    half4 s = content.eval(p);
    return float(max(s.r, max(s.g, s.b)));
}

half4 main(float2 fragCoord) {
    half4 c = content.eval(fragCoord);
    float m = float(max(c.r, max(c.g, c.b)));
    float2 uv = fragCoord / max(iResolution, float2(1.0));

    float nL = maxRgb(fragCoord + float2(-4.0, 0.0));
    float nR = maxRgb(fragCoord + float2( 4.0, 0.0));
    float nU = maxRgb(fragCoord + float2( 0.0,-4.0));
    float nD = maxRgb(fragCoord + float2( 0.0, 4.0));

    bool surroundedHoriz = (nL > 0.075 && nR > 0.075);
    bool surroundedVert  = (nU > 0.075 && nD > 0.075);

    float alpha = 1.0;
    if (!surroundedHoriz && !surroundedVert) {
        alpha = smoothstep(0.022, 0.056, m);
    }

    float bottomFade = smoothstep(1.0, 0.90, uv.y);
    float sideFade = smoothstep(0.0, 0.05, uv.x) * smoothstep(1.0, 0.95, uv.x);
    alpha *= bottomFade * sideFade;

    return half4(c.rgb * half(alpha), half(alpha));
}
"""

private enum class OAuthProvider(
    val title: String,
    val authUrl: String,
) {
    VK("Вход в ВКонтакте (веб-сессия)", VK_WEB_LOGIN_URL),
    YANDEX("Вход в Яндекс.Музыку", YANDEX_OAUTH_URL),
}

private fun cleanChromeUserAgent(context: Context): String =
    runCatching { WebSettings.getDefaultUserAgent(context) }
        .getOrDefault("")
        .replace("; wv", "")
        .replace("Version/4.0 ", "")
        .trim()
        .ifBlank { FALLBACK_MOBILE_CHROME_UA }

private fun extractIntentFallbackUrl(intentUri: String): String? {
    val marker = "S.browser_fallback_url="
    val idx = intentUri.indexOf(marker)
    if (idx < 0) return null
    val encoded = intentUri.substring(idx + marker.length).substringBefore(';').trim()
    if (encoded.isBlank()) return null
    return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()?.takeIf {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    }
}

object CustomAuthWebViewHelper {
    @Volatile
    private var appContext: Context? = null

    fun registerContext(context: Context) {
        appContext = context.applicationContext
        if (VkMusicProvider.onTokenExpiredRefreshHook == null) {
            VkMusicProvider.onTokenExpiredRefreshHook = { silentRefreshVkToken() }
        }
    }

    fun extractAccessToken(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val marker = "access_token="
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        val token = url.substring(idx + marker.length).substringBefore('&').substringBefore('#').trim()
        return token.takeIf { it.length >= 20 }
    }

    fun extractOrCleanToken(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        if (VkWebSession.isCookieSession(trimmed)) {
            return trimmed.takeIf { VkWebSession.hasSessionCookie(VkWebSession.extractCookieHeader(it)) }
        }
        extractAccessToken(trimmed)?.let { return it }
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val cleaned = trimmed.removePrefix("OAuth ").removePrefix("Bearer ").trim()
        return cleaned.takeIf { it.length >= 20 && !it.contains(' ') }
    }

    fun extractOAuthError(url: String?): String? {
        if (url.isNullOrBlank() || !url.contains("error=")) return null
        val desc =
            url.substringAfter("error_description=", "")
                .substringBefore('&')
                .substringBefore('#')
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val code =
            url.substringAfter("error=", "")
                .substringBefore('&')
                .substringBefore('#')
                .takeIf { it.isNotBlank() }
        return listOfNotNull(code, desc).joinToString(": ").takeIf { it.isNotBlank() }
    }

    suspend fun silentRefreshVkToken(): String? {
        val liveCookies = VkWebSession.collectCookiesFromWebView()
        if (!VkWebSession.hasSessionCookie(liveCookies)) return null
        val tokenData = VkWebSession.exchangeCookieForWebToken(liveCookies) ?: return null
        if (tokenData.accessToken.isBlank()) return null
        return VkWebSession.COOKIE_PREFIX + liveCookies
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ServiceOAuthWebViewDialog(
    provider: OAuthProvider,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val targetUrl = provider.authUrl
    var loadProgress by remember { mutableIntStateOf(10) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusHint by remember { mutableStateOf<String?>(null) }
    var isVerifyingVk by remember { mutableStateOf(false) }
    var delivered by remember { mutableStateOf(false) }
    var lastCheckedCookieHash by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun tryCaptureVkCookies(manual: Boolean) {
        if (delivered || isVerifyingVk) return
        runCatching { CookieManager.getInstance().flush() }
        val cookies = VkWebSession.collectCookiesFromWebView()
        if (!VkWebSession.hasSessionCookie(cookies)) {
            if (manual) {
                errorMessage = "Сначала войди в аккаунт ВК на странице ниже"
            }
            return
        }
        val hash = cookies.hashCode()
        if (!manual && hash == lastCheckedCookieHash) return
        lastCheckedCookieHash = hash
        isVerifyingVk = true
        errorMessage = null
        statusHint = "Получаю веб-токен ВК…"
        scope.launch {
            val tokenData = VkWebSession.exchangeCookieForWebToken(cookies)
            isVerifyingVk = false
            if (tokenData != null && !delivered) {
                delivered = true
                webViewRef?.stopLoading()
                onTokenCaptured(VkWebSession.COOKIE_PREFIX + cookies)
            } else {
                statusHint = null
                if (manual) {
                    errorMessage = "Не удалось получить web_token — убедись, что вход выполнен (и VPN выключен)"
                }
            }
        }
    }

    LaunchedEffect(provider) {
        if (provider != OAuthProvider.VK) return@LaunchedEffect
        while (!delivered) {
            delay(2_500L)
            if (!delivered && !isVerifyingVk) {
                tryCaptureVkCookies(manual = false)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(top = 24.dp),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text =
                                errorMessage
                                    ?: statusHint
                                    ?: if (provider == OAuthProvider.VK) {
                                        "Войди в ВК — веб-сессия подхватится автоматически"
                                    } else {
                                        "Войди в аккаунт — токен подхватится автоматически"
                                    },
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                if (errorMessage != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Закрыть")
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (provider == OAuthProvider.VK) {
                        Button(
                            enabled = !isVerifyingVk,
                            onClick = { tryCaptureVkCookies(manual = true) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(if (isVerifyingVk) "Проверяю…" else "Завершить вход")
                        }
                        OutlinedButton(
                            enabled = !isVerifyingVk,
                            onClick = {
                                errorMessage = null
                                statusHint = "Открываю страницу входа ВК…"
                                webViewRef?.loadUrl(VK_WEB_LOGIN_URL)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("Форма входа")
                        }
                        OutlinedButton(
                            enabled = !isVerifyingVk,
                            onClick = {
                                errorMessage = null
                                statusHint = "Очистил куки — войди заново"
                                lastCheckedCookieHash = 0
                                VkWebSession.clearWebViewVkCookies()
                                webViewRef?.clearCache(true)
                                webViewRef?.clearHistory()
                                webViewRef?.loadUrl(VK_WEB_LOGIN_URL)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("Сменить аккаунт")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                    Toast.makeText(
                                        context,
                                        "После входа скопируй ссылку и нажми «Вставить токен»",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }.onFailure {
                                    Toast.makeText(context, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("В браузере")
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                val extracted = CustomAuthWebViewHelper.extractOrCleanToken(clip)
                                if (extracted != null && !delivered) {
                                    delivered = true
                                    onTokenCaptured(extracted)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "В буфере нет токена (скопируй URL с access_token=)",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("Вставить токен")
                        }
                    }
                }

                if (loadProgress in 1..99 || isVerifyingVk) {
                    LinearProgressIndicator(
                        progress = { if (isVerifyingVk) 0.85f else loadProgress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    HorizontalDivider()
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams =
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                javaScriptCanOpenWindowsAutomatically = true
                                setSupportMultipleWindows(true)
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                userAgentString =
                                    if (provider == OAuthProvider.VK) {
                                        VkWebSession.WEB_CHROME_UA
                                    } else {
                                        cleanChromeUserAgent(ctx)
                                    }
                            }
                            webChromeClient =
                                object : WebChromeClient() {
                                    override fun onProgressChanged(
                                        view: WebView?,
                                        newProgress: Int,
                                    ) {
                                        loadProgress = newProgress
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?,
                                    ): Boolean {
                                        val parentView = view ?: return false
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val popup =
                                            WebView(parentView.context).apply {
                                                webViewClient =
                                                    object : WebViewClient() {
                                                        override fun shouldOverrideUrlLoading(
                                                            popupView: WebView?,
                                                            req: WebResourceRequest?,
                                                        ): Boolean {
                                                            val rawUrl = req?.url?.toString().orEmpty()
                                                            val popupScheme = req?.url?.scheme?.lowercase().orEmpty()
                                                            when {
                                                                popupScheme == "http" || popupScheme == "https" -> {
                                                                    parentView.loadUrl(rawUrl)
                                                                }
                                                                popupScheme == "intent" -> {
                                                                    val fb = extractIntentFallbackUrl(rawUrl)
                                                                    if (fb != null) {
                                                                        parentView.loadUrl(fb)
                                                                    } else if (provider == OAuthProvider.VK) {
                                                                        parentView.loadUrl(VK_WEB_LOGIN_URL)
                                                                    }
                                                                }
                                                                provider == OAuthProvider.VK -> {
                                                                    parentView.loadUrl(VK_WEB_LOGIN_URL)
                                                                }
                                                            }
                                                            runCatching { popupView?.destroy() }
                                                            return true
                                                        }
                                                    }
                                            }
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }
                                }
                            webViewClient =
                                object : WebViewClient() {
                                    private fun checkYandexUrl(
                                        view: WebView?,
                                        url: String?,
                                    ): Boolean {
                                        if (url.isNullOrBlank()) return false
                                        val token = CustomAuthWebViewHelper.extractAccessToken(url)
                                        if (token != null && !delivered) {
                                            delivered = true
                                            view?.stopLoading()
                                            CookieManager.getInstance().flush()
                                            onTokenCaptured(token)
                                            return true
                                        }
                                        val oauthErr = CustomAuthWebViewHelper.extractOAuthError(url)
                                        if (oauthErr != null) {
                                            errorMessage = "Ошибка OAuth: $oauthErr (попробуй «В браузере»)"
                                        }
                                        return false
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val u = request?.url?.toString() ?: return false
                                        if (provider == OAuthProvider.YANDEX && checkYandexUrl(view, u)) return true
                                        val scheme = request.url?.scheme?.lowercase().orEmpty()
                                        if (scheme == "intent") {
                                            val fallback = extractIntentFallbackUrl(u)
                                            if (fallback != null) {
                                                view?.loadUrl(fallback)
                                            } else if (provider == OAuthProvider.VK) {
                                                view?.loadUrl(VK_WEB_LOGIN_URL)
                                            }
                                            return true
                                        }
                                        if (scheme != "http" && scheme != "https") {
                                            if (provider == OAuthProvider.VK &&
                                                (scheme == "vk" || scheme == "vkauth" || scheme == "vkid" || scheme == "vkontakte")
                                            ) {
                                                view?.loadUrl(VK_WEB_LOGIN_URL)
                                            }
                                            return true
                                        }
                                        return false
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean,
                                    ) {
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                        if (provider == OAuthProvider.VK) {
                                            val lower = url.orEmpty().lowercase()
                                            if (lower.contains("vk.ru") || lower.contains("vk.com")) {
                                                tryCaptureVkCookies(manual = false)
                                            }
                                        }
                                    }

                                    override fun onPageFinished(
                                        view: WebView?,
                                        url: String?,
                                    ) {
                                        loadProgress = 100
                                        if (provider == OAuthProvider.VK) {
                                            val lower = url.orEmpty().lowercase()
                                            if (lower.contains("vk.ru") || lower.contains("vk.com")) {
                                                tryCaptureVkCookies(manual = false)
                                            }
                                        } else {
                                            checkYandexUrl(view, url)
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            loadProgress = 100
                                            errorMessage =
                                                if (provider == OAuthProvider.VK) {
                                                    "Не грузится (${error?.description ?: "ошибка сети"}) — проверь сеть/VPN"
                                                } else {
                                                    "Не грузится (${error?.description ?: "ошибка сети"}) — попробуй «В браузере»"
                                                }
                                        }
                                    }
                                }
                            webViewRef = this
                            loadUrl(targetUrl)
                        }
                    },
                    onRelease = { webView ->
                        if (webViewRef === webView) webViewRef = null
                        runCatching {
                            webView.stopLoading()
                            webView.loadUrl("about:blank")
                            webView.removeAllViews()
                            webView.destroy()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}

private fun pickFallbackMascotPhrase(
    mood: WaveMood,
    lastPhrase: String?,
): String {
    val pool =
        when (mood) {
            WaveMood.DRIVE ->
                listOf(
                    "О, вот это уже пошёл нормальный темп!",
                    "Добавляй громкости, этот трек тащит.",
                    "Погнали — ритм прям то что надо.",
                    "Вот под такой вайб не заскучаешь.",
                    "Хороший разгон, держим волну!",
                )

            WaveMood.NIGHT ->
                listOf(
                    "Ночной вайб — мой любимый режим.",
                    "Идеально под фонари и пустую дорогу.",
                    "Атмосфера на максимуме, слушаем дальше.",
                    "Тёмный, глубокий звук — прямо в точку.",
                    "Тишина вокруг, и только этот бит в наушниках.",
                )

            WaveMood.HARD_BASS ->
                listOf(
                    "Осторожнее, саб сейчас всё вокруг потрясёт!",
                    "Вот это жир — бас прямо в грудь.",
                    "808 отрабатывает на все сто.",
                    "Наушники держатся? Качает знатно!",
                    "Плотнейший звук, не переключай.",
                )

            WaveMood.CHILL ->
                listOf(
                    "Расслабляемся и ловим спокойный поток.",
                    "Мягко заходит, никуда не спешим.",
                    "Уютный трек — можно просто выдохнуть.",
                    "Лёгкий вайб, идеальный фон.",
                    "Плавно идём дальше по волне.",
                )

            WaveMood.SAD ->
                listOf(
                    "Чувствуется настроение… побуду рядом.",
                    "Сильный трек, прямо за душу берёт.",
                    "Иногда именно такая музыка и нужна.",
                    "Тихо слушаем, без лишних слов.",
                    "Глубокая подача, цепляет.",
                )

            WaveMood.ANY ->
                listOf(
                    "О, этот трек хорошо зашёл!",
                    "Ловлю ритм — дальше будет не хуже.",
                    "Кайфовое звучание, оставляем в потоке.",
                    "Вот за такое я и люблю твою волну.",
                    "Настроена на твой вкус — слушаем!",
                    "Прямо в настроение попало.",
                    "Классный переход, держим этот вайб.",
                )
        }
    val candidates = pool.filterNot { it == lastPhrase }
    return (candidates.ifEmpty { pool }).random()
}

@Composable
fun WaveHomeScreen(
    configStore: CustomConfigStore,
    aiWaveEngine: AiWaveEngine,
    geminiClient: GeminiClient,
    @Suppress("UNUSED_PARAMETER") yandexProvider: YandexMusicProvider,
    @Suppress("UNUSED_PARAMETER") vkProvider: VkMusicProvider,
    playerConnection: PlayerConnection?,
    bottomInset: Dp,
    onExpandPlayer: () -> Unit,
    isScreenActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by configStore.config.collectAsState()
    val isGenerating by aiWaveEngine.isGeneratingWave.collectAsState()
    val waveStatus by aiWaveEngine.statusText.collectAsState()
    val diagnosticsRevision by ResolverDiagnostics.revision.collectAsState()

    DisposableEffect(context) {
        CustomAuthWebViewHelper.registerContext(context)
        SmartLoudnessController.init(context)
        onDispose { }
    }

    val phraseBank = remember(context, geminiClient) { MascotPhraseBank(context.applicationContext, geminiClient) }

    val currentSong by playerConnection?.currentSong?.collectAsState(initial = null) ?: remember { mutableStateOf(null) }
    val isPlaying by playerConnection?.isPlaying?.collectAsState(initial = false) ?: remember { mutableStateOf(false) }
    val playbackResource by playerConnection?.currentPlaybackResource?.collectAsState(initial = null) ?: remember { mutableStateOf(null) }
    val queueTitle by playerConnection?.queueTitle?.collectAsState(initial = null) ?: remember { mutableStateOf(null) }

    val isPlayingWave = queueTitle == "Моя волна"
    val isOutsideWave = currentSong != null && !isPlayingWave

    val likedIds by SongLikeState.likedSongIdsForDisplay.collectAsState(initial = SongLikeState.likedSongIds)
    val isCurrentLiked = currentSong?.id?.let { it in likedIds } == true

    var mascotPhrase by remember { mutableStateOf<String?>(null) }
    var eventBubbleText by remember { mutableStateOf<String?>(null) }
    var lastPhraseSongId by remember { mutableStateOf<String?>(null) }
    var waveGenJob by remember { mutableStateOf<Job?>(null) }
    var phraseRefreshJob by remember { mutableStateOf<Job?>(null) }
    var showWaveSettingsSheet by remember { mutableStateOf(false) }
    var showSourcePickerSheet by remember { mutableStateOf(false) }
    var pivotPulseTrigger by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    val latestMascotEvent by MascotEventPhrases.latestEvent.collectAsState()
    val warmupProgress by WaveRoadWarmupRunner.progress.collectAsState()

    val rawVideoActive = isScreenActive && !showWaveSettingsSheet && !showSourcePickerSheet
    var isMascotVideoActive by remember { mutableStateOf(rawVideoActive) }
    LaunchedEffect(rawVideoActive) {
        if (!rawVideoActive) {
            isMascotVideoActive = false
        } else {
            delay(260L)
            isMascotVideoActive = true
        }
    }

    fun currentMascotMoodLabel(): String =
        listOfNotNull(
            cfg.waveMood.takeIf { it != WaveMood.ANY }?.label,
            cfg.waveEra.takeIf { it != WaveEra.ANY }?.label,
        ).joinToString(", ").ifBlank { cfg.waveMood.label }

    LaunchedEffect(latestMascotEvent?.id) {
        val ev = latestMascotEvent ?: return@LaunchedEffect
        eventBubbleText = ev.text
        delay(6_500L)
        if (eventBubbleText == ev.text) {
            eventBubbleText = null
        }
        MascotEventPhrases.consume(ev.id)
    }

    LaunchedEffect(currentSong?.id, isPlaying) {
        val song = currentSong
        if (song == null) {
            mascotPhrase = null
            lastPhraseSongId = null
            return@LaunchedEffect
        }
        // Спящий маскот (на паузе) не тратит квоту Gemini
        if (!isPlaying) {
            return@LaunchedEffect
        }
        if (song.id == lastPhraseSongId && !mascotPhrase.isNullOrBlank()) {
            return@LaunchedEffect
        }
        val previousPhrase = mascotPhrase
        lastPhraseSongId = song.id
        mascotPhrase = null
        delay(650L)
        if (currentSong?.id != song.id || !isPlaying) return@LaunchedEffect

        val artist = song.artists.joinToString(", ") { it.name }.trim()
        val bankPhrase =
            try {
                phraseBank.nextPhraseForTrack(
                    artist = artist,
                    title = song.title,
                    moodKey = cfg.waveMood.name,
                    moodLabel = currentMascotMoodLabel(),
                    hasGeminiKey = cfg.geminiApiKey.isNotBlank(),
                    forceFresh = false,
                )?.trim()?.takeIf { it.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        if (currentSong?.id == song.id) {
            mascotPhrase = bankPhrase ?: pickFallbackMascotPhrase(cfg.waveMood, previousPhrase)
        }
    }

    fun refreshMascotPhraseOnTap() {
        val song = currentSong ?: return
        if (isGenerating || !waveStatus.isNullOrBlank() || !isPlaying) return
        val previousPhrase = mascotPhrase
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        phraseRefreshJob?.cancel()
        phraseRefreshJob =
            scope.launch {
                val fresh =
                    try {
                        phraseBank.nextPhraseForTrack(
                            artist = artist,
                            title = song.title,
                            moodKey = cfg.waveMood.name,
                            moodLabel = currentMascotMoodLabel(),
                            hasGeminiKey = cfg.geminiApiKey.isNotBlank(),
                            forceFresh = true,
                        )?.trim()?.takeIf { it.isNotBlank() && it != previousPhrase }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (currentSong?.id == song.id) {
                    eventBubbleText = null
                    mascotPhrase = fresh ?: pickFallbackMascotPhrase(cfg.waveMood, previousPhrase)
                }
            }
    }

    fun regenerateWave() {
        val conn = playerConnection ?: return
        val startSongId = currentSong?.id
        val startQueueTitle = conn.queueTitle.value
        val excludeCurrent = setOfNotNull(startSongId)
        val keepCurrentPlaying =
            currentSong != null && (isPlaying || conn.isPlaying.value || conn.playbackState.value.name == "BUFFERING")
        MascotEventPhrases.emitLateNightIfApplicable()

        if (!PlaybackNetworkStateStore.current.connected) {
            waveGenJob?.cancel()
            val offlineSongs = aiWaveEngine.buildOfflineWaveSongs(excludeIds = excludeCurrent, limit = 24)
            if (offlineSongs.isEmpty()) {
                Toast.makeText(context, "Нет интернета — локальный кэш волны пуст", Toast.LENGTH_SHORT).show()
                return
            }
            if (keepCurrentPlaying) {
                conn.replaceUpcomingWaveQueue(offlineSongs, promoteWaveTitle = true)
                conn.markWaveOfflineFallback(true)
            } else {
                conn.playQueue(
                    songs = offlineSongs,
                    queueTitle = "Моя волна",
                    finite = false,
                    forceStartPlaying = true,
                )
                conn.markWaveOfflineFallback(true)
            }
            MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
            return
        }

        // Если трек уже играет — не обрываем его: даём спокойно доиграть, а следующий трек сразу будет с новой волны.
        // Если плеер на паузе/пустой — подкидываем 1–2 подходящих трека мгновенно.
        val instantSeed = aiWaveEngine.buildFilterMatchedStarter(excludeIds = excludeCurrent, limit = 2)
        val hasInstantSeed = instantSeed.isNotEmpty()
        if (keepCurrentPlaying) {
            if (hasInstantSeed) {
                conn.replaceUpcomingWaveQueue(instantSeed, promoteWaveTitle = true)
            }
        } else if (hasInstantSeed) {
            conn.playQueue(
                songs = instantSeed,
                queueTitle = "Моя волна",
                finite = false,
                forceStartPlaying = true,
            )
        }
        val effectiveExclude =
            if (keepCurrentPlaying) {
                excludeCurrent
            } else {
                excludeCurrent + instantSeed.mapTo(HashSet()) { it.id }
            }
        val effectiveExcludeKeys =
            buildSet {
                currentSong?.let { s ->
                    val art = s.artists.joinToString(", ") { it.name }.trim()
                    CustomConfigStore.buildCanonicalTrackKey(art, s.title).takeIf(String::isNotBlank)?.let(::add)
                }
                if (!keepCurrentPlaying) {
                    instantSeed.forEach { s ->
                        val art = s.artists.joinToString(", ") { it.name }.trim()
                        CustomConfigStore.buildCanonicalTrackKey(art, s.title).takeIf(String::isNotBlank)?.let(::add)
                    }
                }
            }
        val currentQueueLabels =
            listOfNotNull(
                currentSong?.let { s ->
                    val art = s.artists.joinToString(", ") { it.name }.trim()
                    if (art.isNotBlank()) "$art — ${s.title}" else s.title
                },
            )

        fun canApplyWaveToPlayer(): Boolean {
            val activeTitle = conn.queueTitle.value
            val activeSongId = conn.currentSong.value?.id
            val stillOnStartTrack = activeTitle == startQueueTitle && activeSongId == startSongId
            val alreadyInWave = activeTitle?.startsWith("Моя волна") == true
            return stillOnStartTrack || alreadyInWave
        }

        waveGenJob?.cancel()
        waveGenJob =
            scope.launch {
                var earlyStarted = hasInstantSeed || keepCurrentPlaying
                aiWaveEngine
                    .generateWaveSongs(
                        backgroundLabel = hasInstantSeed || keepCurrentPlaying,
                        excludeIds = effectiveExclude,
                        excludeTrackKeys = effectiveExcludeKeys,
                        recentQueueLabels = currentQueueLabels,
                        onEarlyBatchReady = { early ->
                            if (keepCurrentPlaying) {
                                if (canApplyWaveToPlayer()) {
                                    conn.replaceUpcomingWaveQueue(early, promoteWaveTitle = true)
                                }
                            } else if (hasInstantSeed) {
                                if (conn.queueTitle.value?.startsWith("Моя волна") == true) {
                                    conn.replaceUpcomingWaveQueue(early)
                                }
                            } else if (canApplyWaveToPlayer()) {
                                earlyStarted = true
                                conn.playQueue(
                                    songs = early,
                                    queueTitle = "Моя волна",
                                    finite = false,
                                    forceStartPlaying = true,
                                )
                            }
                        },
                    ).onSuccess { fresh ->
                        val isOfflineNow = !PlaybackNetworkStateStore.current.connected
                        if (keepCurrentPlaying) {
                            if (canApplyWaveToPlayer()) {
                                conn.replaceUpcomingWaveQueue(fresh, promoteWaveTitle = true)
                                if (isOfflineNow) conn.markWaveOfflineFallback(true)
                            }
                        } else if (earlyStarted) {
                            if (conn.queueTitle.value?.startsWith("Моя волна") == true) {
                                conn.replaceUpcomingWaveQueue(fresh)
                                if (isOfflineNow) conn.markWaveOfflineFallback(true)
                            }
                        } else if (canApplyWaveToPlayer()) {
                            conn.playQueue(
                                songs = fresh,
                                queueTitle = "Моя волна",
                                finite = false,
                                forceStartPlaying = true,
                            )
                            if (isOfflineNow) conn.markWaveOfflineFallback(true)
                        }
                    }.onFailure { err ->
                        if (!earlyStarted && canApplyWaveToPlayer()) {
                            val offlineFallback = aiWaveEngine.buildOfflineWaveSongs(excludeIds = excludeCurrent, limit = 20)
                            if (offlineFallback.isNotEmpty()) {
                                conn.playQueue(
                                    songs = offlineFallback,
                                    queueTitle = "Моя волна",
                                    finite = false,
                                    forceStartPlaying = true,
                                )
                                conn.markWaveOfflineFallback(true)
                                MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
                            } else {
                                Toast.makeText(context, err.message ?: "Не удалось обновить волну", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
            }
    }

    fun pivotWaveManually() {
        val conn = playerConnection ?: return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        pivotPulseTrigger += 1
        MascotEventPhrases.emit(MascotEventType.MANUAL_PIVOT)

        val startSongId = currentSong?.id
        val startQueueTitle = conn.queueTitle.value
        val excludeCurrent = setOfNotNull(startSongId)
        val keepCurrentPlaying =
            currentSong != null && (isPlaying || conn.isPlaying.value || conn.playbackState.value.name == "BUFFERING")

        if (!PlaybackNetworkStateStore.current.connected) {
            waveGenJob?.cancel()
            val offlineSongs = aiWaveEngine.buildOfflineWaveSongs(excludeIds = excludeCurrent, limit = 24)
            if (offlineSongs.isEmpty()) {
                Toast.makeText(context, "Нет интернета — локальный кэш волны пуст", Toast.LENGTH_SHORT).show()
                return
            }
            if (keepCurrentPlaying) {
                conn.replaceUpcomingWaveQueue(offlineSongs, promoteWaveTitle = true)
            } else {
                conn.playQueue(
                    songs = offlineSongs,
                    queueTitle = "Моя волна",
                    finite = false,
                    forceStartPlaying = true,
                )
            }
            conn.markWaveOfflineFallback(true)
            MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
            return
        }

        fun canApplyWaveToPlayer(): Boolean {
            val activeTitle = conn.queueTitle.value
            val activeSongId = conn.currentSong.value?.id
            val stillOnStartTrack = activeTitle == startQueueTitle && activeSongId == startSongId
            val alreadyInWave = activeTitle?.startsWith("Моя волна") == true
            return stillOnStartTrack || alreadyInWave
        }

        // Если трек уже играет — не обрываем его по середине: он спокойно доигрывает до конца,
        // а следующий трек сразу пойдёт уже из новой развёрнутой волны.
        waveGenJob?.cancel()
        waveGenJob =
            scope.launch {
                var earlyStarted = keepCurrentPlaying
                val pivotExcludeKeys =
                    setOfNotNull(
                        currentSong?.let { s ->
                            val art = s.artists.joinToString(", ") { it.name }.trim()
                            CustomConfigStore.buildCanonicalTrackKey(art, s.title).takeIf(String::isNotBlank)
                        },
                    )
                val pivotLabels =
                    listOfNotNull(
                        currentSong?.let { s ->
                            val art = s.artists.joinToString(", ") { it.name }.trim()
                            if (art.isNotBlank()) "$art — ${s.title}" else s.title
                        },
                    )
                aiWaveEngine
                    .generateWaveSongs(
                        backgroundLabel = false,
                        pivotVibe = true,
                        isManualPivot = true,
                        excludeIds = excludeCurrent,
                        excludeTrackKeys = pivotExcludeKeys,
                        recentQueueLabels = pivotLabels,
                        onEarlyBatchReady = { early ->
                            if (keepCurrentPlaying) {
                                if (canApplyWaveToPlayer()) {
                                    conn.replaceUpcomingWaveQueue(early, promoteWaveTitle = true)
                                }
                            } else if (canApplyWaveToPlayer()) {
                                earlyStarted = true
                                conn.playQueue(
                                    songs = early,
                                    queueTitle = "Моя волна",
                                    finite = false,
                                    forceStartPlaying = true,
                                )
                            }
                        },
                    ).onSuccess { fresh ->
                        val isOfflineNow = !PlaybackNetworkStateStore.current.connected
                        if (keepCurrentPlaying) {
                            if (canApplyWaveToPlayer()) {
                                conn.replaceUpcomingWaveQueue(fresh, promoteWaveTitle = true)
                                if (isOfflineNow) conn.markWaveOfflineFallback(true)
                            }
                        } else if (earlyStarted) {
                            if (conn.queueTitle.value?.startsWith("Моя волна") == true) {
                                conn.replaceUpcomingWaveQueue(fresh)
                                if (isOfflineNow) conn.markWaveOfflineFallback(true)
                            }
                        } else if (canApplyWaveToPlayer()) {
                            conn.playQueue(
                                songs = fresh,
                                queueTitle = "Моя волна",
                                finite = false,
                                forceStartPlaying = true,
                            )
                            if (isOfflineNow) conn.markWaveOfflineFallback(true)
                        }
                    }.onFailure { err ->
                        if (!earlyStarted && canApplyWaveToPlayer()) {
                            val offlineFallback = aiWaveEngine.buildOfflineWaveSongs(excludeIds = excludeCurrent, limit = 20)
                            if (!PlaybackNetworkStateStore.current.connected && offlineFallback.isNotEmpty()) {
                                conn.playQueue(
                                    songs = offlineFallback,
                                    queueTitle = "Моя волна",
                                    finite = false,
                                    forceStartPlaying = true,
                                )
                                conn.markWaveOfflineFallback(true)
                                MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
                            } else {
                                Toast.makeText(context, err.message ?: "Не удалось развернуть волну", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
            }
    }

    fun resumeOrStartWave() {
        val conn = playerConnection ?: return
        waveGenJob?.cancel()
        MascotEventPhrases.emitLateNightIfApplicable()
        if (conn.restoreSavedWaveSession()) {
            return
        }
        val excludeCurrent = setOfNotNull(currentSong?.id)
        if (!PlaybackNetworkStateStore.current.connected) {
            val offlineSongs = aiWaveEngine.buildOfflineWaveSongs(excludeIds = excludeCurrent, limit = 24)
            if (offlineSongs.isNotEmpty()) {
                conn.playQueue(
                    songs = offlineSongs,
                    queueTitle = "Моя волна",
                    finite = false,
                    forceStartPlaying = true,
                )
                conn.markWaveOfflineFallback(true)
                MascotEventPhrases.emit(MascotEventType.OFFLINE_WAVE_FALLBACK)
            } else {
                Toast.makeText(context, "Нет интернета — сначала кэшируй или прогрей волну", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val starter = aiWaveEngine.buildInstantStarterDetailed(excludeIds = excludeCurrent, limit = 40)
        if (starter.songs.isEmpty()) {
            regenerateWave()
            return
        }

        // Если это реальная сохранённая волна и в ней ещё достаточно непроигранных треков — продолжаем её
        if (starter.isFromSavedWave) {
            val unplayed =
                starter.songs.filterNot { song ->
                    val artist = song.artists.joinToString(", ") { it.name }.trim()
                    configStore.isTrackInRecentCooldown(artist, song.title)
                }
            if (unplayed.size >= 4) {
                conn.playQueue(
                    songs = unplayed,
                    queueTitle = "Моя волна",
                    finite = false,
                    forceStartPlaying = true,
                )
                return
            }
        }

        // Стартуем мгновенно (с приоритетом треков вне 12ч антиповтора), а хвост сразу тихо заменяем свежей ИИ-волной
        val unplayedStarter =
            starter.songs.filterNot { song ->
                val artist = song.artists.joinToString(", ") { it.name }.trim()
                configStore.isTrackInRecentCooldown(artist, song.title)
            }
        val quickStarter = unplayedStarter.ifEmpty { starter.songs }.take(12)
        conn.playQueue(
            songs = quickStarter,
            queueTitle = "Моя волна",
            finite = false,
            forceStartPlaying = true,
        )
        val firstStarter = quickStarter.firstOrNull()
        val excludeForFresh = excludeCurrent + setOfNotNull(firstStarter?.id)
        val excludeKeysForFresh =
            setOfNotNull(
                firstStarter?.let { s ->
                    val art = s.artists.joinToString(", ") { it.name }.trim()
                    CustomConfigStore.buildCanonicalTrackKey(art, s.title).takeIf(String::isNotBlank)
                },
            )
        val freshLabels =
            listOfNotNull(
                firstStarter?.let { s ->
                    val art = s.artists.joinToString(", ") { it.name }.trim()
                    if (art.isNotBlank()) "$art — ${s.title}" else s.title
                },
            )
        waveGenJob?.cancel()
        waveGenJob =
            scope.launch {
                aiWaveEngine
                    .generateWaveSongs(
                        backgroundLabel = true,
                        excludeIds = excludeForFresh,
                        excludeTrackKeys = excludeKeysForFresh,
                        recentQueueLabels = freshLabels,
                        onEarlyBatchReady = { early ->
                            if (conn.queueTitle.value == "Моя волна") {
                                conn.replaceUpcomingWaveQueue(early)
                            }
                        },
                    ).onSuccess { fresh ->
                        if (conn.queueTitle.value == "Моя волна") {
                            conn.replaceUpcomingWaveQueue(fresh)
                        }
                    }
            }
    }

    fun startOrToggleWave() {
        if (currentSong != null && playerConnection != null) {
            if (!isPlaying) MascotEventPhrases.emitLateNightIfApplicable()
            playerConnection.togglePlayPause()
            return
        }
        resumeOrStartWave()
    }

    val activeBubbleText =
        when {
            !eventBubbleText.isNullOrBlank() && latestMascotEvent?.type == MascotEventType.MANUAL_PIVOT -> eventBubbleText
            !waveStatus.isNullOrBlank() -> waveStatus
            isGenerating -> "Подбираю волну…"
            !eventBubbleText.isNullOrBlank() -> eventBubbleText
            isPlaying && !mascotPhrase.isNullOrBlank() -> mascotPhrase
            else -> null
        }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val qualityBadge =
        remember(diagnosticsRevision, currentSong?.id, playbackResource?.clientName, playbackResource?.bitrate, playbackResource?.mimeType) {
            ResolverDiagnostics.qualityLabelFor(
                videoId = currentSong?.id,
                clientName = playbackResource?.clientName,
                bitrate = playbackResource?.bitrate,
                mimeType = playbackResource?.mimeType,
            )
        }

    val activeContextLabel =
        remember(queueTitle, currentSong?.title) {
            queueTitle?.takeIf { it.isNotBlank() } ?: currentSong?.title.orEmpty()
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .padding(top = statusBarTop + 8.dp, bottom = bottomInset + 12.dp, start = 16.dp, end = 16.dp),
    ) {
        val isWideLayout = maxWidth >= 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Моя волна",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!qualityBadge.isNullOrBlank()) {
                    NativeSourceBadge(
                        label = qualityBadge,
                        onClick = { if (currentSong != null) showSourcePickerSheet = true },
                    )
                }
            }

            AnimatedVisibility(
                visible = isOutsideWave && activeContextLabel.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ActiveExternalContextPill(
                        label = activeContextLabel,
                        onOpenContext = onExpandPlayer,
                        onResetToWave = ::resumeOrStartWave,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val filterControlsBlock: @Composable () -> Unit = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isOutsideWave) {
                        ReturnToWavePillButton(
                            enabled = true,
                            onClick = ::resumeOrStartWave,
                        )
                    }
                    WaveFilterPillButton(
                        label = cfg.waveFilterSummary(),
                        onClick = { showWaveSettingsSheet = true },
                    )
                }
            }

            val playerBlock: @Composable () -> Unit = {
                WaveBottomStatusAndPlayer(
                    currentSong = currentSong,
                    isLiked = isCurrentLiked,
                    onToggleLike = { song ->
                        val willLike = !isCurrentLiked
                        val artist = song.artists.joinToString(", ") { it.name }.trim()
                        SongLikeState.toggleLike(song)
                        if (willLike) {
                            configStore.likeTrack(
                                artist = artist,
                                title = song.title,
                                songId = song.id,
                                thumbnail = song.thumbnail?.takeUnless { it == CustomMascotAssets.fallbackCoverUri },
                            )
                            aiWaveEngine.recordLike(song)
                            if (cfg.cacheWaveAndDownloadLikes) {
                                CustomMediaCacheManager.downloadLikedTrack(song, playbackResource)
                            }
                        } else {
                            configStore.removeLikedTrackBackup(songId = song.id, artist = artist, title = song.title)
                            CustomMediaCacheManager.removeLikedDownload(song.id)
                        }
                    },
                    onDislikeClick = { song ->
                        aiWaveEngine.recordDislike(song)
                        Toast.makeText(context, "Трек скрыт из волны навсегда", Toast.LENGTH_SHORT).show()
                        playerConnection?.skipToNext()
                    },
                    onPreviousClick = {
                        playerConnection?.skipToPrevious()
                    },
                    onNextClick = {
                        playerConnection?.skipToNext()
                    },
                    onOpenFullPlayer = onExpandPlayer,
                )
            }

            if (isWideLayout) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedWaveMascotStage(
                            isPlaying = isPlaying,
                            isGenerating = isGenerating,
                            showMascot = cfg.mascotEnabled,
                            isStageVisible = isMascotVideoActive,
                            speechBubbleText = activeBubbleText,
                            onSpeechBubbleClick = ::refreshMascotPhraseOnTap,
                            stageSize = 280.dp,
                            pivotPulseTrigger = pivotPulseTrigger,
                            onClick = ::startOrToggleWave,
                            onDoubleClick = ::pivotWaveManually,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1.1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        filterControlsBlock()
                        playerBlock()
                    }
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    AnimatedWaveMascotStage(
                        isPlaying = isPlaying,
                        isGenerating = isGenerating,
                        showMascot = cfg.mascotEnabled,
                        isStageVisible = isMascotVideoActive,
                        speechBubbleText = activeBubbleText,
                        onSpeechBubbleClick = ::refreshMascotPhraseOnTap,
                        stageSize = 290.dp,
                        pivotPulseTrigger = pivotPulseTrigger,
                        onClick = ::startOrToggleWave,
                        onDoubleClick = ::pivotWaveManually,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    filterControlsBlock()

                    playerBlock()
                }
            }
        }
    }

    if (showWaveSettingsSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        AdaptiveModalBottomSheet(
            onDismissRequest = { showWaveSettingsSheet = false },
            sheetState = sheetState,
        ) {
            WaveFilterSheetContent(
                config = cfg,
                isGenerating = isGenerating,
                warmupProgress = warmupProgress,
                onUpdate = { transform -> configStore.update(transform) },
                onApplyOrRefresh = {
                    showWaveSettingsSheet = false
                    regenerateWave()
                },
                onPivotWave = {
                    showWaveSettingsSheet = false
                    pivotWaveManually()
                },
                onStartWarmup = {
                    WaveRoadWarmupRunner.start(aiWaveEngine, targetCount = 28) { res ->
                        res.onSuccess { count ->
                            Toast.makeText(context, "Прогрето в кэш: $count треков", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Не удалось прогреть волну", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onCancelWarmup = { WaveRoadWarmupRunner.cancel() },
            )
        }
    }

    if (showSourcePickerSheet && currentSong != null) {
        val song = currentSong!!
        val artist = song.artists.joinToString(", ") { it.name }.trim()
        val currentOverride = configStore.getTrackSourceOverride(song.id, artist, song.title)
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        AdaptiveModalBottomSheet(
            onDismissRequest = { showSourcePickerSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Источник для этого трека",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (artist.isNotBlank()) "$artist — ${song.title}" else song.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TrackSourcePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = currentOverride == pref,
                            onClick = {
                                val toastText =
                                    HybridStreamResolver.selectTrackSourceFromMenu(
                                        song = song,
                                        prefName = pref.name,
                                        activeClientName = playbackResource?.clientName,
                                    )
                                showSourcePickerSheet = false
                                playerConnection?.reloadCurrentSongForSourceSwitch()
                                Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                            },
                            label = { Text(pref.label) },
                        )
                    }
                }
                Text(
                    text = "Повторный тап по VK навсегда исключает кривой/питчеванный файл и ищет чистую версию.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MascotSpeechBubble(
    text: String,
    isLoading: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bubbleColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            color = bubbleColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(min = 120.dp, max = 300.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Canvas(modifier = Modifier.size(width = 16.dp, height = 8.dp)) {
            val fillPath =
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                }
            drawPath(path = fillPath, color = bubbleColor)
            val strokePx = 1.dp.toPx()
            drawLine(
                color = borderColor,
                start = Offset(0f, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = strokePx,
            )
            drawLine(
                color = borderColor,
                start = Offset(size.width, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = strokePx,
            )
        }
    }
}

@Composable
private fun ActiveExternalContextPill(
    label: String,
    onOpenContext: () -> Unit,
    onResetToWave: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp).widthIn(max = 320.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenContext)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Surface(
                onClick = onResetToWave,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val crossColor = MaterialTheme.colorScheme.onPrimary
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val strokePx = 1.8.dp.toPx()
                        drawLine(
                            color = crossColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = crossColor,
                            start = Offset(size.width, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReturnToWavePillButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = MetrolistIcons.Outlined.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = "Вернуться к волне",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LiveMascotVideoLayer(
    isPlaying: Boolean,
    isStageVisible: Boolean,
    bassEnergyProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentBassProvider by rememberUpdatedState(bassEnergyProvider)

    val sleepRes = CustomMascotAssets.sleepVideoResId
    val wakeRes = CustomMascotAssets.wakeVideoResId
    val awakeRes = CustomMascotAssets.awakeVideoResId

    fun rawUri(resId: Int): Uri = Uri.parse("android.resource://${context.packageName}/$resId")

    val exoPlayer =
        remember(context) {
            ExoPlayer.Builder(context).build().apply {
                volume = 0f
                trackSelectionParameters =
                    trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                playWhenReady = isStageVisible
            }
        }

    var isLifecycleStarted by remember { mutableStateOf(true) }
    var wasPlaying by remember { mutableStateOf<Boolean?>(null) }
    var isInWakeTransition by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableIntStateOf(16) }
    var videoHeight by remember { mutableIntStateOf(9) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var lastShaderSize by remember { mutableStateOf(0 to 0) }
    var lastTransformKey by remember { mutableStateOf("") }

    val shouldRenderVideo = isStageVisible && isLifecycleStarted

    fun applyCenterCropTransform(
        tv: TextureView,
        vw: Int,
        vh: Int,
    ) {
        val viewW = tv.width
        val viewH = tv.height
        if (viewW <= 0 || viewH <= 0 || vw <= 0 || vh <= 0) return
        val key = "$viewW:$viewH:$vw:$vh"
        if (lastTransformKey == key) return
        lastTransformKey = key
        val viewAspect = viewW.toFloat() / viewH.toFloat()
        val videoAspect = vw.toFloat() / vh.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (videoAspect > viewAspect) {
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        tv.setTransform(matrix)
    }

    fun applyKeyShader(tv: TextureView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val w = tv.width
        val h = tv.height
        if (w <= 0 || h <= 0) return
        val sizePair = w to h
        if (lastShaderSize == sizePair) return
        lastShaderSize = sizePair
        runCatching {
            val shader = RuntimeShader(MASCOT_BLACK_KEY_AGSL)
            shader.setFloatUniform("iResolution", w.toFloat(), h.toFloat())
            tv.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
        }
    }

    DisposableEffect(exoPlayer) {
        val listener =
            object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        videoWidth = videoSize.width
                        videoHeight = videoSize.height
                        textureViewRef?.let { applyCenterCropTransform(it, videoSize.width, videoSize.height) }
                    }
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) {
                    if (isInWakeTransition && exoPlayer.currentMediaItemIndex > 0) {
                        isInWakeTransition = false
                        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                    }
                }
            }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            textureViewRef?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> isLifecycleStarted = true
                    Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(shouldRenderVideo) {
        if (shouldRenderVideo && exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) {
            exoPlayer.prepare()
        }
        exoPlayer.playWhenReady = shouldRenderVideo
    }

    LaunchedEffect(isPlaying, sleepRes, wakeRes, awakeRes) {
        val previous = wasPlaying
        wasPlaying = isPlaying

        if (isPlaying) {
            val loopTarget = awakeRes.takeIf { it != 0 } ?: wakeRes.takeIf { it != 0 } ?: sleepRes
            if (previous == false && wakeRes != 0 && awakeRes != 0) {
                isInWakeTransition = true
                exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
                exoPlayer.setMediaItems(
                    listOf(
                        MediaItem.fromUri(rawUri(wakeRes)),
                        MediaItem.fromUri(rawUri(awakeRes)),
                    ),
                    true,
                )
            } else if (loopTarget != 0) {
                isInWakeTransition = false
                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                exoPlayer.setMediaItem(MediaItem.fromUri(rawUri(loopTarget)))
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = shouldRenderVideo
        } else {
            val sleepTarget = sleepRes.takeIf { it != 0 } ?: awakeRes
            isInWakeTransition = false
            exoPlayer.setPlaybackSpeed(1f)
            if (sleepTarget != 0) {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                exoPlayer.setMediaItem(MediaItem.fromUri(rawUri(sleepTarget)))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = shouldRenderVideo
            }
        }
    }

    LaunchedEffect(shouldRenderVideo, isPlaying, isInWakeTransition) {
        if (!shouldRenderVideo || !isPlaying || isInWakeTransition) {
            exoPlayer.setPlaybackSpeed(1f)
            return@LaunchedEffect
        }
        var lastAppliedSpeed = 1f
        while (isActive) {
            val energy = currentBassProvider().coerceIn(0f, 1f)
            val targetSpeed = (0.90f + energy * 0.30f).coerceIn(0.88f, 1.22f)
            if (abs(targetSpeed - lastAppliedSpeed) >= 0.04f) {
                exoPlayer.setPlaybackSpeed(targetSpeed)
                lastAppliedSpeed = targetSpeed
            }
            delay(220L)
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                textureViewRef = this
                exoPlayer.setVideoTextureView(this)
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    applyCenterCropTransform(this, videoWidth, videoHeight)
                    applyKeyShader(this)
                }
            }
        },
        update = { tv ->
            if (textureViewRef !== tv) {
                textureViewRef = tv
                exoPlayer.setVideoTextureView(tv)
            }
            applyCenterCropTransform(tv, videoWidth, videoHeight)
            applyKeyShader(tv)
        },
        onRelease = { tv ->
            if (textureViewRef === tv) {
                exoPlayer.clearVideoTextureView(tv)
                textureViewRef = null
            }
        },
        modifier = modifier.clipToBounds(),
    )
}

@Composable
private fun AnimatedWaveMascotStage(
    isPlaying: Boolean,
    isGenerating: Boolean,
    showMascot: Boolean,
    isStageVisible: Boolean,
    speechBubbleText: String?,
    onSpeechBubbleClick: () -> Unit,
    stageSize: Dp,
    pivotPulseTrigger: Int = 0,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit = {},
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val containerColor = MaterialTheme.colorScheme.primaryContainer
    val onContainerColor = MaterialTheme.colorScheme.onPrimaryContainer

    val bassEnergy = remember { mutableFloatStateOf(0f) }
    val beatKick = remember { mutableFloatStateOf(0f) }
    val eqBars = remember { FloatArray(28) }
    val eqTick = remember { mutableLongStateOf(0L) }
    val kickCounter = remember { mutableIntStateOf(0) }
    val pivotSpin = remember { Animatable(0f) }
    val pivotPop = remember { Animatable(1f) }

    LaunchedEffect(pivotPulseTrigger) {
        if (pivotPulseTrigger > 0) {
            launch {
                pivotPop.snapTo(1f)
                pivotPop.animateTo(1.12f, tween(130, easing = FastOutSlowInEasing))
                pivotPop.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            }
            pivotSpin.snapTo(0f)
            pivotSpin.animateTo(14f, tween(120, easing = FastOutSlowInEasing))
            pivotSpin.animateTo(-10f, tween(140, easing = FastOutSlowInEasing))
            pivotSpin.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(isPlaying, isStageVisible) {
        if (!isPlaying || !isStageVisible) {
            while (isActive && isStageVisible) {
                bassEnergy.floatValue = (bassEnergy.floatValue * 0.85f).coerceAtLeast(0f)
                beatKick.floatValue = (beatKick.floatValue * 0.80f).coerceAtLeast(0f)
                var maxBar = 0f
                for (i in eqBars.indices) {
                    eqBars[i] = (eqBars[i] * 0.82f).coerceAtLeast(0f)
                    if (eqBars[i] > maxBar) maxBar = eqBars[i]
                }
                eqTick.longValue += 1L
                if (bassEnergy.floatValue < 0.01f && beatKick.floatValue < 0.01f && maxBar < 0.01f) break
                delay(33L)
            }
            return@LaunchedEffect
        }
        com.metrolist.shared.equalizer.AudioSpectrumMeter.addConsumer()
        var avgBass = 0.14f
        var lastKickAt = 0L
        try {
            while (isActive) {
                val levels = com.metrolist.shared.equalizer.AudioSpectrumMeter.levels()
                val rawBass =
                    (
                        (levels.getOrElse(0) { 0f } * 0.45f) +
                            (levels.getOrElse(1) { 0f } * 0.35f) +
                            (levels.getOrElse(2) { 0f } * 0.20f)
                    ).coerceIn(0f, 1f)
                bassEnergy.floatValue =
                    if (rawBass > bassEnergy.floatValue) rawBass else (bassEnergy.floatValue * 0.76f + rawBass * 0.24f)

                val delta = (rawBass - avgBass).coerceAtLeast(0f)
                avgBass = avgBass * 0.88f + rawBass * 0.12f
                val kickNow = (delta * 3.4f).coerceIn(0f, 1f)
                val nowMs = System.currentTimeMillis()
                if (kickNow > 0.35f && nowMs - lastKickAt > 260L) {
                    kickCounter.intValue += 1
                    lastKickAt = nowMs
                }
                beatKick.floatValue = if (kickNow > beatKick.floatValue) kickNow else (beatKick.floatValue * 0.74f)

                val srcSize = levels.size.coerceAtLeast(1)
                for (i in eqBars.indices) {
                    val sampleIdx = (i * srcSize / eqBars.size).coerceIn(0, srcSize - 1)
                    val target = levels.getOrElse(sampleIdx) { rawBass }.coerceIn(0f, 1f)
                    eqBars[i] = if (target > eqBars[i]) target else (eqBars[i] * 0.72f + target * 0.28f)
                }
                eqTick.longValue += 1L
                delay(33L)
            }
        } finally {
            com.metrolist.shared.equalizer.AudioSpectrumMeter.removeConsumer()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "mascotMotion")
    val breathPhase =
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "breathPhase",
        )
    val headSwayPhase =
        infiniteTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 880, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "headSwayPhase",
        )
    val zzzPhase =
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "zzzPhase",
        )

    val useVideoMascot = showMascot && CustomMascotAssets.hasVideoMascot
    val hasDedicatedSprites = CustomMascotAssets.hasDedicatedSprites
    val mascotResId =
        if (!showMascot || useVideoMascot) {
            0
        } else if (!isPlaying) {
            CustomMascotAssets.sleepResId.takeIf { it != 0 } ?: CustomMascotAssets.drawableResId
        } else {
            val vibe = CustomMascotAssets.vibeResId
            if (vibe != 0 && beatKick.floatValue > 0.45f) {
                vibe
            } else {
                CustomMascotAssets.awakeResId.takeIf { it != 0 } ?: CustomMascotAssets.drawableResId
            }
        }

    val hasAnyMascot = useVideoMascot || mascotResId != 0
    val tapInteraction = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier.height(54.dp),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !speechBubbleText.isNullOrBlank(),
                enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.9f, animationSpec = tween(260)),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f, animationSpec = tween(180)),
            ) {
                MascotSpeechBubble(
                    text = speechBubbleText.orEmpty(),
                    isLoading = isGenerating,
                    onClick = onSpeechBubbleClick,
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(width = stageSize * 1.08f, height = stageSize * 0.96f)
                    .combinedClickable(
                        interactionSource = tapInteraction,
                        indication = null,
                        onClick = onClick,
                        onDoubleClick = onDoubleClick,
                    )
                    .graphicsLayer {
                        val pop = pivotPop.value
                        scaleX = pop
                        scaleY = pop
                        rotationZ = pivotSpin.value
                    },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val _tick = eqTick.longValue
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                val pulse = bassEnergy.floatValue.coerceIn(0f, 1f)
                val kick = beatKick.floatValue.coerceIn(0f, 1f)
                val breath = breathPhase.value
                val energy = if (isPlaying) pulse else breath * 0.25f

                val outerR = maxR * (0.86f + energy * 0.14f + kick * 0.05f)
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    primaryColor.copy(alpha = (0.30f + energy * 0.28f + kick * 0.12f).coerceIn(0f, 0.70f)),
                                    tertiaryColor.copy(alpha = (0.14f + energy * 0.14f).coerceIn(0f, 0.38f)),
                                    Color.Transparent,
                                ),
                            center = center,
                            radius = outerR,
                        ),
                    radius = outerR,
                    center = center,
                )

                val barCount = eqBars.size
                val innerRingR = maxR * (0.62f + kick * 0.03f)
                val maxBarLen = maxR * 0.24f
                val barStroke = 3.dp.toPx()
                for (i in 0 until barCount) {
                    val angle = (i.toFloat() / barCount) * (2.0 * PI) - PI / 2.0
                    val barAmp =
                        if (isPlaying) {
                            (eqBars[i] * 0.85f + pulse * 0.22f).coerceIn(0.06f, 1f)
                        } else {
                            0.08f + 0.06f * sin(breath * PI + i * 0.5).toFloat().coerceAtLeast(0f)
                        }
                    val startR = innerRingR
                    val endR = innerRingR + maxBarLen * barAmp
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    val barColor =
                        if (i % 2 == 0) {
                            primaryColor.copy(alpha = (0.28f + barAmp * 0.55f).coerceIn(0.2f, 0.85f))
                        } else {
                            tertiaryColor.copy(alpha = (0.22f + barAmp * 0.48f).coerceIn(0.18f, 0.75f))
                        }
                    drawLine(
                        color = barColor,
                        start = Offset(center.x + cosA * startR, center.y + sinA * startR),
                        end = Offset(center.x + cosA * endR, center.y + sinA * endR),
                        strokeWidth = barStroke,
                        cap = StrokeCap.Round,
                    )
                }

                val starAngles = floatArrayOf(0.4f, 1.35f, 2.25f, 3.55f, 4.45f, 5.45f)
                val starRadii = floatArrayOf(0.84f, 0.90f, 0.82f, 0.88f, 0.83f, 0.91f)
                for (idx in starAngles.indices) {
                    val a = starAngles[idx] + breath * 0.08f
                    val r = maxR * starRadii[idx]
                    val sx = center.x + cos(a) * r
                    val sy = center.y + sin(a) * r
                    val twinkle = (0.25f + 0.55f * ((sin(breath * PI * 2.0 + idx).toFloat() + 1f) * 0.5f))
                    drawCircle(
                        color = if (idx % 2 == 0) primaryColor.copy(alpha = twinkle) else tertiaryColor.copy(alpha = twinkle),
                        radius = (1.6.dp + (idx % 2).dp).toPx() * (1f + kick * 0.4f),
                        center = Offset(sx, sy),
                    )
                }
            }

            if (useVideoMascot) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier =
                        Modifier
                            .size(width = stageSize * 0.98f, height = stageSize * 0.84f)
                            .graphicsLayer {
                                val pulse = bassEnergy.floatValue.coerceIn(0f, 1f)
                                val kick = beatKick.floatValue.coerceIn(0f, 1f)
                                if (isPlaying && isStageVisible) {
                                    translationY = (kick * 7.dp.toPx()) + (pulse * 1.5.dp.toPx())
                                    scaleX = 1f + kick * 0.025f
                                    scaleY = 1f - kick * 0.022f
                                } else {
                                    translationY = 0f
                                    scaleX = 1f
                                    scaleY = 1f
                                }
                            },
                ) {
                    LiveMascotVideoLayer(
                        isPlaying = isPlaying,
                        isStageVisible = isStageVisible,
                        bassEnergyProvider = { bassEnergy.floatValue },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (mascotResId != 0) {
                val mascotSize = stageSize * 0.78f
                val spriteModifier =
                    if (hasDedicatedSprites) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush =
                                        Brush.radialGradient(
                                            0.0f to Color.Black,
                                            0.58f to Color.Black,
                                            0.84f to Color.Black.copy(alpha = 0.5f),
                                            1.0f to Color.Transparent,
                                            center = Offset(size.width / 2f, size.height / 2f),
                                            radius = size.minDimension / 2f,
                                        ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                    }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(mascotSize)
                            .graphicsLayer {
                                val pulse = bassEnergy.floatValue.coerceIn(0f, 1f)
                                val kick = beatKick.floatValue.coerceIn(0f, 1f)
                                val sway = headSwayPhase.value
                                val breath = breathPhase.value

                                if (isPlaying) {
                                    val beatDir = if (kickCounter.intValue % 2 == 0) 1f else -1f
                                    rotationZ = sway * (2.6f + pulse * 3.8f) + beatDir * kick * 2.2f
                                    translationY = (kick * 9.dp.toPx()) + (pulse * 2.dp.toPx())
                                    scaleX = 1f + kick * 0.045f + pulse * 0.02f
                                    scaleY = 1f - kick * 0.035f + pulse * 0.025f
                                    alpha = 1f
                                } else {
                                    rotationZ = -2.2f + breath * 1.4f
                                    translationY = 4.dp.toPx() - breath * 3.dp.toPx()
                                    scaleX = 1f + breath * 0.015f
                                    scaleY = 1f + breath * 0.028f
                                    alpha = 0.84f
                                }
                            },
                ) {
                    Image(
                        painter = painterResource(id = mascotResId),
                        contentDescription = if (isPlaying) "Пауза" else "Разбудить и включить волну",
                        contentScale = if (hasDedicatedSprites) ContentScale.Fit else ContentScale.Crop,
                        modifier = spriteModifier,
                    )
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = containerColor.copy(alpha = 0.92f),
                    contentColor = onContainerColor,
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp,
                    border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.45f)),
                    modifier =
                        Modifier
                            .size(116.dp)
                            .graphicsLayer {
                                val pulse = bassEnergy.floatValue.coerceIn(0f, 1f)
                                val kick = beatKick.floatValue.coerceIn(0f, 1f)
                                val s = if (isPlaying) 1f + pulse * 0.06f + kick * 0.045f else 1f + breathPhase.value * 0.02f
                                scaleX = s
                                scaleY = s
                            },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Запустить волну",
                            modifier = Modifier.size(46.dp),
                        )
                    }
                }
            }

            if (hasAnyMascot && !isPlaying) {
                val zLetters = listOf("z" to 0.0f, "Z" to 0.33f, "z" to 0.66f)
                zLetters.forEachIndexed { idx, (letter, offsetPhase) ->
                    Text(
                        text = letter,
                        fontSize = (14 + idx * 3).sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor,
                        modifier =
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 34.dp, end = 34.dp)
                                .graphicsLayer {
                                    val p = (zzzPhase.value + offsetPhase) % 1f
                                    translationY = -p * 42.dp.toPx()
                                    translationX = sin(p * PI * 2.0).toFloat() * 7.dp.toPx() + idx * 4.dp.toPx()
                                    alpha =
                                        when {
                                            p < 0.2f -> p / 0.2f
                                            p > 0.75f -> (1f - p) / 0.25f
                                            else -> 1f
                                        }.coerceIn(0f, 0.9f)
                                    val s = 0.8f + p * 0.35f
                                    scaleX = s
                                    scaleY = s
                                },
                    )
                }
            }
        }

        if (!isPlaying && !isGenerating && hasAnyMascot) {
            Text(
                text = "Нажми, чтобы разбудить",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun WaveFilterPillButton(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = MetrolistIcons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DislikeBanIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(19.dp)) {
        val strokePx = 1.8.dp.toPx()
        val r = size.minDimension / 2f - strokePx
        drawCircle(
            color = tint,
            radius = r,
            style = Stroke(width = strokePx),
        )
        val inset = r * 0.68f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawLine(
            color = tint,
            start = Offset(cx - inset, cy - inset),
            end = Offset(cx + inset, cy + inset),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun WaveBottomStatusAndPlayer(
    currentSong: SongItem?,
    isLiked: Boolean,
    onToggleLike: (SongItem) -> Unit,
    onDislikeClick: (SongItem) -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onOpenFullPlayer: () -> Unit,
) {
    AnimatedVisibility(
        visible = currentSong != null,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val song = currentSong ?: return@AnimatedVisibility
        val artistLine = song.artists.joinToString(", ") { it.name }.trim()
        val hdCover = ResolverDiagnostics.hdCoverFor(song.id) ?: song.thumbnail ?: CustomMascotAssets.fallbackCoverUri

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        url = hdCover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenFullPlayer),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f).clickable(onClick = onOpenFullPlayer),
                    ) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (artistLine.isNotBlank()) {
                            Text(
                                text = artistLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { onDislikeClick(song) }, modifier = Modifier.size(38.dp)) {
                        DislikeBanIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onToggleLike(song) }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = if (isLiked) MetrolistIcons.Filled.Favorite else MetrolistIcons.Outlined.FavoriteBorder,
                            contentDescription = "Лайк",
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onPreviousClick, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = MetrolistIcons.Filled.SkipNext,
                            contentDescription = "Предыдущий",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.graphicsLayer { scaleX = -1f },
                        )
                    }
                    IconButton(onClick = onNextClick, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = MetrolistIcons.Filled.SkipNext,
                            contentDescription = "Следующий",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeSourceBadge(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun WaveFilterSheetContent(
    config: CustomAppConfig,
    isGenerating: Boolean,
    warmupProgress: WaveWarmupProgress,
    onUpdate: ((CustomAppConfig) -> CustomAppConfig) -> Unit,
    onApplyOrRefresh: () -> Unit,
    onPivotWave: () -> Unit,
    onStartWarmup: () -> Unit,
    onCancelWarmup: () -> Unit,
) {
    val hasCustomFilters =
        config.waveCharacter != WaveCharacter.DEFAULT ||
            config.waveEra != WaveEra.ANY ||
            config.waveLanguage != WaveLanguage.ANY ||
            config.waveMood != WaveMood.ANY

    val eraHint =
        when (config.waveEra) {
            WaveEra.ANY ->
                if (config.waveLanguage == WaveLanguage.ANY) {
                    "Баланс 50/50 РУ и зарубежка в естественном порядке (из них по 25% — не старше 2 лет)"
                } else {
                    "50% релизов не старше 2 лет + 50% любых годов"
                }
            WaveEra.FRESH -> "Релизы не старше 1 года с кросс-проверкой даты выхода"
            WaveEra.MODERN -> "Релизы последних 5 лет с отсевом старых хитов"
            WaveEra.Y2000S -> "Классика 2000–2009 годов с проверкой даты выхода"
            WaveEra.Y90S -> "Золотые 1990–1999 годы с проверкой даты выхода"
            WaveEra.RETRO -> "Ретро до 2000 года с проверкой даты выхода"
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Настройка волны",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        FilterGroupTitle("Характер")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveCharacter.entries.forEach { item ->
                FilterChip(
                    selected = config.waveCharacter == item,
                    onClick = { onUpdate { it.copy(waveCharacter = item) } },
                    label = { Text(item.label, maxLines = 1) },
                )
            }
        }

        FilterGroupTitle("Эпоха")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveEra.entries.forEach { item ->
                FilterChip(
                    selected = config.waveEra == item,
                    onClick = { onUpdate { it.copy(waveEra = item) } },
                    label = { Text(item.label, maxLines = 1) },
                )
            }
        }
        if (!eraHint.isNullOrBlank()) {
            Text(
                text = eraHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        FilterGroupTitle("Язык")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveLanguage.entries.forEach { item ->
                FilterChip(
                    selected = config.waveLanguage == item,
                    onClick = { onUpdate { it.copy(waveLanguage = item) } },
                    label = { Text(item.label, maxLines = 1) },
                )
            }
        }

        FilterGroupTitle("Настроение")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveMood.entries.forEach { item ->
                FilterChip(
                    selected = config.waveMood == item,
                    onClick = { onUpdate { it.copy(waveMood = item) } },
                    label = { Text(item.label, maxLines = 1) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasCustomFilters) {
                OutlinedButton(
                    onClick = {
                        onUpdate {
                            it.copy(
                                waveCharacter = WaveCharacter.DEFAULT,
                                waveEra = WaveEra.ANY,
                                waveLanguage = WaveLanguage.ANY,
                                waveMood = WaveMood.ANY,
                            )
                        }
                    },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Сбросить")
                }
            }
            Button(
                enabled = !isGenerating,
                onClick = onApplyOrRefresh,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(
                    text = if (hasCustomFilters) "Применить" else "Обновить волну",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (!config.waveAutoPivotEnabled) {
            if (!config.mascotEnabled) {
                OutlinedButton(
                    enabled = !isGenerating,
                    onClick = onPivotWave,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                ) {
                    Icon(MetrolistIcons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Развернуть волну")
                }
            } else {
                Text(
                    text = "Авторазворот выключен • двойной тап по маскоту разворачивает волну",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider()

        if (warmupProgress.isRunning) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Прогрев в дорогу: ${warmupProgress.done}/${warmupProgress.total}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = onCancelWarmup) {
                        Text("Отмена")
                    }
                }
                val fraction =
                    if (warmupProgress.total > 0) {
                        (warmupProgress.done.toFloat() / warmupProgress.total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (warmupProgress.currentTitle.isNotBlank()) {
                    Text(
                        text = warmupProgress.currentTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            OutlinedButton(
                enabled = !isGenerating,
                onClick = onStartWarmup,
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Icon(MetrolistIcons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Прогреть волну в дорогу (28 треков)")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun FilterGroupTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun customSwitchItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
): Material3SettingsItem =
    Material3SettingsItem(
        icon = icon,
        title = { Text(title) },
        description = description?.let { text -> { Text(text) } },
        trailingContent = {
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics { },
            )
        },
        checked = checked,
        onClick = { onCheckedChange(!checked) },
    )

@Composable
private fun ValuePillBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun CustomEngineSettingsContent(
    configStore: CustomConfigStore,
    yandexProvider: YandexMusicProvider,
    vkProvider: VkMusicProvider,
    geminiClient: GeminiClient,
    @Suppress("UNUSED_PARAMETER") onOpenClassicHome: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onRefreshWave: (() -> Unit)? = null,
    isYouTubeLoggedIn: Boolean = false,
    onOpenYouTubeLogin: (() -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    showTitleHeader: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by configStore.config.collectAsState()
    val activeModel by geminiClient.activeModel.collectAsState()
    val geminiUsage by GeminiUsageTracker.usage.collectAsState()
    val warmupProgress by WaveRoadWarmupRunner.progress.collectAsState()
    val resolverLogs by ResolverDiagnostics.logs.collectAsState()
    val cacheStats by CustomMediaCacheManager.stats.collectAsState()
    val smartLoudnessEnabled by SmartLoudnessController.enabled.collectAsState()
    val likedIds by SongLikeState.likedSongIdsForDisplay.collectAsState(initial = SongLikeState.likedSongIds)
    val scrobblesCount by LocalScrobbleHistory.countFlow.collectAsState()
    val catalogProvider = remember(configStore) { CustomCatalogProvider(configStore) }

    var autoBackups by remember { mutableStateOf<List<AutoBackupInfo>>(emptyList()) }

    LaunchedEffect(Unit) {
        autoBackups = withContext(Dispatchers.IO) { CustomAutoBackupManager.listBackups(context) }
    }

    DisposableEffect(context) {
        CustomAuthWebViewHelper.registerContext(context)
        SmartLoudnessController.init(context)
        onDispose { }
    }

    var yandexInput by remember(cfg.yandexToken) { mutableStateOf(cfg.yandexToken) }
    var vkInput by remember(cfg.vkToken) { mutableStateOf(cfg.vkToken) }
    var geminiKeyInput by remember(cfg.geminiApiKey) { mutableStateOf(cfg.geminiApiKey) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isCheckingApis by remember { mutableStateOf(false) }

    var showGeminiSheet by remember { mutableStateOf(false) }
    var showManualTokensDialog by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showCleanupSheet by remember { mutableStateOf(false) }
    var showTelegramBackupSheet by remember { mutableStateOf(false) }
    var activeOAuthProvider by remember { mutableStateOf<OAuthProvider?>(null) }

    var importSyncLimit by remember { mutableIntStateOf(100) }
    var importProgressText by remember { mutableStateOf<String?>(null) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    val isImporting = importJob != null

    fun persistInputs() {
        val cleanYandex = CustomAuthWebViewHelper.extractOrCleanToken(yandexInput) ?: yandexInput.trim()
        val cleanVk = CustomAuthWebViewHelper.extractOrCleanToken(vkInput) ?: vkInput.trim()
        yandexInput = cleanYandex
        vkInput = cleanVk
        configStore.update {
            it.copy(
                yandexToken = cleanYandex,
                vkToken = cleanVk,
                geminiApiKey = geminiKeyInput.trim(),
            )
        }
    }

    fun launchLibraryImport(
        startLabel: String,
        action: suspend (Int, (LibraryImportProgress) -> Unit) -> Result<LibraryImportSummary>,
    ) {
        persistInputs()
        importProgressText = startLabel
        importJob?.cancel()
        importJob =
            scope.launch {
                try {
                    action(importSyncLimit) { prog ->
                        importProgressText = prog.message
                    }.onSuccess { res ->
                        importProgressText =
                            "Готово (${res.sourceLabel}): загружено ${res.totalFetched}, в памяти ${res.savedForWave}, добавлено в Библиотеку ${res.addedToLibrary}"
                    }.onFailure { err ->
                        importProgressText = "Ошибка импорта: ${err.message}"
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally {
                    importJob = null
                }
            }
    }

    val exportFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            persistInputs()
            val likedSnapshot = SongLikeState.likedSongIds
            statusMessage = "Сохраняю бэкап…"
            scope.launch {
                val saved =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val payload = configStore.exportToJson(extraLikedIds = likedSnapshot)
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(payload.toByteArray(Charsets.UTF_8))
                            } ?: error("Не удалось открыть файл для записи")
                        }
                    }
                statusMessage =
                    saved.fold(
                        onSuccess = { "Бэкап сохранён в файл (лайков: ${maxOf(cfg.likedTracksBackup.size, likedSnapshot.size)})" },
                        onFailure = { err -> "Ошибка сохранения файла: ${err.message}" },
                    )
            }
        }

    suspend fun restoreBackupPayload(
        raw: String,
        sourceLabel: String,
    ): Boolean {
        val result = configStore.importFromJson(raw)
        val imported =
            result.getOrElse { err ->
                statusMessage = "Ошибка бэкапа ($sourceLabel): ${err.message}"
                return false
            }
        yandexInput = imported.yandexToken
        vkInput = imported.vkToken
        geminiKeyInput = imported.geminiApiKey

        val toRestore =
            imported.likedTracksBackup
                .filter { it.title.isNotBlank() && it.id !in SongLikeState.likedSongIds }
                .take(200)
        if (toRestore.isEmpty()) {
            statusMessage = "Бэкап загружен ($sourceLabel)"
        } else {
            statusMessage = "Бэкап загружен ($sourceLabel), восстанавливаю лайки (${toRestore.size})…"
            val restoredCount =
                withContext(Dispatchers.IO) {
                    var ok = 0
                    for (entry in toRestore.asReversed()) {
                        val found =
                            try {
                                val q = listOf(entry.artist, entry.title).filter { it.isNotBlank() }.joinToString(" ")
                                val page =
                                    GlobalYouTubeRepository.instance.searchFiltered(
                                        query = q,
                                        filter = SearchFilter.SONG,
                                        allowOfflineFallback = false,
                                    )
                                val songs = page.items.filterIsInstance<SongItem>().filter { !it.isUnavailable }
                                songs.firstOrNull { entry.id.isNotBlank() && it.id == entry.id }
                                    ?: songs
                                        .mapNotNull { cand ->
                                            val candArt = cand.artists.joinToString(", ") { it.name }.trim()
                                            val score =
                                                TrackMatcher.matchScore(
                                                    targetArtist = entry.artist,
                                                    targetTitle = entry.title,
                                                    targetDurationSec = null,
                                                    candidateArtist = candArt,
                                                    candidateTitle = cand.title,
                                                    candidateDurationSec = cand.duration,
                                                )
                                            if (score >= 55) cand to score else null
                                        }.maxByOrNull { it.second }
                                        ?.first
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        if (found != null && found.id !in SongLikeState.likedSongIds) {
                            withContext(Dispatchers.Main) {
                                if (found.id !in SongLikeState.likedSongIds) {
                                    SongLikeState.toggleLike(found)
                                }
                            }
                            ok += 1
                        }
                    }
                    ok
                }
            statusMessage = "Бэкап загружен ($sourceLabel), восстановлено лайков: $restoredCount"
        }
        return true
    }

    val importFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val readResult =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val bytes =
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?: error("Не удалось прочитать файл")
                            TelegramBackupClient.decodeBackupBytes(bytes)
                        }
                    }
                val raw =
                    readResult.getOrElse { err ->
                        statusMessage = "Ошибка чтения файла: ${err.message}"
                        return@launch
                    }
                restoreBackupPayload(raw, "файл")
            }
        }

    val vkStatusLabel =
        when {
            vkInput.isBlank() -> "Не подключён"
            VkWebSession.isCookieSession(vkInput) -> "Подключён (веб-сессия)"
            else -> "Старый токен — нажми для обновления"
        }
    val yandexStatusLabel =
        if (yandexInput.isNotBlank()) "Подключён" else "Не подключён"
    val geminiRequestsToday = geminiUsage.sumOf { it.requestsToday }
    val geminiStatusLabel =
        if (geminiKeyInput.isBlank()) {
            "Ключ не указан"
        } else {
            val modelShort =
                (activeModel ?: cfg.geminiModelMode)
                    .removePrefix("gemini-")
                    .removePrefix("gemma-")
            "$modelShort • $geminiRequestsToday запр. сегодня"
        }
    val mutedCount = cfg.artistReputation.values.count { it.isAutoMuted }
    val overridesCount = cfg.trackSourceOverrides.keys.count { !it.startsWith("id::") }
    val savedLikesCount = maxOf(cfg.likedTracksBackup.size, likedIds.size)
    val topArtistsCount = cfg.localArtistStats.size
    val hasCleanupItems =
        cfg.dislikedTracks.isNotEmpty() ||
            mutedCount > 0 ||
            cfg.trackSourceOverrides.isNotEmpty() ||
            cfg.blacklistedVkAudioIds.isNotEmpty()
    val latestAutoBackup = autoBackups.firstOrNull()

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 24.dp + bottomPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (showTitleHeader) {
            Text(
                text = "Источники и ИИ-движок",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                onClick = { statusMessage = null },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(
                    text = statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        // 1. Сервисы и ключи
        Material3SettingsGroup(
            title = "Сервисы и ключи",
            items =
                buildList {
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.MusicNote,
                            title = { Text("Яндекс.Музыка") },
                            description = { Text(yandexStatusLabel) },
                            trailingContent = { ValuePillBadge(if (yandexInput.isBlank()) "Войти" else "Обновить") },
                            onClick = { activeOAuthProvider = OAuthProvider.YANDEX },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Language,
                            title = { Text("ВКонтакте") },
                            description = { Text(vkStatusLabel) },
                            trailingContent = { ValuePillBadge(if (vkInput.isBlank()) "Войти" else "Обновить") },
                            onClick = { activeOAuthProvider = OAuthProvider.VK },
                        ),
                    )
                    if (onOpenYouTubeLogin != null) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.PlayArrow,
                                title = { Text("YouTube Music") },
                                description = { Text(if (isYouTubeLoggedIn) "Подключён" else "Локальный режим (без входа)") },
                                trailingContent = { ValuePillBadge(if (isYouTubeLoggedIn) "Обновить" else "Войти") },
                                onClick = onOpenYouTubeLogin,
                            ),
                        )
                    }
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.AutoAwesome,
                            title = { Text("Gemini API и квоты") },
                            description = { Text(geminiStatusLabel) },
                            trailingContent = { ValuePillBadge(if (geminiKeyInput.isBlank()) "Указать" else "Открыть") },
                            onClick = { showGeminiSheet = true },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Tune,
                            title = { Text("Ввести токены вручную") },
                            description = { Text("Прямая вставка токена Яндекса или веб-сессии ВК") },
                            onClick = { showManualTokensDialog = true },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Security,
                            title = { Text(if (isCheckingApis) "Проверяю API…" else "Проверить все API") },
                            description = { Text("Тест подключения Яндекс.Музыки, VK и Gemini") },
                            enabled = !isCheckingApis,
                            onClick = {
                                persistInputs()
                                isCheckingApis = true
                                statusMessage = "Проверяю Яндекс, VK и Gemini…"
                                scope.launch {
                                    try {
                                        val report =
                                            coroutineScope {
                                                val yandexTask =
                                                    async {
                                                        val token = yandexInput.trim()
                                                        if (token.isBlank()) {
                                                            "Я.Музыка: не указан"
                                                        } else {
                                                            when (yandexProvider.checkPlusStatus(token)) {
                                                                YandexPlusStatus.ACTIVE -> "Я.Музыка: OK (Плюс активен)"
                                                                YandexPlusStatus.NO_PLUS -> "Я.Музыка: нет Плюса (идёт на VK/YTM)"
                                                                YandexPlusStatus.INVALID_TOKEN -> "Я.Музыка: невалидный токен"
                                                                YandexPlusStatus.NO_TOKEN -> "Я.Музыка: не указан"
                                                                YandexPlusStatus.UNKNOWN -> "Я.Музыка: ошибка сети"
                                                            }
                                                        }
                                                    }
                                                val vkTask =
                                                    async {
                                                        val token = vkInput.trim()
                                                        if (token.isBlank()) {
                                                            "VK: не указан"
                                                        } else {
                                                            vkProvider.checkTokenDetailed(token).fold(
                                                                onSuccess = { "VK: $it" },
                                                                onFailure = { "VK: ${it.message ?: "ошибка"}" },
                                                            )
                                                        }
                                                    }
                                                val geminiTask =
                                                    async {
                                                        val key = geminiKeyInput.trim()
                                                        if (key.isBlank()) {
                                                            "Gemini: не указан"
                                                        } else {
                                                            geminiClient.testConnection(key).fold(
                                                                onSuccess = { "Gemini: OK ($it)" },
                                                                onFailure = { "Gemini: ${it.message ?: "ошибка"}" },
                                                            )
                                                        }
                                                    }
                                                listOf(yandexTask.await(), vkTask.await(), geminiTask.await()).joinToString("\n")
                                            }
                                        statusMessage = report
                                    } finally {
                                        isCheckingApis = false
                                    }
                                }
                            },
                        ),
                    )
                },
        )

        // 2. Волна и звук
        Material3SettingsGroup(
            title = "Волна и звук",
            items =
                buildList {
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.AutoAwesome,
                            title = "Гибридный резолвер",
                            description = "Deezer-эталон • Я.Музыка 320 • VK • YouTube Music",
                            checked = cfg.hybridResolverEnabled,
                            onCheckedChange = { v -> configStore.update { it.copy(hybridResolverEnabled = v) } },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.Security,
                            title = "Антицензура РФ → VK",
                            description = "Удалённые, обрезанные и запиканные треки подтягиваются из VK",
                            checked = cfg.preferVkForExplicit,
                            onCheckedChange = { v -> configStore.update { it.copy(preferVkForExplicit = v) } },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.Equalizer,
                            title = "Умная нормализация",
                            description = "Выравнивание громкости между сервисами + антиклип",
                            checked = smartLoudnessEnabled,
                            onCheckedChange = { v -> SmartLoudnessController.setEnabled(context, v) },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Rounded.Shuffle,
                            title = "Авторазворот волны",
                            description = "Меняет настрой после 5 быстрых скипов подряд • ручной разворот — двойной тап по маскоту",
                            checked = cfg.waveAutoPivotEnabled,
                            onCheckedChange = { v -> configStore.update { it.copy(waveAutoPivotEnabled = v) } },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Rounded.Shuffle,
                            title = "Кроссфейд в «Моей волне»",
                            description = "Плавный перехлёст треков в потоке Волны",
                            checked = cfg.waveCrossfadeEnabled,
                            onCheckedChange = { v -> configStore.update { it.copy(waveCrossfadeEnabled = v) } },
                        ),
                    )
                    if (cfg.waveCrossfadeEnabled) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.Tune,
                                title = { Text("Длительность кроссфейда") },
                                description = { Text("Нажми, чтобы переключить (2 / 3 / 4 сек)") },
                                trailingContent = { ValuePillBadge("${cfg.waveCrossfadeDurationSec} с") },
                                onClick = {
                                    val next =
                                        when (cfg.waveCrossfadeDurationSec) {
                                            2 -> 3
                                            3 -> 4
                                            else -> 2
                                        }
                                    configStore.update { it.copy(waveCrossfadeDurationSec = next) }
                                },
                            ),
                        )
                    }
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.MusicNote,
                            title = { Text("Размер ИИ-плейлиста") },
                            description = { Text("Нажми, чтобы сменить объём подборок из поиска") },
                            trailingContent = { ValuePillBadge("${cfg.aiPlaylistSize} треков") },
                            onClick = {
                                val sizes = listOf(10, 25, 50, 100)
                                val idx = sizes.indexOf(cfg.aiPlaylistSize)
                                val next = sizes[(idx + 1) % sizes.size]
                                configStore.update { it.copy(aiPlaylistSize = next) }
                            },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.PlayArrow,
                            title = "Анимированный маскот",
                            description = "Отображать маскота и реакции на экране «Волны»",
                            checked = cfg.mascotEnabled,
                            onCheckedChange = { v -> configStore.update { it.copy(mascotEnabled = v) } },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.Settings,
                            title = "Открывать «Волну» при старте",
                            description = "Запускать приложение сразу на вкладке «Волна»",
                            checked = cfg.useWaveAsHome,
                            onCheckedChange = { v -> configStore.update { it.copy(useWaveAsHome = v) } },
                        ),
                    )
                },
        )

        // 3. Кэш 4 ГБ и офлайн
        Material3SettingsGroup(
            title = "Кэш 4 ГБ и офлайн",
            items =
                buildList {
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.Storage,
                            title = "Кэш 4 ГБ (3 ГБ волна + 1 ГБ лайки)",
                            description =
                                "Волна: ${CustomMediaCacheManager.formatSize(cacheStats.waveCacheBytes)} / 3 ГБ (${cacheStats.waveCacheCount}) • " +
                                    "Лайки: ${CustomMediaCacheManager.formatSize(cacheStats.likedDownloadsBytes)} / 1 ГБ (${cacheStats.likedDownloadsCount})",
                            checked = cfg.cacheWaveAndDownloadLikes,
                            onCheckedChange = { v -> configStore.update { it.copy(cacheWaveAndDownloadLikes = v) } },
                        ),
                    )
                    add(
                        customSwitchItem(
                            icon = MetrolistIcons.Outlined.Tune,
                            title = "Сжатие в кэше (AAC 192 kbps)",
                            description = "Уменьшает размер файлов в кэше без заметной потери качества",
                            checked = cfg.hqCacheCompressionEnabled,
                            onCheckedChange = { v -> configStore.update { it.copy(hqCacheCompressionEnabled = v) } },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Download,
                            title = {
                                Text(
                                    if (warmupProgress.isRunning) {
                                        "Прогрев в дорогу: ${warmupProgress.done}/${warmupProgress.total}"
                                    } else {
                                        "Прогреть волну в дорогу"
                                    },
                                )
                            },
                            description = {
                                Text(
                                    if (warmupProgress.isRunning) {
                                        warmupProgress.currentTitle.ifBlank { "Загружаю треки в кэш…" }
                                    } else {
                                        "Скачать 28 треков под текущие фильтры в кэш 4 ГБ"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                ValuePillBadge(if (warmupProgress.isRunning) "Стоп" else "28 треков")
                            },
                            onClick = {
                                if (warmupProgress.isRunning) {
                                    WaveRoadWarmupRunner.cancel()
                                    statusMessage = "Прогрев волны остановлен"
                                } else {
                                    val engine = AiWaveEngine.sharedInstance
                                    if (engine == null) {
                                        statusMessage = "Движок волны ещё не готов"
                                    } else {
                                        statusMessage = "Запускаю прогрев волны в дорогу (28 треков)…"
                                        WaveRoadWarmupRunner.start(engine, targetCount = 28) { res ->
                                            statusMessage =
                                                res.fold(
                                                    onSuccess = { count -> "Волна прогрета в кэш: $count треков" },
                                                    onFailure = { err -> "Ошибка прогрева: ${err.message}" },
                                                )
                                        }
                                    }
                                }
                            },
                        ),
                    )
                    if (cacheStats.waveCacheCount > 0) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.Storage,
                                title = { Text("Очистить кэш волны") },
                                description = {
                                    Text("${CustomMediaCacheManager.formatSize(cacheStats.waveCacheBytes)} (${cacheStats.waveCacheCount} треков)")
                                },
                                onClick = {
                                    CustomMediaCacheManager.clearWaveCache()
                                    statusMessage = "Кэш 4 ГБ очищен"
                                },
                            ),
                        )
                    }
                    if (cacheStats.likedDownloadsCount > 0) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.FavoriteBorder,
                                title = { Text("Очистить защищённые лайки") },
                                description = {
                                    Text("${CustomMediaCacheManager.formatSize(cacheStats.likedDownloadsBytes)} (${cacheStats.likedDownloadsCount} треков)")
                                },
                                onClick = {
                                    CustomMediaCacheManager.clearLikedDownloads()
                                    statusMessage = "Защищённый кэш лайков очищен"
                                },
                            ),
                        )
                    }
                },
        )

        // 4. Память вкуса и диагностика
        Material3SettingsGroup(
            title = "Память вкуса и диагностика",
            items =
                buildList {
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Download,
                            title = { Text("Импорт лайков в Библиотеку") },
                            description = {
                                Text("Лайков: $savedLikesCount • Топ артистов: $topArtistsCount • Скан вкуса: ${cfg.externalTasteProfile.size}")
                            },
                            trailingContent = { ValuePillBadge(if (isImporting) "Идёт…" else "Открыть") },
                            onClick = { showImportSheet = true },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Info,
                            title = { Text("Лог резолвера") },
                            description = { Text("Последние треки, источники, битрейт и обход цензуры") },
                            trailingContent = { ValuePillBadge("${resolverLogs.size}") },
                            onClick = { showLogsSheet = true },
                        ),
                    )
                    if (hasCleanupItems) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.Block,
                                title = { Text("Сброс списков и источников") },
                                description = {
                                    Text(
                                        "Дизлайков: ${cfg.dislikedTracks.size} • ЧС VK: ${cfg.blacklistedVkAudioIds.size} • Скрытых: $mutedCount • Источников: $overridesCount",
                                    )
                                },
                                onClick = { showCleanupSheet = true },
                            ),
                        )
                    }
                },
        )

        // 5. Полный бэкап (.json / Telegram)
        val backupDateFmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
        val autoBackupDesc =
            when {
                !cfg.autoBackupEnabled -> "Отключено — фоновые копии на устройство не создаются"
                latestAutoBackup != null ->
                    "Последний: ${backupDateFmt.format(Date(latestAutoBackup.timestampMs))} • копий: ${autoBackups.size}"
                else -> "Создаётся тихо раз в 5 дней (хранятся 3 копии)"
            }
        val telegramConfigured = cfg.telegramBotToken.isNotBlank() && cfg.telegramChatId.isNotBlank()
        val telegramBackupDesc =
            when {
                !cfg.telegramBackupEnabled -> "Отключено — данные не отправляются в Telegram"
                !telegramConfigured -> "Укажи Bot Token из @BotFather и определи Chat ID"
                cfg.lastTelegramBackupMs > 0L -> {
                    val mode = if (cfg.telegramAutoBackupEnabled) "авто раз в 5 дн." else "вручную"
                    "Подключён ($mode) • ${backupDateFmt.format(Date(cfg.lastTelegramBackupMs))}"
                }
                cfg.telegramAutoBackupEnabled -> "Подключён • автоотправка раз в 5 дней"
                else -> "Подключён • отправка только вручную"
            }
        Material3SettingsGroup(
            title = "Бэкап профиля (.json)",
            items =
                buildList {
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.CloudUpload,
                            title = { Text("Бэкап в Telegram-бота") },
                            description = { Text(telegramBackupDesc) },
                            trailingContent = {
                                ValuePillBadge(
                                    when {
                                        !cfg.telegramBackupEnabled -> "Выкл"
                                        telegramConfigured -> "Открыть"
                                        else -> "Настроить"
                                    },
                                )
                            },
                            onClick = { showTelegramBackupSheet = true },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Download,
                            title = { Text("Сохранить бэкап в файл") },
                            description = { Text("Лайки, скробблы ($scrobblesCount), вкус, ключи, ЧС и кэш цензуры") },
                            onClick = {
                                persistInputs()
                                exportFileLauncher.launch("metrolist_backup.json")
                            },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.SettingsBackupRestore,
                            title = { Text("Загрузить бэкап из файла") },
                            description = { Text("Восстановить настройки, лайки и скробблы из .json / .json.gz") },
                            onClick = {
                                importFileLauncher.launch(arrayOf("application/json", "application/gzip", "text/plain", "*/*"))
                            },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.ContentCopy,
                            title = { Text("Скопировать JSON в буфер") },
                            description = { Text("Быстрый перенос конфигурации без файла") },
                            onClick = {
                                persistInputs()
                                val likedSnapshot = SongLikeState.likedSongIds
                                scope.launch {
                                    val exported = withContext(Dispatchers.Default) { configStore.exportToJson(extraLikedIds = likedSnapshot) }
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("metrolist_custom_json", exported))
                                    statusMessage = "JSON скопирован в буфер"
                                }
                            },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.SettingsBackupRestore,
                            title = { Text("Тихий автобэкап на устройство") },
                            description = { Text(autoBackupDesc) },
                            trailingContent = {
                                ExpressiveSwitch(
                                    checked = cfg.autoBackupEnabled,
                                    onCheckedChange = { enabled ->
                                        configStore.update { it.copy(autoBackupEnabled = enabled) }
                                    },
                                )
                            },
                            onClick = {
                                configStore.update { it.copy(autoBackupEnabled = !it.autoBackupEnabled) }
                            },
                        ),
                    )
                    add(
                        Material3SettingsItem(
                            icon = MetrolistIcons.Outlined.Backup,
                            title = { Text("Создать локальную копию сейчас") },
                            description = { Text("Сохранить снапшот в приватную папку приложения") },
                            trailingContent = { ValuePillBadge("Сейчас") },
                            onClick = {
                                persistInputs()
                                val likedSnapshot = SongLikeState.likedSongIds
                                scope.launch {
                                    val created =
                                        withContext(Dispatchers.IO) {
                                            CustomAutoBackupManager.createBackupNow(context, configStore, likedSnapshot)
                                        }
                                    autoBackups = withContext(Dispatchers.IO) { CustomAutoBackupManager.listBackups(context) }
                                    statusMessage =
                                        if (created != null) {
                                            "Автобэкап создан (${created.fileName})"
                                        } else {
                                            "Не удалось создать автобэкап"
                                        }
                                }
                            },
                        ),
                    )
                    if (latestAutoBackup != null) {
                        add(
                            Material3SettingsItem(
                                icon = MetrolistIcons.Outlined.SettingsBackupRestore,
                                title = { Text("Восстановить из автобэкапа") },
                                description = { Text(latestAutoBackup.fileName) },
                                onClick = {
                                    scope.launch {
                                        val raw = withContext(Dispatchers.IO) { CustomAutoBackupManager.readLatestBackup(context) }
                                        if (raw.isNullOrBlank()) {
                                            statusMessage = "Автобэкап не найден"
                                            return@launch
                                        }
                                        restoreBackupPayload(raw, latestAutoBackup.fileName)
                                    }
                                },
                            ),
                        )
                    }
                },
        )
    }

    // Шторка настроек Gemini API, моделей и квот
    if (showGeminiSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        val cooldownsSec = remember(geminiUsage, activeModel, statusMessage) { geminiClient.activeCooldownsSec() }
        AdaptiveModalBottomSheet(
            onDismissRequest = {
                persistInputs()
                showGeminiSheet = false
            },
            sheetState = sheetState,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Gemini API и квоты",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedTextField(
                    value = geminiKeyInput,
                    onValueChange = { geminiKeyInput = it },
                    label = { Text("Gemini API Key (AI Studio)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            persistInputs()
                            statusMessage = "Gemini API ключ сохранён"
                            showGeminiSheet = false
                        },
                    ) {
                        Text("Сохранить")
                    }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                            if (clip.isNotBlank()) {
                                geminiKeyInput = clip
                                configStore.update { it.copy(geminiApiKey = clip) }
                                Toast.makeText(context, "Ключ вставлен и сохранён", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Буфер обмена пуст", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Text("Вставить")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(GEMINI_AI_STUDIO_URL))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }.onFailure {
                                Toast.makeText(context, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Text("AI Studio")
                    }
                }

                FilterGroupTitle("Модель (автокаскад при 429/503)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = cfg.geminiModelMode == CustomAppConfig.MODEL_MODE_AUTO,
                        onClick = { configStore.update { it.copy(geminiModelMode = CustomAppConfig.MODEL_MODE_AUTO) } },
                        label = { Text("AUTO (каскад)", maxLines = 1) },
                    )
                    GeminiClient.DEFAULT_MODELS.forEach { modelName ->
                        FilterChip(
                            selected = cfg.geminiModelMode == modelName,
                            onClick = { configStore.update { it.copy(geminiModelMode = modelName) } },
                            label = { Text(modelName.removePrefix("gemini-").removePrefix("gemma-"), maxLines = 1) },
                        )
                    }
                }

                if (geminiUsage.isNotEmpty() || cooldownsSec.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Сегодня (UTC): $geminiRequestsToday запр.",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                TextButton(
                                    onClick = { GeminiUsageTracker.resetToday() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) {
                                    Text("Сбросить", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            geminiUsage.take(5).forEach { stat ->
                                val shortModel = stat.model.removePrefix("gemini-").removePrefix("gemma-")
                                val r429Tag = if (stat.hits429Today > 0) " • 429: ${stat.hits429Today}" else ""
                                Text(
                                    text = "• $shortModel: ${stat.requestsToday} / ${stat.rpdLimit} RPD$r429Tag",
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        if (stat.hits429Today > 0 || stat.requestsToday >= stat.rpdLimit) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                )
                            }
                            if (cooldownsSec.isNotEmpty()) {
                                val cdLine =
                                    cooldownsSec.entries.take(3).joinToString(", ") { (m, sec) ->
                                        "${m.removePrefix("gemini-").removePrefix("gemma-")} (${sec}с)"
                                    }
                                Text(
                                    text = "Кулдаун: $cdLine",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Диалог ручного ввода токенов
    if (showManualTokensDialog) {
        Dialog(onDismissRequest = { showManualTokensDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Токены вручную",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = yandexInput,
                        onValueChange = { yandexInput = it },
                        label = { Text("Токен Яндекс.Музыки") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vkInput,
                        onValueChange = { vkInput = it },
                        label = { Text("Сессия / токен ВК") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showManualTokensDialog = false }) {
                            Text("Отмена")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                persistInputs()
                                statusMessage = "Токены сохранены"
                                showManualTokensDialog = false
                            },
                        ) {
                            Text("Сохранить")
                        }
                    }
                }
            }
        }
    }

    // Шторка импорта лайков
    if (showImportSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        AdaptiveModalBottomSheet(
            onDismissRequest = { showImportSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Импорт лайков в Библиотеку",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Вкус сканируется автоматически. Выбери, сколько треков добавить в «Мне нравится»:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100 to "100", 300 to "300", 500 to "500", 0 to "Все").forEach { (limit, label) ->
                        FilterChip(
                            selected = importSyncLimit == limit,
                            enabled = !isImporting,
                            onClick = { importSyncLimit = limit },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isImporting,
                        onClick = {
                            launchLibraryImport("Запускаю импорт из Я.Музыки…") { limit, progress ->
                                catalogProvider.importYandexLikes(limit, progress)
                            }
                        },
                    ) { Text("Я.Музыка") }
                    Button(
                        enabled = !isImporting,
                        onClick = {
                            launchLibraryImport("Запускаю импорт из VK…") { limit, progress ->
                                catalogProvider.importVkAudios(limit, progress)
                            }
                        },
                    ) { Text("VK") }
                    OutlinedButton(
                        enabled = !isImporting,
                        onClick = {
                            launchLibraryImport("Запускаю импорт из YouTube…") { limit, progress ->
                                catalogProvider.importYouTubeLikes(limit, progress)
                            }
                        },
                    ) { Text("YouTube") }
                    if (isImporting) {
                        OutlinedButton(
                            onClick = {
                                importJob?.cancel()
                                importJob = null
                                importProgressText = "Импорт остановлен (найденные треки сохранены)"
                            },
                        ) { Text("Стоп") }
                    }
                }
                if (!importProgressText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = importProgressText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Шторка лога резолвера (20 записей)
    if (showLogsSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        AdaptiveModalBottomSheet(
            onDismissRequest = { showLogsSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Лог резолвера (${minOf(resolverLogs.size, 20)})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (resolverLogs.isNotEmpty()) {
                        TextButton(onClick = { ResolverDiagnostics.clearLogs() }) {
                            Text("Очистить")
                        }
                    }
                }
                if (resolverLogs.isEmpty()) {
                    Text(
                        text = "Лог пока пуст — включи любой трек",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    resolverLogs.take(20).forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = entry.trackTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${entry.qualityBadge} • ${entry.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Шторка сброса списков
    if (showCleanupSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        AdaptiveModalBottomSheet(
            onDismissRequest = { showCleanupSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Сброс списков и источников",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Material3SettingsGroup(
                    items =
                        buildList {
                            if (cfg.dislikedTracks.isNotEmpty()) {
                                add(
                                    Material3SettingsItem(
                                        title = { Text("Сбросить дизлайки") },
                                        description = { Text("Скрытых треков: ${cfg.dislikedTracks.size}") },
                                        onClick = {
                                            configStore.clearDislikedTracks()
                                            statusMessage = "Список дизлайков очищен"
                                            showCleanupSheet = false
                                        },
                                    ),
                                )
                            }
                            if (mutedCount > 0) {
                                add(
                                    Material3SettingsItem(
                                        title = { Text("Вернуть скрытых артистов") },
                                        description = { Text("Автоскрытых артистов: $mutedCount") },
                                        onClick = {
                                            configStore.resetMutedArtists()
                                            statusMessage = "Скрытые артисты возвращены"
                                            showCleanupSheet = false
                                        },
                                    ),
                                )
                            }
                            if (cfg.trackSourceOverrides.isNotEmpty()) {
                                add(
                                    Material3SettingsItem(
                                        title = { Text("Сбросить ручные источники") },
                                        description = { Text("Переопределённых треков: $overridesCount") },
                                        onClick = {
                                            configStore.clearTrackSourceOverrides()
                                            statusMessage = "Ручные источники сброшены"
                                            showCleanupSheet = false
                                        },
                                    ),
                                )
                            }
                            if (cfg.blacklistedVkAudioIds.isNotEmpty()) {
                                add(
                                    Material3SettingsItem(
                                        title = { Text("Очистить чёрный список файлов VK") },
                                        description = { Text("Исключённых файлов: ${cfg.blacklistedVkAudioIds.size}") },
                                        onClick = {
                                            configStore.clearBlacklistedVkAudios()
                                            statusMessage = "Чёрный список файлов VK очищен"
                                            showCleanupSheet = false
                                        },
                                    ),
                                )
                            }
                        },
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showTelegramBackupSheet) {
        val sheetState =
            rememberModalSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        var tgTokenInput by remember(cfg.telegramBotToken) { mutableStateOf(cfg.telegramBotToken) }
        var tgChatIdInput by remember(cfg.telegramChatId) { mutableStateOf(cfg.telegramChatId) }
        var tgBusy by remember { mutableStateOf(false) }
        var tgSheetStatus by remember { mutableStateOf<String?>(null) }

        fun saveTelegramInputs() {
            configStore.update {
                it.copy(
                    telegramBotToken = tgTokenInput.trim(),
                    telegramChatId = tgChatIdInput.trim(),
                )
            }
        }

        fun readClipboardText(): String {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            return cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        }

        AdaptiveModalBottomSheet(
            onDismissRequest = {
                if (!tgBusy) {
                    saveTelegramInputs()
                    showTelegramBackupSheet = false
                }
            },
            sheetState = sheetState,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Бэкап в Telegram-бота",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Свой бот в @BotFather хранит сжатый .json.gz (лайки, порядок, вкус, скробблы) и закрепляет последний файл в чате для восстановления в 1 клик.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Material3SettingsGroup(
                    horizontalPadding = 0.dp,
                    items =
                        listOf(
                            Material3SettingsItem(
                                title = { Text("Копирование в Telegram") },
                                description = { Text("Можно полностью отключить отправку копий в Telegram") },
                                trailingContent = {
                                    ExpressiveSwitch(
                                        checked = cfg.telegramBackupEnabled,
                                        onCheckedChange = { enabled ->
                                            saveTelegramInputs()
                                            configStore.update { it.copy(telegramBackupEnabled = enabled) }
                                        },
                                    )
                                },
                                onClick = {
                                    saveTelegramInputs()
                                    configStore.update { it.copy(telegramBackupEnabled = !it.telegramBackupEnabled) }
                                },
                            ),
                            Material3SettingsItem(
                                title = { Text("Автоотправка раз в 5 дней") },
                                description = { Text("Выключи, чтобы отправлять бэкап только кнопкой вручную") },
                                enabled = cfg.telegramBackupEnabled,
                                trailingContent = {
                                    ExpressiveSwitch(
                                        checked = cfg.telegramAutoBackupEnabled,
                                        onCheckedChange = { enabled ->
                                            saveTelegramInputs()
                                            configStore.update { it.copy(telegramAutoBackupEnabled = enabled) }
                                        },
                                    )
                                },
                                onClick = {
                                    if (cfg.telegramBackupEnabled) {
                                        saveTelegramInputs()
                                        configStore.update { it.copy(telegramAutoBackupEnabled = !it.telegramAutoBackupEnabled) }
                                    }
                                },
                            ),
                            Material3SettingsItem(
                                title = { Text("Включать токены сервисов") },
                                description = { Text("Если выключено — токены VK, Яндекса, Gemini и бота не уходят в чат") },
                                enabled = cfg.telegramBackupEnabled,
                                trailingContent = {
                                    ExpressiveSwitch(
                                        checked = cfg.telegramBackupIncludeTokens,
                                        onCheckedChange = { enabled ->
                                            saveTelegramInputs()
                                            configStore.update { it.copy(telegramBackupIncludeTokens = enabled) }
                                        },
                                    )
                                },
                                onClick = {
                                    if (cfg.telegramBackupEnabled) {
                                        saveTelegramInputs()
                                        configStore.update { it.copy(telegramBackupIncludeTokens = !it.telegramBackupIncludeTokens) }
                                    }
                                },
                            ),
                        ),
                )

                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_BOTFATHER_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            Toast.makeText(context, "Не удалось открыть Telegram", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Создать бота в @BotFather")
                }

                OutlinedTextField(
                    value = tgTokenInput,
                    onValueChange = { tgTokenInput = it },
                    label = { Text("Bot Token") },
                    placeholder = { Text("123456:ABC-DEF...") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(onClick = {
                            val clip = readClipboardText()
                            if (clip.isNotBlank()) tgTokenInput = clip
                        }) { Text("Вставить") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = tgChatIdInput,
                    onValueChange = { tgChatIdInput = it },
                    label = { Text("Chat ID (личка с ботом или приватный канал)") },
                    placeholder = { Text("Например: 123456789 или -100...") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(
                            enabled = !tgBusy,
                            onClick = {
                                val token = tgTokenInput.trim()
                                if (token.isBlank()) {
                                    tgSheetStatus = "Сначала вставь Bot Token"
                                    return@TextButton
                                }
                                tgBusy = true
                                tgSheetStatus = "Ищу последний чат с ботом…"
                                scope.launch {
                                    val res = TelegramBackupClient.detectChatId(token)
                                    tgBusy = false
                                    res.onSuccess { chat ->
                                        tgChatIdInput = chat.chatId
                                        configStore.update {
                                            it.copy(
                                                telegramBotToken = token,
                                                telegramChatId = chat.chatId,
                                            )
                                        }
                                        tgSheetStatus = "Чат найден: ${chat.title} (${chat.chatId})"
                                    }.onFailure { err ->
                                        tgSheetStatus = err.message ?: "Не удалось определить чат"
                                    }
                                }
                            },
                        ) { Text("Найти чат") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!tgSheetStatus.isNullOrBlank()) {
                    Text(
                        text = tgSheetStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        enabled = !tgBusy && cfg.telegramBackupEnabled,
                        onClick = {
                            persistInputs()
                            saveTelegramInputs()
                            val likedSnapshot = SongLikeState.likedSongIds
                            tgBusy = true
                            tgSheetStatus = "Отправляю бэкап в Telegram…"
                            scope.launch {
                                val res =
                                    CustomAutoBackupManager.pushToTelegramNow(
                                        configStore = configStore,
                                        extraLikedIds = likedSnapshot,
                                    )
                                tgBusy = false
                                res.onSuccess { up ->
                                    val kb = (up.sizeBytes / 1024.0).coerceAtLeast(0.1)
                                    val pinText = if (up.pinned) "закреплён" else "без закрепления"
                                    val msg = String.format(Locale.US, "Отправлено в Telegram (%.1f КБ, %s)", kb, pinText)
                                    tgSheetStatus = msg
                                    statusMessage = msg
                                }.onFailure { err ->
                                    tgSheetStatus = "Ошибка: ${err.message}"
                                }
                            }
                        },
                    ) {
                        if (tgBusy) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Text("Отправить сейчас")
                        }
                    }

                    OutlinedButton(
                        enabled = !tgBusy,
                        onClick = {
                            saveTelegramInputs()
                            val token = tgTokenInput.trim()
                            val chatId = tgChatIdInput.trim()
                            tgBusy = true
                            tgSheetStatus = "Скачиваю последний закреплённый бэкап…"
                            scope.launch {
                                val dl = TelegramBackupClient.downloadLatestBackup(token, chatId)
                                dl.onSuccess { res ->
                                    val ok = restoreBackupPayload(res.rawJson, "Telegram: ${res.fileName}")
                                    tgBusy = false
                                    if (ok) {
                                        tgSheetStatus = "Восстановлено из ${res.fileName}"
                                        showTelegramBackupSheet = false
                                    } else {
                                        tgSheetStatus = statusMessage ?: "Ошибка восстановления"
                                    }
                                }.onFailure { err ->
                                    tgBusy = false
                                    tgSheetStatus = "Ошибка: ${err.message}"
                                }
                            }
                        },
                    ) {
                        Text("Восстановить из Telegram")
                    }

                    TextButton(
                        enabled = !tgBusy,
                        onClick = {
                            saveTelegramInputs()
                            showTelegramBackupSheet = false
                        },
                    ) {
                        Text("Готово")
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    activeOAuthProvider?.let { provider ->
        ServiceOAuthWebViewDialog(
            provider = provider,
            onTokenCaptured = { capturedToken ->
                activeOAuthProvider = null
                when (provider) {
                    OAuthProvider.VK -> {
                        vkInput = capturedToken
                        VkWebSession.invalidateCachedToken()
                        vkProvider.resetFloodCooldown()
                        configStore.update { it.copy(vkToken = capturedToken) }
                        CustomCatalogProvider.triggerBackgroundTasteScan(configStore, force = true)
                        statusMessage = "Веб-сессия ВК сохранена — проверяю аудио…"
                        scope.launch {
                            statusMessage =
                                vkProvider.checkTokenDetailed(capturedToken).fold(
                                    onSuccess = { "VK: $it" },
                                    onFailure = { "VK: ${it.message ?: "ошибка проверки"}" },
                                )
                        }
                    }
                    OAuthProvider.YANDEX -> {
                        yandexInput = capturedToken
                        configStore.update { it.copy(yandexToken = capturedToken) }
                        CustomCatalogProvider.triggerBackgroundTasteScan(configStore, force = true)
                        statusMessage = "Вход в Яндекс выполнен — проверяю подписку Плюс…"
                        scope.launch {
                            val st = yandexProvider.checkPlusStatus(capturedToken)
                            statusMessage =
                                when (st) {
                                    YandexPlusStatus.ACTIVE -> "Яндекс подключён (Плюс активен)"
                                    YandexPlusStatus.NO_PLUS -> "Яндекс подключён (без Плюса — для потока будет VK/YTM)"
                                    else -> "Токен Яндекса сохранён"
                                }
                        }
                    }
                }
            },
            onDismiss = { activeOAuthProvider = null },
        )
    }
}

@Composable
fun SearchAiPlaylistCard(
    query: String,
    aiWaveEngine: AiWaveEngine,
    onPlaySongs: (List<SongItem>, Int, String) -> Unit,
    onEnqueueSongs: (List<SongItem>) -> Unit,
    onSaveToLibrary: ((String, List<SongItem>) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isLoading by remember(query) { mutableStateOf(true) }
    var result by remember(query) { mutableStateOf<AiPlaylistResult?>(null) }
    var errorText by remember(query) { mutableStateOf<String?>(null) }
    var savedToLibrary by remember(query) { mutableStateOf(false) }

    LaunchedEffect(query) {
        isLoading = true
        errorText = null
        result = null
        savedToLibrary = false
        aiWaveEngine
            .generateCustomPlaylist(
                requestText = query,
                onPartialReady = { partial ->
                    if (partial.isNotEmpty()) {
                        result = AiPlaylistResult(query = query, songs = partial)
                    }
                },
            ).onSuccess { built -> result = built }
            .onFailure { err ->
                if (result == null) {
                    errorText = err.message ?: "Не удалось собрать подборку"
                }
            }
        isLoading = false
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = MetrolistIcons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "ИИ-подборка: «$query»",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isLoading && result != null) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                isLoading && result == null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Подбираю треки…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                errorText != null && result == null -> {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                result != null -> {
                    val songs = result!!.songs
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(
                            onClick = { onPlaySongs(songs, 0, result!!.query) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(MetrolistIcons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Играть (${songs.size})")
                        }
                        OutlinedButton(
                            onClick = { onEnqueueSongs(songs) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("В очередь")
                        }
                        if (onSaveToLibrary != null) {
                            OutlinedButton(
                                enabled = !savedToLibrary,
                                onClick = {
                                    onSaveToLibrary(result!!.query, songs)
                                    savedToLibrary = true
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(if (savedToLibrary) "Сохранено" else "В плейлисты")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(songs, key = { _, item -> item.id }) { index, song ->
                            val artistText = song.artists.joinToString(", ") { it.name }
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onPlaySongs(songs, index, result!!.query) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${index + 1}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(26.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (artistText.isNotBlank()) {
                                        Text(
                                            text = artistText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
