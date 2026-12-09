package com.yunswing.lanmedia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LanMediaApp(onExitApp = { finish() })
            }
        }
    }
}

private enum class AppMode { Home, Media, Web }
private enum class Screen { Browse, Settings, Image, Video }

@Composable
fun LanMediaApp(onExitApp: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var appMode by remember { mutableStateOf(AppMode.Home) }
    var showExitDialog by remember { mutableStateOf(false) }
    var updateDialog by remember { mutableStateOf<UpdateMeta?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }

    fun performCheckUpdate(promptIfLatest: Boolean) {
        if (checkingUpdate || downloadingUpdate) return
        scope.launch {
            checkingUpdate = true
            updateStatus = null
            when (val r = AppUpdate.checkForUpdate()) {
                is UpdateCheckResult.Available -> updateDialog = r.meta
                is UpdateCheckResult.Latest ->
                    if (promptIfLatest) updateStatus = "当前已是最新版本（${BuildConfig.VERSION_NAME}）"
                is UpdateCheckResult.Unavailable ->
                    if (promptIfLatest) updateStatus = "暂无可用更新渠道"
                is UpdateCheckResult.Error -> updateStatus = r.message
            }
            checkingUpdate = false
        }
    }

    BackHandler(enabled = appMode == AppMode.Home && !showExitDialog) {
        showExitDialog = true
    }

    if (showExitDialog) {
        TvExitConfirmDialog(
            onConfirmExit = {
                showExitDialog = false
                onExitApp()
            },
            onCancel = { showExitDialog = false },
        )
    }

    updateDialog?.let { meta ->
        TvUpdateConfirmDialog(
            meta = meta,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            downloading = downloadingUpdate,
            downloadProgress = downloadProgress,
            onDismiss = { if (!downloadingUpdate) updateDialog = null },
            onInstall = {
                scope.launch {
                    downloadingUpdate = true
                    downloadProgress = 0f
                    val apk = AppUpdate.downloadApk(context, meta.apkUrl) { w, t ->
                        downloadProgress = if (t > 0) w.toFloat() / t else 0f
                    }
                    downloadingUpdate = false
                    apk.onSuccess { file ->
                        updateDialog = null
                        AppUpdate.installApk(context, file)
                    }.onFailure {
                        updateStatus = it.message ?: "下载失败"
                    }
                }
            },
        )
    }

    when (appMode) {
        AppMode.Home -> {
            HomeScreen(
                appVersion = BuildConfig.VERSION_NAME,
                updateStatus = updateStatus,
                checkingUpdate = checkingUpdate,
                onMedia = {
                    updateStatus = null
                    appMode = AppMode.Media
                },
                onWeb = {
                    updateStatus = null
                    appMode = AppMode.Web
                },
                onCheckUpdate = { performCheckUpdate(promptIfLatest = true) },
            )
        }

        AppMode.Web -> {
            WebRemoteScreen(onBackToHome = { appMode = AppMode.Home })
        }

        AppMode.Media -> {
            MediaModeApp(
                updateStatus = updateStatus,
                checkingUpdate = checkingUpdate,
                onCheckUpdate = { performCheckUpdate(promptIfLatest = true) },
                onBackToHome = { appMode = AppMode.Home },
            )
        }
    }
}

