package com.runcraft.app

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.OutdoorSports
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

private val Muted = Color(0xFF8C8C92)


/** 密码显示掩码（替代已弃用的 PasswordVisualTransformation）：真实输入仍在 TextFieldState，仅显示为圆点。 */
private val PasswordMask = OutputTransformation {
    if (length > 0) {
        replace(0, length, "•".repeat(length))
    }
}

/**
 * Miuix 新版 TextField(state: TextFieldState, …) 的薄封装。
 * 旧版 TextField(value: String, onValueChange: …, singleLine, visualTransformation) 已弃用；
 * 这里用 TextFieldState 承载输入，并与外部 String 状态双向同步。
 */
@Composable
private fun MiuixTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    password: Boolean = false,
    singleLine: Boolean = true,
) {
    val state = rememberTextFieldState(initialText = value)
    // 外部 value 改变（程序赋值/切页）→ 同步到 TextFieldState
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    // 用户输入 → 外部 onValueChange
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != value) currentOnValueChange(text)
        }
    }
    TextField(
        state = state,
        modifier = modifier,
        label = label,
        keyboardOptions = keyboardOptions,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        outputTransformation = if (password) PasswordMask else null,
    )
}

@Composable
private fun primaryButtonColors() = ButtonDefaults.buttonColors(
    color = MiuixTheme.colorScheme.primary,
    contentColor = MiuixTheme.colorScheme.onPrimary,
)

/** 根界面：三页 + Miuix NavigationBar。 */
@Composable
fun RunCraftApp(act: MainActivity) {
    val ui = act.ui
    HarmonyMiuixTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            // edge-to-edge：页面铺满整屏（含状态栏/导航栏/键盘区域），岛浮在最上层。
            // 底栏（Miuix FloatingNavigationBar）内部自带 windowInsetsPadding(navigationBars ∪ cutout)，
            // 贴在导航栏上方；不含 ime → 键盘弹出时底栏保持原位（被键盘盖住）。
            // 页面内容则用 statusBarsPadding + safeDrawing 底部 inset（导航栏 ∪ ime）自己避让键盘。
            Box(Modifier.fillMaxSize()) {
                when (ui.tab) {
                    0 -> RunPage(act)
                    1 -> AccountPage(act)
                    else -> SettingsPage(act)
                }
                if (ui.reachDialog) ReachDialog(ui)
                Box(Modifier.align(Alignment.BottomCenter)) {
                    FloatingNavigationBar {
                    FloatingNavigationBarItem(
                        selected = ui.tab == 0,
                        onClick = { ui.tab = 0 },
                        icon = MiuixIcons.Symbol.OutdoorSports.toImageVector(),
                        label = "跑步",
                    )
                    FloatingNavigationBarItem(
                        selected = ui.tab == 1,
                        onClick = { ui.tab = 1 },
                        icon = MiuixIcons.Symbol.ContactsCircle.toImageVector(),
                        label = "账号",
                    )
                    FloatingNavigationBarItem(
                        selected = ui.tab == 2,
                        onClick = { ui.tab = 2 },
                        icon = MiuixIcons.Symbol.Settings.toImageVector(),
                        label = "设置",
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.title1,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MiuixTheme.textStyles.title4)
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MiuixTheme.textStyles.body2, color = Muted, modifier = modifier.padding(top = 6.dp))
}

/* ============================ 跑步页 ============================ */

@Composable
private fun RunPage(act: MainActivity) {
    val ui = act.ui
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        PageTitle("跑步")

        val key = ui.mapKey.trim()
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp),
            cornerRadius = 26.dp,
            insideMargin = PaddingValues(0.dp),
        ) {
            if (ui.mapCacheBusy) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在清理地图缓存…", color = Muted)
                }
            } else if (key.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "未设置高德 Key\n请到「设置」填写后才能显示地图并选点",
                        fontSize = 13.sp,
                        color = Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                key(ui.mapEpoch) {
                    val mv = act.mapViewForCompose()
                    if (mv != null) {
                        // 切 tab 时复用地图；更换 Key、清理缓存或退出时释放。
                        AndroidView(factory = { mv }, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)))
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = "地图初始化失败", fontSize = 13.sp, color = Muted)
                        }
                    }
                }
            }
        }

        // 状态
        Text(
            text = ui.runState,
            style = MiuixTheme.textStyles.body1,
            modifier = Modifier.padding(top = 10.dp),
        )

        // 实时进度：时间 / 步数 / 公里（同一框内三行进度条）
        if (ui.progShow) {
            ProgressPanel(ui)
        }

        // 速率
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "速率", style = MiuixTheme.textStyles.body2, color = Muted)
            Spacer(Modifier.weight(1f))
            Text(text = ui.speedText, style = MiuixTheme.textStyles.title4)
        }
        Slider(
            value = ui.speedMps,
            onValueChange = { act.changeSpeed(it.toDouble()) },
            onValueChangeFinished = { act.persistSpeed() },
            modifier = Modifier.fillMaxWidth(),
            valueRange = 0f..10f,
            steps = 99,
        )

        // 开始
        Button(
            onClick = { act.onStartClick() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            colors = primaryButtonColors(),
        ) {
            Text(text = ui.startText, style = MiuixTheme.textStyles.button)
        }

        // 日志
        Text(
            text = ui.runLog,
            style = MiuixTheme.textStyles.body2,
            color = Muted,
            modifier = Modifier.padding(top = 8.dp, bottom = 96.dp),
        )
    }
}

