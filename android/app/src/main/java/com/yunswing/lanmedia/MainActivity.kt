package com.yunswing.lanmedia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
        AlertDialog(
            onDismissRequest = { if (!downloadingUpdate) updateDialog = null },
            title = { Text("发现新版本 ${meta.version}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("当前：${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
                    if (meta.changeNotes.isNotEmpty()) {
                        meta.changeNotes.forEach { Text("· $it") }
                    }
                    if (downloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TvFocusButton(
                    text = if (downloadingUpdate) "下载中…" else "下载并安装",
                    onClick = {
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
                    enabled = !downloadingUpdate,
                )
            },
            dismissButton = {
                TvFocusButton(
                    text = "稍后",
                    onClick = { updateDialog = null },
                    enabled = !downloadingUpdate,
                )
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
    val mediaFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { mediaFocus.requestFocus() }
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
                .focusGroup(),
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
                text = "遥控器上下移动，当前选中为亮黄色。默认推荐媒体端。",
                fontSize = 18.sp,
                color = TvIdleMuted,
            )
            Spacer(Modifier.height(8.dp))
            TvHomeCard(
                title = "媒体端",
                subtitle = "浏览电脑影库（默认）",
                icon = Icons.Default.VideoLibrary,
                onClick = onMedia,
                modifier = Modifier.focusRequester(mediaFocus),
            )
            TvHomeCard(
                title = "网页端",
                subtitle = "扫码用手机投网页到电视",
                icon = Icons.Default.Language,
                onClick = onWeb,
            )
            TvHomeCard(
                title = if (checkingUpdate) "检查更新中…" else "检查更新",
                subtitle = "当前版本 $appVersion",
                icon = Icons.Default.SystemUpdate,
                onClick = onCheckUpdate,
                enabled = !checkingUpdate,
                actionLabel = "检查",
            )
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
                error = it.message ?: "无法连接主机"
                entries = emptyList()
            }
        }
    }

    LaunchedEffect(Unit) { reloadBrowse("") }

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
                    when (entry.type) {
                        "dir" -> reloadBrowse(entry.path)
                        "image" -> {
                            selectedFile = entry
                            screen = Screen.Image
                        }
                        "video" -> {
                            selectedFile = entry
                            screen = Screen.Video
                        }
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
    val toolbarFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(entries, loading, error) {
        delay(120)
        if (!loading && error == null && entries.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
            listState.animateScrollToItem(0)
        } else {
            runCatching { toolbarFocus.requestFocus() }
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
                .focusRequester(toolbarFocus)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val toList = Modifier.focusProperties { down = firstItemFocus }
            TvToolbarButton(label = "返回", modifier = toList, onClick = onBack)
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
            TvToolbarButton(label = "刷新", modifier = toList, onClick = onRefresh)
            TvToolbarButton(label = "设置", modifier = toList, onClick = onSettings)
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
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .focusProperties { up = toolbarFocus }
                            .padding(vertical = 10.dp),
                    ) {
                        itemsIndexed(entries, key = { _, item -> item.path }) { index, entry ->
                            EntryRow(
                                entry = entry,
                                onOpen = { onOpen(entry) },
                                modifier = if (index == 0) {
                                    Modifier
                                        .focusRequester(firstItemFocus)
                                        .focusProperties { up = toolbarFocus }
                                } else {
                                    Modifier.focusProperties { up = toolbarFocus }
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
        Text(
            if (focused) "▶ 确定打开" else "打开",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (focused) TvFocusText else TvFocusFill,
        )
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
        Text("选中项为亮黄色。返回键回到影库。", color = TvIdleMuted)
        OutlinedTextField(
            value = host,
            onValueChange = onHost,
            label = { Text("PC 局域网 IP（Media Desk）") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = port,
            onValueChange = onPort,
            label = { Text("端口") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Text(
            "默认连接 Windows PC 的 Media Desk（192.168.31.28:8091）。",
            color = TvIdleMuted,
        )
        Text("应用版本：$appVersion", color = TvIdleText)
        TvFocusButton(
            text = if (checkingUpdate) "检查中…" else "检查更新",
            onClick = onCheckUpdate,
            enabled = !checkingUpdate,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstFocus),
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
    Column(Modifier.fillMaxSize().background(TvPageBg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvToolbarButton(label = "返回", onClick = onBack)
            Text(title, style = MaterialTheme.typography.titleLarge, color = TvIdleText)
        }
        AsyncImage(
            model = url,
            contentDescription = title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun VideoPlayerScreen(url: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }
    Column(Modifier.fillMaxSize().background(TvPageBg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvToolbarButton(label = "返回") {
                player.pause()
                onBack()
            } // trailing lambda = onClick（modifier 在前）
            Text(title, style = MaterialTheme.typography.titleLarge, color = TvIdleText)
        }
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