@Composable
private fun HomeScreen(
    appVersion: String,
    updateStatus: String?,
    checkingUpdate: Boolean,
    onMedia: () -> Unit,
    onWeb: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    // 不用 Compose 焦点链：部分电视盒焦点显示与确定键命中不一致，会误进媒体端。
    // 改为上下键改选中下标，确定键只执行当前项。
    data class HomeItem(
        val title: String,
        val subtitle: String,
        val icon: androidx.compose.ui.graphics.vector.ImageVector,
        val actionLabel: String,
        val enabled: Boolean,
        val onClick: () -> Unit,
    )
    val items = listOf(
        HomeItem("媒体端", "浏览电脑影库（默认）", Icons.Default.VideoLibrary, "进入", true, onMedia),
        HomeItem("网页端", "扫码用手机投网页到电视", Icons.Default.Language, "进入", true, onWeb),
        HomeItem(
            title = if (checkingUpdate) "检查更新中…" else "检查更新",
            subtitle = "当前版本 $appVersion",
            icon = Icons.Default.SystemUpdate,
            actionLabel = "检查",
            enabled = !checkingUpdate,
            onClick = onCheckUpdate,
        ),
    )
    var selected by remember { mutableStateOf(0) }
    val panelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { panelFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvPageBg),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .padding(32.dp)
                .focusRequester(panelFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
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
                            val item = items[selected]
                            if (item.enabled) item.onClick()
                            true
                        }
                        else -> false
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "局域网电视",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = TvIdleText,
            )
            Text(
                text = "上下键选择，确定键进入。当前高亮为黄色。",
                fontSize = 18.sp,
                color = TvIdleMuted,
            )
            Spacer(Modifier.height(8.dp))
            items.forEachIndexed { index, item ->
                TvHomeCard(
                    title = item.title,
                    subtitle = item.subtitle,
                    icon = item.icon,
                    onClick = {
                        selected = index
                        if (item.enabled) item.onClick()
                    },
                    enabled = item.enabled,
                    actionLabel = item.actionLabel,
                    selected = selected == index,
                )
            }
            if (!updateStatus.isNullOrBlank()) {
                Text(text = updateStatus, color = TvIdleMuted, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun MediaModeApp(
    updateStatus: String?,
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onBackToHome: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { HostPrefs(context) }
    var host by remember { mutableStateOf(prefs.loadHost()) }
    var portText by remember { mutableStateOf(prefs.loadPort().toString()) }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var screen by remember { mutableStateOf(Screen.Browse) }
    var selectedFile by remember { mutableStateOf<MediaEntry?>(null) }
    val scope = rememberCoroutineScope()

    fun api(): LanApi {
        val port = portText.toIntOrNull() ?: BuildConfig.DEFAULT_PORT
        return LanApi(host.trim(), port)
    }

    fun reloadBrowse(path: String = currentPath) {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) { api().browse(path) }
            loading = false
            result.onSuccess {
                currentPath = it.path
                entries = it.entries
            }.onFailure {
                val port = portText.toIntOrNull() ?: BuildConfig.DEFAULT_PORT
                error = "无法连接 ${host.trim()}:$port（${it.message ?: "MediaDesk 未响应"}）。请确认 PC 已启动 MediaDesk，或到设置里改 IP。"
                entries = emptyList()
            }
        }
    }

    // 进入影库时自动探测可用 MediaDesk，避免默认 IP 写错导致「服务未启动」
    LaunchedEffect(Unit) {
        loading = true
        error = null
        val savedHost = host.trim()
        val savedPort = portText.toIntOrNull() ?: BuildConfig.DEFAULT_PORT
        val reachable = withContext(Dispatchers.IO) {
            if (LanApi(savedHost, savedPort).health()) {
                MediaHostProbe.Candidate(savedHost, savedPort)
            } else {
                MediaHostProbe.findReachable(savedHost, savedPort)
            }
        }
        if (reachable != null) {
            if (reachable.host != savedHost || reachable.port != savedPort) {
                host = reachable.host
                portText = reachable.port.toString()
                prefs.save(reachable.host, reachable.port)
            }
            reloadBrowse("")
        } else {
            loading = false
            error = "未发现局域网 MediaDesk（已试 $savedHost:$savedPort 等）。请确认 PC 已启动服务，或到设置填写正确 IP（当前电脑多为 192.168.31.29:8091）。"
        }
    }

    when (screen) {
        Screen.Settings -> {
            BackHandler { screen = Screen.Browse }
            SettingsScreen(
                host = host,
                port = portText,
                appVersion = BuildConfig.VERSION_NAME,
                updateStatus = updateStatus,
                checkingUpdate = checkingUpdate,
                onHost = { host = it },
                onPort = { portText = it },
                onCheckUpdate = onCheckUpdate,
                onSave = {
                    val port = portText.toIntOrNull() ?: BuildConfig.DEFAULT_PORT
                    prefs.save(host, port)
                    screen = Screen.Browse
                    reloadBrowse("")
                },
                onBack = { screen = Screen.Browse },
            )
        }

        Screen.Image -> {
            val entry = selectedFile
            if (entry != null) {
                BackHandler { screen = Screen.Browse }
                ImageViewerScreen(url = api().fileUrl(entry.path), title = entry.name) {
                    screen = Screen.Browse
                }
            }
        }

        Screen.Video -> {
            val entry = selectedFile
            if (entry != null) {
                BackHandler { screen = Screen.Browse }
                VideoPlayerScreen(url = api().fileUrl(entry.path), title = entry.name) {
                    screen = Screen.Browse
                }
            }
        }

        Screen.Browse -> {
            BackHandler {
                if (currentPath.isEmpty()) {
                    onBackToHome()
                } else {
                    val parent = currentPath.substringBeforeLast('/', "")
                    reloadBrowse(parent)
                }
            }
            BrowseScreen(
                title = if (currentPath.isEmpty()) "影库根目录" else currentPath,
                hostLine = "${host.trim()}:${portText.toIntOrNull() ?: BuildConfig.DEFAULT_PORT}",
                entries = entries,
                loading = loading,
                error = error,
                onRefresh = { reloadBrowse(currentPath) },
                onSettings = { screen = Screen.Settings },
                onOpen = { entry ->
                    when (entry.type.lowercase()) {
                        "image", "img", "photo" -> {
                            selectedFile = entry
                            screen = Screen.Image
                        }
                        "video", "movie", "media" -> {
                            selectedFile = entry
                            screen = Screen.Video
                        }
                        // dir / folder / drive / 其它未知一律当目录进（H 盘等）
                        else -> reloadBrowse(entry.path)
                    }
                },
                onBack = {
                    if (currentPath.isEmpty()) {
                        onBackToHome()
                    } else {
                        val parent = currentPath.substringBeforeLast('/', "")
                        reloadBrowse(parent)
                    }
                },
            )
        }
    }
}