/* ============================ 账号页 ============================ */

@Composable
private fun AccountPage(act: MainActivity) {
    val ui = act.ui
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        PageTitle("账号")
        val ver = ui.version

        if (!ui.loggedIn) {
            // 登录输入放在 RunUiState：切 tab 页面销毁重建后，已输入/已保存的账号不丢
            val user = ui.loginUser
            val pass = ui.loginPass

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                            insideMargin = PaddingValues(16.dp),
            ) {
                SectionTitle("登录")

                TextButton(
                    text = if (ui.schoolName.isEmpty()) "选择学校" else "学校：${ui.schoolName}　（点击更换）",
                    onClick = { act.openSchoolDialog() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )

                MiuixTextField(
                    value = user,
                    onValueChange = { ui.loginUser = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    label = "账号 / 学号",
                    singleLine = true,
                )

                MiuixTextField(
                    value = pass,
                    onValueChange = { ui.loginPass = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    label = "密码",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    password = true,
                )

                Button(
                    onClick = { act.doLogin(user.trim(), pass) },
                    enabled = !ui.loginBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    colors = primaryButtonColors(),
                ) {
                    Text(text = "登录")
                }

                Text(
                    text = ui.loginMsg,
                    style = MiuixTheme.textStyles.body2,
                    color = Muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        } else {
            val name = if (ui.userName.isEmpty()) ui.userNumber else ui.userName
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                            insideMargin = PaddingValues(16.dp),
            ) {
                SectionTitle("账号信息")
                Hint(
                    "学校：${ui.schoolLabel}\n账号：${ui.userNumber}（$name）\nuserId：${ui.userId}\ndeptId：${ui.deptId}",
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (ui.cookieValid) "登录状态：有效" else "登录状态已失效（cookie/token 无效）",
                        style = MiuixTheme.textStyles.body2,
                        color = if (ui.cookieValid) Muted else Color(0xFFD32F2F),
                        modifier = Modifier.weight(1f),
                    )
                    if (!ui.cookieValid) {
                        TextButton(text = "重新登录", onClick = { act.logout() })
                    }
                }
            }

            // 今日跑步里程进度：今日已跑 / 每日上限（满则显示已达标）
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                insideMargin = PaddingValues(16.dp),
            ) {
                SectionTitle("今日跑步里程")
                Spacer(Modifier.height(8.dp))
                ProgressRow(
                    label = "今日已跑",
                    cur = String.format(Locale.US, "%.3f km", ui.todayRangeKm),
                    total = String.format(Locale.US, "%.1f km", ui.todayLimitKm),
                    frac = ui.todayRangeKm / maxOf(0.01f, ui.todayLimitKm),
                    barColor = MiuixTheme.colorScheme.primary,
                    trackColor = Color(0xFFE8E8ED),
                )
                if (ui.todayReached) {
                    Text(
                        text = "今日跑步里程已达标",
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else {
                    Text(
                        text = String.format(Locale.US, "还差 %.3f km 达标", maxOf(0f, ui.todayLimitKm - ui.todayRangeKm)),
                        style = MiuixTheme.textStyles.body2,
                        color = Muted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                            insideMargin = PaddingValues(16.dp),
            ) {
                SectionTitle("服务器记录的有效距离")
                val statLines = ui.accountText.split("\n")
                Text(
                    text = statLines[0],
                    style = MiuixTheme.textStyles.title2,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (statLines.size > 1) {
                    Text(
                        text = statLines[1],
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    Button(
                        onClick = { act.refreshStats() },
                        modifier = Modifier.weight(1f),
                    ) { Text("刷新", style = MiuixTheme.textStyles.button) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { act.logout() },
                        modifier = Modifier.weight(1f),
                    ) { Text("退出登录", style = MiuixTheme.textStyles.button) }
                }
            }

            // 不再在进入账号页时自动 refreshStats()：账号数据（accountText/today* 等）保留在 RunUiState，
            // 只在启动、登录成功、上传成功时刷新；页面里的「刷新」按钮仍可手动刷新。
        }

        if (ui.schoolDialog) SchoolDialog(act)
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun SchoolDialog(act: MainActivity) {
    val ui = act.ui
    // 弹窗退出时自动取消请求。加载与关键词分离，返回时只显示当前输入的匹配项。
    val scope = rememberCoroutineScope()
    val input = rememberTextFieldState()
    val query = input.text.toString().trim()
    var directory by remember { mutableStateOf(SchoolDirectory.shared.cached) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val matches = remember(directory, query) { directory?.search(query) }
    val missing = directory?.missing ?: 0
    val message = when {
        loading -> if (missing == 0) "正在加载学校目录…" else "正在补全学校目录…"
        failed -> "学校目录获取失败，请检查网络后重试。"
        query.length < 2 -> "请输入至少 2 个字"
        matches == null -> "点击搜索加载学校目录"
        else -> buildString {
            when {
                matches.total == 0 && missing > 0 -> append("已加载的学校中暂无匹配")
                matches.total == 0 -> append("未找到「$query」")
                else -> append("找到 ${matches.total} 所学校")
            }
            if (matches.total > matches.visible.size) append("，仅显示前 ${matches.visible.size} 所，请细化关键词")
            if (missing > 0) append("；还有 $missing 个省份未加载")
        }
    }
    Dialog(onDismissRequest = { ui.schoolDialog = false }) {
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(text = "选择学校", style = MiuixTheme.textStyles.title3)
                TextField(
                    state = input,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    label = "输入学校名称（至少 2 个字）",
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                Text(
                    text = message,
                    style = MiuixTheme.textStyles.body2,
                    color = Muted,
                    modifier = Modifier.padding(top = 6.dp),
                )
                // 所有学校共用一个可滑动的圆角容器（不是每个学校各自一个按钮框）
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFFF1F1F5),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        matches?.visible.orEmpty().forEach { s ->
                            TextButton(
                                text = s.name + (if (s.province.isEmpty()) "" else "（${s.province}）"),
                                onClick = { act.pickSchool(s) },
                                modifier = Modifier.fillMaxWidth(),
                                minHeight = 42.dp,
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.Transparent,
                                    textColor = Color(0xFF1B1B1F),
                                ),
                            )
                        }
                    }
                }
                if (directory == null || missing > 0) {
                    Button(
                        enabled = !loading && query.length >= 2,
                        onClick = {
                            if (!loading) {
                                loading = true
                                failed = false
                                scope.launch {
                                    try {
                                        directory = SchoolDirectory.shared.load()
                                    } catch (_: IOException) {
                                        failed = true
                                    } finally {
                                        loading = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = primaryButtonColors(),
                    ) {
                        val label = when {
                            loading -> "加载中…"
                            missing > 0 -> "重试未加载的省份"
                            failed -> "重新加载"
                            else -> "搜索学校"
                        }
                        Text(label, style = MiuixTheme.textStyles.button)
                    }
                }
                TextButton(
                    text = "取消",
                    onClick = { ui.schoolDialog = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
            }
        }
    }
}

/* ============================ 设置页 ============================ */

@Composable
private fun StorageCard(act: MainActivity) {
    val ui = act.ui
    var summary by remember { mutableStateOf("正在统计…") }
    LaunchedEffect(ui.storageRevision) {
        val usage = withContext(Dispatchers.IO) {
            runCatching { act.appStorage().measure() }.getOrNull()
        }
        fun size(bytes: Long) = Formatter.formatShortFileSize(act, bytes)
        summary = if (usage == null) "暂时无法统计，请稍后刷新。" else {
            buildString {
                append("2D 地图缓存：${size(usage.mapBytes)}")
                if (usage.legacyBytes > 0) append("\n旧版 3D 地图缓存：${size(usage.legacyBytes)}")
                append("\n演练及旧更新附件：${size(usage.extraBytes)}")
            }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("存储空间")
            Spacer(Modifier.weight(1f))
            TextButton(text = "刷新", onClick = { ui.storageRevision++ })
        }
        Text(summary, style = MiuixTheme.textStyles.body2)
        Hint("清理新旧地图缓存，不删除账号、路线或高德 Key。再次浏览时需要联网加载地图。")
        Button(
            onClick = { act.clearMapCache() },
            enabled = !ui.mapCacheBusy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(if (ui.mapCacheBusy) "清理中…" else "清理地图缓存", style = MiuixTheme.textStyles.button)
        }
        if (ui.mapCacheMessage.isNotEmpty()) Hint(ui.mapCacheMessage)
    }
}

@Composable
private fun SettingsPage(act: MainActivity) {
    val ui = act.ui
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        PageTitle("设置")

        // 跑步类型
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
                    insideMargin = PaddingValues(16.dp),
        ) {
            SectionTitle("跑步类型")
            // 类型代码按 0→6 升序（0 自由跑 / 1 阳光跑 / 2 早操跑 / 5 场地锻炼 / 6 定向越野），名称不带数字
            val types = listOf(0 to "自由跑", 1 to "阳光跑", 2 to "早操跑", 5 to "场地锻炼", 6 to "定向越野")
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                types.chunked(2).forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { (code, label) ->
                            if (ui.runType == code) {
                                Button(
                                    onClick = { act.saveRunType(code) },
                                    modifier = Modifier.weight(1f),
                                    minHeight = 40.dp,
                                    colors = primaryButtonColors(),
                                ) { Text(label, style = MiuixTheme.textStyles.button) }
                            } else {
                                TextButton(
                                    text = label,
                                    onClick = { act.saveRunType(code) },
                                    modifier = Modifier.weight(1f),
                                    minHeight = 40.dp,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Text(
                text = "当前：" + (types.firstOrNull { it.first == ui.runType }?.second ?: "未选择"),
                style = MiuixTheme.textStyles.body2,
                color = Muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // 高德 Key
        var keyText by remember { mutableStateOf(ui.mapKey) }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
                    insideMargin = PaddingValues(16.dp),
        ) {
            SectionTitle("高德 Key")
            Hint("填写你申请的 Android 平台高德 Key（需绑定包名 ${act.packageName} 与下面的签名 SHA1）。保存后立即生效。")
            MiuixTextField(
                value = keyText,
                onValueChange = { keyText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = "高德 Key",
                singleLine = true,
            )
            Button(
                onClick = { act.saveMapKey(keyText.trim()) },
                enabled = !ui.mapCacheBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                colors = primaryButtonColors(),
            ) {
                Text("保存 Key", style = MiuixTheme.textStyles.button)
            }
            Hint("当前签名 SHA1：" + act.signingSha1())
        }

        // 学校服务器（高级）
        var srv by remember { mutableStateOf(act.session.server) }
        var code by remember { mutableStateOf(act.session.schoolCode) }
        var sid by remember { mutableStateOf(act.session.schoolId) }
        var sname by remember { mutableStateOf(ui.schoolName) }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
                    insideMargin = PaddingValues(16.dp),
        ) {
            SectionTitle("学校服务器（高级）")
            Hint("搜索学校返回 601 时，可手动填：服务器地址 school_url（如 https://xxx.boxkj.com/）、schoolCode（请求头 school 与 Basic 用户名）、school_id（数字）、学校名。")
            MiuixTextField(
                value = srv,
                onValueChange = { srv = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = "服务器地址",
                singleLine = true,
            )
            MiuixTextField(
                value = code,
                onValueChange = { code = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = "schoolCode",
                singleLine = true,
            )
            MiuixTextField(
                value = sid,
                onValueChange = { sid = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = "school_id（数字）",
                singleLine = true,
            )
            MiuixTextField(
                value = sname,
                onValueChange = { sname = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = "学校名",
                singleLine = true,
            )
            Button(
                onClick = { act.saveSchool(srv, code, sid, sname) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                colors = primaryButtonColors(),
            ) {
                Text("保存学校设置", style = MiuixTheme.textStyles.button)
            }
        }

        StorageCard(act)

        // 检查更新（GitHub Releases）
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            insideMargin = PaddingValues(16.dp),
        ) {
            SectionTitle("检查更新")
            Hint("从 GitHub Releases 检查新版本。安装包直接交给系统安装，不另存副本。")
            Text(
                text = "当前版本：v" + act.currentVersionName(),
                style = MiuixTheme.textStyles.body2,
                color = Muted,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (ui.updateMsg.isNotEmpty()) {
                Text(
                    text = ui.updateMsg,
                    style = MiuixTheme.textStyles.body2,
                    color = Muted,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (ui.updateHasNew && ui.updateNotes.isNotEmpty()) {
                Text(
                    text = ui.updateNotes,
                    style = MiuixTheme.textStyles.body2,
                    color = Muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (ui.updateBusy && ui.updateStage == "installing") {
                Text(
                    text = "下载并写入安装会话：${ui.updateProgress}%",
                    style = MiuixTheme.textStyles.body2,
                    color = Muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Button(
                onClick = { act.checkForUpdate() },
                enabled = !ui.updateBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                colors = primaryButtonColors(),
            ) {
                Text(
                    if (ui.updateBusy && ui.updateStage == "checking") "检查中…" else "检查更新",
                    style = MiuixTheme.textStyles.button,
                )
            }
            if (ui.updateHasNew && ui.updateCanInstall) {
                Button(
                    onClick = { act.installUpdate() },
                    enabled = !ui.updateBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    colors = primaryButtonColors(),
                ) {
                    Text(
                        if (ui.updateBusy) "安装中…" else "下载并安装 ${ui.updateTag}",
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }

        Spacer(Modifier.height(96.dp))
    }
}

/* ============================ 跑步进度面板 ============================ */

@Composable
private fun ProgressPanel(ui: RunUiState) {
    val barColor = MiuixTheme.colorScheme.primary
    val trackColor = Color(0xFFE8E8ED)
    val okColor = Color(0xFF34C759)
    val overColor = Color(0xFFFF3B30)

    val sec = ui.progSec
    val secMin = ui.progSecTotal.coerceAtLeast(1)
    val secMax = Math.max(ui.progSecMax, 0)          // 0 表示规则不设上限（endQualifiedTime = -1）
    val hasMax = secMax > 0
    val timeOver = hasMax && sec > secMax
    val timeOk = sec >= secMin && (!hasMax || sec <= secMax)
    val timeStatus = when {
        timeOver -> "超出合格时间"
        timeOk -> "已达标"
        else -> "未到合格时间"
    }
    // 时间进度：
    //  - 未到合格时间下限（startQualifiedTime）：进度条不走（0）；
    //  - 落在下限~上限之间：从 0 匀速走到满格（(sec-下限)/(上限-下限)），上限随已跑距离放大时进度会跟着回退；
    //  - 达到上限：满格；超过上限：满格且变红（timeOver → overColor）。
    val timeFrac = when {
        sec < secMin -> 0f
        !hasMax -> 1f
        sec >= secMax -> 1f
        else -> (sec - secMin).toFloat() / (secMax - secMin).coerceAtLeast(1)
    }
    val steps = ui.progSteps
    val stepsGoal = ui.progStepsTotal.coerceAtLeast(1)
    val stepsOk = steps >= stepsGoal
    val distM = ui.progDistM
    val distGoalM = ui.progDistTotalM.coerceAtLeast(1f)
    val distOk = distM >= distGoalM

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        cornerRadius = 20.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // 时间：未到下限不走；下限→上限之间逐渐走满；到上限满格；超上限满格变红
            ProgressRow(
                label = "时间",
                status = timeStatus,
                statusColor = when {
                    timeOver -> overColor
                    timeOk -> okColor
                    else -> Muted
                },
                cur = TrackEngine.formatSportTime(sec.toLong()),
                total = if (hasMax) minutesText(secMin) + "~" + minutesText(secMax) + " 分钟"
                        else minutesText(secMin) + " 分钟以上",
                frac = timeFrac,
                barColor = when {
                    timeOver -> overColor
                    timeOk -> okColor
                    else -> barColor
                },
                trackColor = trackColor,
            )
            Spacer(Modifier.height(10.dp))
            // 步数：服务器下发的合格步数 step
            ProgressRow(
                label = "步数",
                status = if (stepsOk) "已达标" else "未达标",
                statusColor = if (stepsOk) okColor else Muted,
                cur = steps.toString(),
                total = "$stepsGoal 步",
                frac = steps.toFloat() / stepsGoal,
                barColor = if (stepsOk) okColor else barColor,
                trackColor = trackColor,
            )
            Spacer(Modifier.height(10.dp))
            // 公里：服务器下发的合格距离 totalRange（km）
            ProgressRow(
                label = "公里",
                status = if (distOk) "已达标" else "未达标",
                statusColor = if (distOk) okColor else Muted,
                cur = String.format(Locale.US, "%.3f", distM / 1000.0),
                total = String.format(Locale.US, "%.3f km", distGoalM / 1000.0),
                frac = distM / distGoalM,
                barColor = if (distOk) okColor else barColor,
                trackColor = trackColor,
            )
        }
    }
}

/** 合格时间（秒）→ 分钟文本：整分钟不带小数（4、20），否则保留 1 位（如 4.5）。 */
private fun minutesText(sec: Int): String =
    if (sec % 60 == 0) (sec / 60).toString() else String.format(Locale.US, "%.1f", sec / 60.0)

@Composable
private fun ProgressRow(
    label: String,
    cur: String,
    total: String,
    frac: Float,
    barColor: Color,
    trackColor: Color,
    status: String? = null,
    statusColor: Color = Muted,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MiuixTheme.textStyles.body1)
            if (status != null) {
                Spacer(Modifier.width(6.dp))
                Text(text = status, style = MiuixTheme.textStyles.footnote1, color = statusColor)
            }
            Spacer(Modifier.weight(1f))
            Text(text = "$cur / $total", style = MiuixTheme.textStyles.body2, color = Muted)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(trackColor),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun ReachDialog(ui: RunUiState) {
    Dialog(onDismissRequest = { ui.reachDialog = false }) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(20.dp),
        ) {
            Text(text = "今日跑步里程已达标", style = MiuixTheme.textStyles.title4)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "服务器提示今日里程已达标，今天无需再跑，明天再来吧。",
                style = MiuixTheme.textStyles.body2,
                color = Muted,
            )
            Button(
                onClick = { ui.reachDialog = false },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                colors = primaryButtonColors(),
            ) { Text("知道了", style = MiuixTheme.textStyles.button) }
        }
    }
}
