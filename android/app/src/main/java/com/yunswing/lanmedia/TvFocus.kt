package com.yunswing.lanmedia

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/** 小米等电视遥控器中间键/确定键：部分机型不走 Compose clickable，需显式拦截 */
fun isTvConfirmKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    when (event.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> return true
    }
    return when (event.nativeKeyEvent.keyCode) {
        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
        AndroidKeyEvent.KEYCODE_ENTER,
        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
        AndroidKeyEvent.KEYCODE_BUTTON_A,
        AndroidKeyEvent.KEYCODE_BUTTON_SELECT,
        AndroidKeyEvent.KEYCODE_SPACE,
        -> true
        else -> false
    }
}

/** 返回键：退出输入态时用，避免误退整页 */
fun isTvBackKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.Back || event.key == Key.Escape) return true
    return event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_BACK
}

/** 左右键：部分电视盒 Compose Key 映射不准，同时认原生 DPAD */
fun isTvLeftKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.DirectionLeft) return true
    return event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT
}

fun isTvRightKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.DirectionRight) return true
    return event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
}

fun isTvUpKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.DirectionUp) return true
    return event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
}

fun isTvDownKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.DirectionDown) return true
    return event.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN
}

/**
 * 遥控器「设置 / 菜单」键：网页浏览时用来弹出操作菜单。
 * 小米等盒子常见 KEYCODE_SETTINGS / MENU / INFO。
 */
fun isTvMenuOrSettingsKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    when (event.key) {
        Key.Menu, Key.Settings -> return true
    }
    return when (event.nativeKeyEvent.keyCode) {
        AndroidKeyEvent.KEYCODE_MENU,
        AndroidKeyEvent.KEYCODE_SETTINGS,
        AndroidKeyEvent.KEYCODE_INFO,
        AndroidKeyEvent.KEYCODE_TV_CONTENTS_MENU,
        AndroidKeyEvent.KEYCODE_GUIDE,
        -> true
        else -> false
    }
}

/** 原生 KeyEvent 版（给 WebView OnKeyListener 用） */
fun isTvMenuOrSettingsKeyCode(keyCode: Int): Boolean {
    return when (keyCode) {
        AndroidKeyEvent.KEYCODE_MENU,
        AndroidKeyEvent.KEYCODE_SETTINGS,
        AndroidKeyEvent.KEYCODE_INFO,
        AndroidKeyEvent.KEYCODE_TV_CONTENTS_MENU,
        AndroidKeyEvent.KEYCODE_GUIDE,
        -> true
        else -> false
    }
}

/** 电视遥控器选中：高对比黄底，远距离也看得清 */
val TvFocusFill = Color(0xFFFFE14A)
val TvFocusBorder = Color(0xFFFFFFFF)
val TvFocusText = Color(0xFF111111)
val TvIdleFill = Color(0xFF222836)
val TvIdleBorder = Color(0xFF4A5568)
val TvIdleText = Color(0xFFF2F4F8)
val TvIdleMuted = Color(0xFFA8B2C4)
val TvPageBg = Color(0xFF0E1016)
val TvDanger = Color(0xFFFF6B6B)

@Composable
fun rememberTvFocusState(): Pair<MutableInteractionSource, Boolean> {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    return interaction to focused
}

/**
 * 电视输入框：遥控器上下只「选中」黄框，按中间确定键才进入编辑；
 * 编辑中按返回只退出输入，不离开当前页。
 */