@Composable
private fun BrowseScreen(
    title: String,
    hostLine: String,
    entries: List<MediaEntry>,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (MediaEntry) -> Unit,
    onBack: () -> Unit,
) {
    val refreshFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    // 进子目录后若焦点落到「返回」，确定键残留会立刻退出甚至回首页。短暂锁住顶栏点击。
    var toolbarLockedUntil by remember { mutableStateOf(0L) }
    fun toolbarClick(action: () -> Unit) {
        if (android.os.SystemClock.uptimeMillis() < toolbarLockedUntil) return
        action()
    }
    fun openEntry(entry: MediaEntry) {
        toolbarLockedUntil = android.os.SystemClock.uptimeMillis() + 700
        onOpen(entry)
    }

    LaunchedEffect(entries, loading, error) {
        delay(160)
        if (!loading && error == null && entries.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
            runCatching { listState.animateScrollToItem(0) }
        } else if (!loading) {
            // 空目录/出错时焦点到「刷新」，绝不要默认落到「返回」
            runCatching { refreshFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvPageBg),
    ) {
        // 不用 TopAppBar：电视上顶栏按钮常进不了焦点链；改成可左右切换的 focusGroup
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF161B26))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val toList = Modifier.focusProperties {
                down = if (entries.isNotEmpty() && !loading && error == null) {
                    firstItemFocus
                } else {
                    refreshFocus
                }
            }
            // 「返回」放右侧，降低进目录后误触概率
            TvToolbarButton(label = "刷新", modifier = toList.focusRequester(refreshFocus), onClick = { toolbarClick(onRefresh) })
            TvToolbarButton(label = "设置", modifier = toList, onClick = { toolbarClick(onSettings) })
            Box(modifier = Modifier.weight(1f)) {
                Column {
                    Text(
                        text = title,
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold,
                        color = TvIdleText,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = hostLine,
                        color = TvIdleMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
            }
            TvToolbarButton(label = "返回", modifier = toList, onClick = { toolbarClick(onBack) })
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(TvPageBg),
        ) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = TvFocusFill)
                error != null -> Text(
                    "连接失败：$error\n请确认 Windows PC 已运行 Media Desk 影库服务，且 IP/端口正确。",
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    color = TvIdleText,
                )

                entries.isEmpty() -> Text(
                    "此目录为空",
                    Modifier.align(Alignment.Center),
                    color = TvIdleMuted,
                )

                else -> {
                    // 只有首项把「上」链到顶栏；其余项走默认上下焦点，否则往下翻后再按上会焦点乱跳甚至闪退
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .padding(vertical = 10.dp),
                    ) {
                        itemsIndexed(entries, key = { _, item -> item.path }) { index, entry ->
                            EntryRow(
                                entry = entry,
                                onOpen = { openEntry(entry) },
                                modifier = if (index == 0) {
                                    Modifier
                                        .focusRequester(firstItemFocus)
                                        .focusProperties { up = refreshFocus }
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvToolbarButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (interaction, focused) = rememberTvFocusState()
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .scale(if (focused) 1.08f else 1f)
            .clip(shape)
            .background(if (focused) TvFocusFill else Color(0xFF2A3348))
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) TvFocusBorder else TvIdleBorder,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .onPreviewKeyEvent { e ->
                if (isTvConfirmKey(e)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (focused) TvFocusText else TvIdleText,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
    }
}

@Composable
private fun EntryRow(
    entry: MediaEntry,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (interaction, focused) = rememberTvFocusState()
    val icon = when (entry.type) {
        "dir" -> Icons.Default.Folder
        "image" -> Icons.Default.Image
        else -> Icons.Default.Movie
    }
    val typeLabel = when (entry.type) {
        "dir" -> "文件夹"
        "image" -> "图片"
        "video" -> "视频"
        else -> entry.type
    }
    val sizeLabel = when (entry.type) {
        "image", "video" -> formatFileSize(entry.sizeBytes)
        else -> ""
    }
    TvFocusRow(
        focused = focused,
        onClick = onOpen,
        interactionSource = interaction,
        modifier = modifier,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (focused) TvFocusText else TvFocusFill,
        )
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) TvFocusText else TvIdleText,
            )
            Text(
                typeLabel,
                fontSize = 15.sp,
                color = if (focused) Color(0xFF333333) else TvIdleMuted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (sizeLabel.isNotEmpty()) {
                Text(
                    sizeLabel,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (focused) TvFocusText else TvIdleMuted,
                )
            }
            Text(
                if (focused) "▶ 确定打开" else if (sizeLabel.isEmpty()) "打开" else "",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) TvFocusText else TvFocusFill,
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    host: String,
    port: String,
    appVersion: String,
    updateStatus: String?,
    checkingUpdate: Boolean,
    onHost: (String) -> Unit,
    onPort: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(TvPageBg)
            .verticalScroll(rememberScrollState())
            .padding(28.dp)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("主机设置", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = TvIdleText)
        Text(
            "输入框：选中黄框后按确定键才开始输入；输入中按返回结束编辑。上下键可继续切换其他项。",
            color = TvIdleMuted,
        )
        TvOutlinedTextField(
            value = host,
            onValueChange = onHost,
            label = "PC 局域网 IP（Media Desk）",
            modifier = Modifier.fillMaxWidth(),
            focusRequester = firstFocus,
        )
        TvOutlinedTextField(
            value = port,
            onValueChange = onPort,
            label = "端口",
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Text(
            "默认连接 Windows PC 的 MediaDesk（192.168.31.29:8091）。进影库时会自动探测可用主机。",
            color = TvIdleMuted,
        )
        Text("应用版本：$appVersion", color = TvIdleText)
        TvFocusButton(
            text = if (checkingUpdate) "检查中…" else "检查更新",
            onClick = onCheckUpdate,
            enabled = !checkingUpdate,
            modifier = Modifier.fillMaxWidth(),
        )
        if (updateStatus != null) {
            Text(updateStatus, color = TvIdleMuted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvFocusButton(
                text = "保存并返回",
                onClick = onSave,
                modifier = Modifier.weight(1f),
            )
            TvFocusButton(
                text = "取消",
                onClick = onBack,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ImageViewerScreen(url: String, title: String, onBack: () -> Unit) {
    // 打开瞬间焦点若落在「返回」，确定键的 KeyUp 会立刻关掉预览（闪一下就关）
    val contentFocus = remember { FocusRequester() }
    val backLockedUntil = remember { android.os.SystemClock.uptimeMillis() + 900L }
    fun guardedBack() {
        if (android.os.SystemClock.uptimeMillis() < backLockedUntil) return
        onBack()
    }
    LaunchedEffect(Unit) {
        runCatching { contentFocus.requestFocus() }
        delay(16)
        runCatching { contentFocus.requestFocus() }
    }
    Column(Modifier.fillMaxSize().background(TvPageBg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvToolbarButton(label = "返回", onClick = { guardedBack() })
            Text(title, style = MaterialTheme.typography.titleLarge, color = TvIdleText)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(contentFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    // 锁定期吞掉残留确定键，避免误关
                    if (android.os.SystemClock.uptimeMillis() < backLockedUntil && isTvConfirmKey(e)) {
                        true
                    } else {
                        false
                    }
                },
        ) {
            AsyncImage(
                model = url,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format("%d:%02d:%02d", h, m, s)
    } else {
        String.format("%d:%02d", m, s)
    }
}

@Composable
private fun VideoPlayerScreen(url: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val contentFocus = remember { FocusRequester() }
    val backLockedUntil = remember { android.os.SystemClock.uptimeMillis() + 900L }
    // MediaDesk /api/file 支持 Range；ExoPlayer 流式播放，不要整文件下完再播
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            playWhenReady = true
            prepare()
        }
    }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(true) }

    fun guardedBack() {
        if (android.os.SystemClock.uptimeMillis() < backLockedUntil) return
        player.pause()
        onBack()
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration
        val cur = player.currentPosition.coerceAtLeast(0L)
        val target = (cur + deltaMs).coerceAtLeast(0L)
        player.seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
        positionMs = player.currentPosition
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(Unit) {
        runCatching { contentFocus.requestFocus() }
        delay(16)
        runCatching { contentFocus.requestFocus() }
    }
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            playing = player.isPlaying
            delay(400)
        }
    }

    Column(Modifier.fillMaxSize().background(TvPageBg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvToolbarButton(label = "返回", onClick = { guardedBack() })
            Text(title, style = MaterialTheme.typography.titleLarge, color = TvIdleText, modifier = Modifier.weight(1f))
            Text(
                "${formatPlaybackTime(positionMs)} / ${formatPlaybackTime(durationMs)}",
                color = TvIdleMuted,
                fontSize = 16.sp,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .focusRequester(contentFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    when {
                        android.os.SystemClock.uptimeMillis() < backLockedUntil && isTvConfirmKey(e) -> true
                        isTvLeftKey(e) -> {
                            seekBy(-10_000L)
                            true
                        }
                        isTvRightKey(e) -> {
                            seekBy(10_000L)
                            true
                        }
                        isTvConfirmKey(e) -> {
                            if (player.isPlaying) player.pause() else player.play()
                            playing = player.isPlaying
                            true
                        }
                        else -> false
                    }
                },
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        // 关掉系统控制器，避免它抢走左右键；进度用遥控器左右键控制
                        useController = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xCC0B0F18))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                val progress = if (durationMs > 0) {
                    (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF2A3348)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(8.dp)
                            .background(TvFocusFill),
                    )
                }
                Text(
                    text = if (playing) "确定键暂停 · 左右键快退/快进 10 秒" else "确定键播放 · 左右键快退/快进 10 秒",
                    color = TvIdleMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
