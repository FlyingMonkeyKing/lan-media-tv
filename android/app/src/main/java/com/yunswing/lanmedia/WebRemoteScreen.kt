package com.yunswing.lanmedia

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

private enum class WebMenuAction {
    BackPage,
    Home,
    Pairing,
    Close,
}

@Composable
fun WebRemoteScreen(onBackToHome: () -> Unit) {
    val context = LocalContext.current
    var currentUrl by remember { mutableStateOf<String?>(null) }
    /** 仅外部（手机提交）打开的目标；WebView 内部跳转不改这个，避免 update 重载清掉历史 */
    var externalLoadUrl by remember { mutableStateOf<String?>(null) }
    var externalLoadSeq by remember { mutableIntStateOf(0) }
    var serverReady by remember { mutableStateOf(false) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var showPairing by remember { mutableStateOf(true) }
    var showBrowseMenu by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val controlUrl = remember {
        val ip = NetworkUtils.preferredLanIp() ?: "电视IP"
        "http://$ip:${BuildConfig.CONTROL_PORT}/"
    }

    DisposableEffect(Unit) {
        val server = ControlServer(
            context = context.applicationContext,
            port = BuildConfig.CONTROL_PORT,
            onOpenUrl = { url ->
                currentUrl = url
                externalLoadUrl = url
                externalLoadSeq += 1
                showPairing = false
                showBrowseMenu = false
            },
            currentUrlProvider = { currentUrl },
        )
        try {
            server.start(10_000, false)
            serverReady = true
            serverError = null
        } catch (e: Exception) {
            serverReady = false
            serverError = e.message ?: "无法启动局域网服务"
        }
        onDispose {
            server.stop()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun tryBrowserBack(): Boolean {
        val wv = webViewRef ?: return false
        if (!wv.canGoBack()) return false
        wv.goBack()
        return true
    }

    fun openBrowseMenu() {
        if (!showPairing && !currentUrl.isNullOrBlank()) {
            showBrowseMenu = true
        }
    }

    fun handleBrowseMenu(action: WebMenuAction) {
        showBrowseMenu = false
        when (action) {
            WebMenuAction.BackPage -> {
                if (!tryBrowserBack()) {
                    showPairing = true
                }
            }
            WebMenuAction.Home -> onBackToHome()
            WebMenuAction.Pairing -> showPairing = true
            WebMenuAction.Close -> {
                // 关掉菜单，焦点回到 WebView
                webViewRef?.requestFocus()
            }
        }
    }

    // 浏览中：返回键优先网页后退；没有历史则打开菜单（不要直接吞掉导致出不去）
    BackHandler(enabled = !showPairing && !currentUrl.isNullOrBlank() && !showBrowseMenu) {
        if (!tryBrowserBack()) {
            openBrowseMenu()
        }
    }

    BackHandler(enabled = showBrowseMenu) {
        showBrowseMenu = false
        webViewRef?.requestFocus()
    }

    BackHandler(enabled = showPairing || currentUrl.isNullOrBlank()) {
        onBackToHome()
    }

    if (showBrowseMenu) {
        WebBrowseMenuDialog(
            canGoBack = webViewRef?.canGoBack() == true,
            onAction = { handleBrowseMenu(it) },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF12141A)),
    ) {
        if (!currentUrl.isNullOrBlank()) {
            WebPane(
                externalUrl = externalLoadUrl ?: currentUrl!!,
                loadSeq = externalLoadSeq,
                menuOpen = showBrowseMenu,
                onWebViewReady = { webViewRef = it },
                onUrlLoaded = { loaded ->
                    if (currentUrl != loaded) currentUrl = loaded
                },
                onBrowserBackKey = {
                    if (!tryBrowserBack()) {
                        openBrowseMenu()
                    }
                    true
                },
                onMenuKey = {
                    openBrowseMenu()
                    true
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (showPairing || currentUrl.isNullOrBlank()) {
            PairingOverlay(
                controlUrl = controlUrl,
                serverReady = serverReady,
                serverError = serverError,
                currentUrl = currentUrl,
                onContinue = { if (!currentUrl.isNullOrBlank()) showPairing = false },
                onBackHome = onBackToHome,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!showBrowseMenu) {
            // 右上角只做提示：WebView 会抢走焦点，按钮用遥控器点不到
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
                    .background(Color(0xCC1A2030), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFF4A5568), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "按遥控器「设置」键打开菜单\n（返回上一页 / 返回首页）",
                    color = Color(0xFFF2F4F8),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
            }
        }
    }
}

@Composable
private fun WebBrowseMenuDialog(
    canGoBack: Boolean,
    onAction: (WebMenuAction) -> Unit,
) {
    val items = remember(canGoBack) {
        buildList {
            add(WebMenuAction.BackPage to if (canGoBack) "返回上一页" else "返回上一页（无历史，将回扫码页）")
            add(WebMenuAction.Home to "返回首页")
            add(WebMenuAction.Pairing to "扫码换页")
            add(WebMenuAction.Close to "继续浏览")
        }
    }
    var selected by remember { mutableIntStateOf(if (canGoBack) 0 else 1) }
    val dialogFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { dialogFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = { onAction(WebMenuAction.Close) },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 640.dp)
                .background(Color(0xFF1B2130), RoundedCornerShape(20.dp))
                .border(2.dp, TvIdleBorder, RoundedCornerShape(20.dp))
                .padding(28.dp)
                .focusRequester(dialogFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        isTvUpKey(e) -> {
                            selected = (selected - 1 + items.size) % items.size
                            true
                        }
                        isTvDownKey(e) -> {
                            selected = (selected + 1) % items.size
                            true
                        }
                        isTvConfirmKey(e) -> {
                            onAction(items[selected].first)
                            true
                        }
                        isTvBackKey(e) || isTvMenuOrSettingsKey(e) -> {
                            onAction(WebMenuAction.Close)
                            true
                        }
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "网页操作",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TvIdleText,
            )
            Text(
                "上下键选择，确定键确认。再按设置键可关闭。",
                fontSize = 15.sp,
                color = TvIdleMuted,
            )
            items.forEachIndexed { index, (_, label) ->
                TvFocusButton(
                    text = label,
                    onClick = { onAction(items[index].first) },
                    modifier = Modifier.fillMaxWidth(),
                    selected = selected == index,
                    danger = items[index].first == WebMenuAction.Home,
                )
            }
        }
    }
}

@Composable
private fun PairingOverlay(
    controlUrl: String,
    serverReady: Boolean,
    serverError: String?,
    currentUrl: String?,
    onContinue: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qrBitmap = remember(controlUrl) {
        runCatching { QrEncoder.encode(controlUrl, 640) }.getOrNull()
    }
    val homeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { homeFocus.requestFocus() }
    }

    Box(
        modifier = modifier.background(Color(0xF012141A)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.88f)
                .background(Color(0xFF1A2030), RoundedCornerShape(24.dp))
                .padding(36.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1.1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "网页端",
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF2F4F8),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "用手机扫描右侧二维码，打开局域网控制页，输入网址后提交，电视就会显示该网页。",
                    fontSize = 20.sp,
                    lineHeight = 30.sp,
                    color = Color(0xFFB7C0D0),
                )
                Spacer(Modifier.height(22.dp))
                Text(
                    text = if (serverReady) "控制地址" else "服务未就绪",
                    fontSize = 16.sp,
                    color = Color(0xFF8A94A8),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = controlUrl,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF3D8BFF),
                )
                if (!serverError.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(text = serverError, color = Color(0xFFE35D5D), fontSize = 16.sp)
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!currentUrl.isNullOrBlank()) {
                        TvFocusButton(
                            text = "继续浏览当前网页",
                            onClick = onContinue,
                        )
                    }
                    TvFocusButton(
                        text = "返回首页",
                        onClick = onBackHome,
                        modifier = Modifier.focusRequester(homeFocus),
                        danger = true,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "浏览网页时：按遥控器「设置」键打开菜单（返回上一页 / 返回首页 / 扫码换页）。返回键优先网页后退。",
                    fontSize = 15.sp,
                    color = Color(0xFF7E889C),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(320.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(300.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "控制页二维码",
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text("二维码生成失败", color = Color.Black)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("扫一扫打开控制页", color = Color(0xFFB7C0D0), fontSize = 16.sp)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPane(
    externalUrl: String,
    loadSeq: Int,
    menuOpen: Boolean,
    onWebViewReady: (WebView) -> Unit,
    onUrlLoaded: (String) -> Unit,
    onBrowserBackKey: () -> Boolean,
    onMenuKey: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isFocusable = true
                isFocusableInTouchMode = true
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
                        if (!pageUrl.isNullOrBlank()) onUrlLoaded(pageUrl)
                    }
                }
                setOnKeyListener { _, keyCode, event ->
                    if (event.action != AndroidKeyEvent.ACTION_DOWN) return@setOnKeyListener false
                    when {
                        keyCode == AndroidKeyEvent.KEYCODE_BACK ||
                            keyCode == AndroidKeyEvent.KEYCODE_ESCAPE -> onBrowserBackKey()
                        isTvMenuOrSettingsKeyCode(keyCode) -> onMenuKey()
                        else -> false
                    }
                }
                onWebViewReady(this)
                tag = loadSeq
                loadUrl(externalUrl)
                requestFocus()
            }
        },
        update = { view ->
            // 只在手机新提交网址时加载；内部跳转绝不 loadUrl，否则会清空 canGoBack 历史
            if (view.tag != loadSeq) {
                view.tag = loadSeq
                view.loadUrl(externalUrl)
            }
            // 菜单打开时不要抢焦点；关掉菜单后把焦点还回来
            if (!menuOpen && !view.hasFocus()) {
                view.requestFocus()
            }
        },
    )
}