@Composable
fun TvOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    focusRequester: FocusRequester? = null,
) {
    var editing by remember { mutableStateOf(false) }
    val (interaction, wrapperFocused) = rememberTvFocusState()
    val fieldFocus = remember { FocusRequester() }
    val internalWrapperFocus = remember { FocusRequester() }
    val wrapperFocus = focusRequester ?: internalWrapperFocus
    val keyboard = LocalSoftwareKeyboardController.current
    val highlight = wrapperFocused || editing
    val shape = RoundedCornerShape(14.dp)

    fun startEditing() {
        if (!editing) editing = true
    }

    fun stopEditing() {
        if (!editing) return
        editing = false
        keyboard?.hide()
        runCatching { wrapperFocus.requestFocus() }
    }

    BackHandler(enabled = editing) { stopEditing() }

    LaunchedEffect(editing) {
        if (editing) {
            delay(16)
            runCatching { fieldFocus.requestFocus() }
            keyboard?.show()
        }
    }

    Column(
        modifier = modifier
            .focusRequester(wrapperFocus)
            .focusProperties { canFocus = !editing }
            .focusable(enabled = !editing, interactionSource = interaction)
            .scale(if (highlight) 1.02f else 1f)
            .clip(shape)
            .background(if (highlight) Color(0xFF2A3348) else Color(0xFF1A2030))
            .border(
                width = if (highlight) 4.dp else 2.dp,
                color = if (highlight) TvFocusBorder else TvIdleBorder,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = { startEditing() },
            )
            .onPreviewKeyEvent { e ->
                when {
                    !editing && isTvConfirmKey(e) -> {
                        startEditing()
                        true
                    }
                    editing && isTvBackKey(e) -> {
                        stopEditing()
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = if (editing) "输入中 · 返回键结束编辑" else "选中后按确定键开始输入",
            fontSize = 13.sp,
            color = if (highlight) TvFocusFill else TvIdleMuted,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = editing }
                .onFocusChanged { state ->
                    if (editing && !state.isFocused) {
                        editing = false
                        keyboard?.hide()
                    }
                }
                .onPreviewKeyEvent { e ->
                    if (editing && isTvBackKey(e)) {
                        stopEditing()
                        true
                    } else {
                        false
                    }
                },
            singleLine = singleLine,
            readOnly = !editing,
            keyboardOptions = keyboardOptions,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TvIdleText,
                unfocusedTextColor = TvIdleText,
                focusedBorderColor = if (editing) TvFocusFill else TvIdleBorder,
                unfocusedBorderColor = TvIdleBorder,
                focusedLabelColor = TvFocusFill,
                unfocusedLabelColor = TvIdleMuted,
                cursorColor = TvFocusFill,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun TvFocusRow(
    focused: Boolean,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .scale(if (focused) 1.03f else 1f)
            .clip(shape)
            .background(if (focused) TvFocusFill else TvIdleFill)
            .border(
                width = if (focused) 4.dp else 2.dp,
                color = if (focused) TvFocusBorder else TvIdleBorder,
                shape = shape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .onPreviewKeyEvent { e ->
                if (enabled && isTvConfirmKey(e)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (focused) {
            Box(
                Modifier
                    .width(6.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(TvFocusText),
            )
        }
        content()
    }
}

@Composable
fun TvFocusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    minHeight: Dp = 56.dp,
    selected: Boolean? = null,
) {
    val (interaction, focused) = rememberTvFocusState()
    val active = selected ?: focused
    val shape = RoundedCornerShape(999.dp)
    val bg = when {
        !enabled -> Color(0xFF2A2F3A)
        active -> TvFocusFill
        danger -> Color(0xFF4A2020)
        else -> TvIdleFill
    }
    val border = when {
        active -> TvFocusBorder
        danger -> TvDanger
        else -> TvIdleBorder
    }
    val fg = when {
        active -> TvFocusText
        else -> TvIdleText
    }
    Box(
        modifier = modifier
            .height(minHeight)
            .scale(if (active) 1.05f else 1f)
            .clip(shape)
            .background(bg)
            .border(width = if (active) 4.dp else 2.dp, color = border, shape = shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .onPreviewKeyEvent { e ->
                if (enabled && isTvConfirmKey(e)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun TvHomeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    actionLabel: String = "进入",
    /** 首页用上下键选中时传入；为 null 则仍跟系统焦点 */
    selected: Boolean? = null,
) {
    val (interaction, focused) = rememberTvFocusState()
    val active = selected ?: focused
    TvFocusRow(
        focused = active,
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier,
        enabled = enabled,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) TvFocusText else Color(0xFFFFE14A),
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) TvFocusText else TvIdleText,
            )
            Text(
                subtitle,
                fontSize = 15.sp,
                color = if (active) Color(0xFF333333) else TvIdleMuted,
            )
        }
        Text(
            actionLabel,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) TvFocusText else Color(0xFFFFE14A),
        )
    }
}

@Composable
fun TvExitConfirmDialog(
    onConfirmExit: () -> Unit,
    onCancel: () -> Unit,
) {
    // Dialog 在部分电视上 Compose 焦点左右跳不过去；用左右键改选中态更稳
    var selectExit by remember { mutableStateOf(false) }
    val dialogFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { dialogFocus.requestFocus() }
    }
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1B2130))
                .border(2.dp, TvIdleBorder, RoundedCornerShape(20.dp))
                .padding(28.dp)
                .focusRequester(dialogFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        isTvLeftKey(e) -> {
                            selectExit = false
                            true
                        }
                        isTvRightKey(e) -> {
                            selectExit = true
                            true
                        }
                        isTvConfirmKey(e) -> {
                            if (selectExit) onConfirmExit() else onCancel()
                            true
                        }
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("退出应用？", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = TvIdleText)
            Text(
                "左右键选择，确定键确认。当前高亮为黄色块。",
                fontSize = 16.sp,
                color = TvIdleMuted,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TvFocusButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    selected = !selectExit,
                )
                TvFocusButton(
                    text = "退出",
                    onClick = onConfirmExit,
                    modifier = Modifier.weight(1f),
                    danger = true,
                    selected = selectExit,
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
fun TvUpdateConfirmDialog(
    meta: UpdateMeta,
    currentVersionName: String,
    currentVersionCode: Int,
    downloading: Boolean,
    downloadProgress: Float,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 与退出框同理：Dialog 上 Compose 焦点左右跳不过去，用左右键改选中态
    var selectInstall by remember { mutableStateOf(true) }
    val dialogFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { dialogFocus.requestFocus() }
    }
    Dialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !downloading,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 640.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1B2130))
                .border(2.dp, TvIdleBorder, RoundedCornerShape(20.dp))
                .padding(28.dp)
                .focusRequester(dialogFocus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (downloading) return@onPreviewKeyEvent true
                    when {
                        isTvLeftKey(e) -> {
                            selectInstall = false
                            true
                        }
                        isTvRightKey(e) -> {
                            selectInstall = true
                            true
                        }
                        isTvConfirmKey(e) -> {
                            if (selectInstall) onInstall() else onDismiss()
                            true
                        }
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "发现新版本 ${meta.version}",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TvIdleText,
            )
            Text(
                "当前：$currentVersionName（$currentVersionCode）",
                fontSize = 16.sp,
                color = TvIdleMuted,
            )
            if (meta.changeNotes.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    meta.changeNotes.forEach { note ->
                        Text("· $note", fontSize = 16.sp, color = TvIdleText)
                    }
                }
            }
            if (downloading) {
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("正在下载…", fontSize = 15.sp, color = TvIdleMuted)
            } else {
                Text(
                    "左右键选择「稍后 / 下载并安装」，确定键确认。",
                    fontSize = 15.sp,
                    color = TvIdleMuted,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TvFocusButton(
                    text = "稍后",
                    onClick = { if (!downloading) onDismiss() },
                    modifier = Modifier.weight(1f),
                    enabled = !downloading,
                    selected = !selectInstall,
                )
                TvFocusButton(
                    text = if (downloading) "下载中…" else "下载并安装",
                    onClick = { if (!downloading) onInstall() },
                    modifier = Modifier.weight(1f),
                    enabled = !downloading,
                    selected = selectInstall,
                )
            }
        }
    }
}
