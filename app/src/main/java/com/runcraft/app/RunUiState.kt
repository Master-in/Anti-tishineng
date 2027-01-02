package com.runcraft.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Compose 前端状态容器：MainActivity 负责写入（业务逻辑），Miuix 界面负责读取。
 * 所有可变属性都是 Compose Snapshot 状态，改动会自动触发重组。
 */
class RunUiState {
    /** 底部导航当前页：0 跑步 / 1 账号 / 2 设置 */
    var tab by mutableIntStateOf(0)

    /* 跑步页 */
    var runState by mutableStateOf("")
    var runLog by mutableStateOf("")
    var startText by mutableStateOf("开始")
    var speedMps by mutableFloatStateOf(3.0f)
    var speedText by mutableStateOf("3.0 m/s")
    var mapKey by mutableStateOf("")
    var mapEpoch by mutableIntStateOf(0)

    /* 达标进度面板：时间 / 步数 / 公里 三行；进度目标取服务器下发规则的合格标准（不是整条路线全程） */
    var progShow by mutableStateOf(false)
    var progSec by mutableIntStateOf(0)            // 当前已跑秒数
    var progSecTotal by mutableIntStateOf(1)       // 合格时间下限（秒）：startQualifiedTime × 60
    var progSecMax by mutableIntStateOf(1)         // 合格时间上限（秒）：endQualifiedTime × 60
    var progSteps by mutableIntStateOf(0)          // 当前步数
    var progStepsTotal by mutableIntStateOf(1)     // 合格步数：规则 step（如 1000 步）
    var progDistM by mutableFloatStateOf(0f)       // 当前距离（米）
    var progDistTotalM by mutableFloatStateOf(1f)  // 合格距离（米）：规则 totalRange（km）× 1000

    /* 今日里程进度 + 登录态检测 */
    var todayRangeKm by mutableFloatStateOf(0f)
    var todayLimitKm by mutableFloatStateOf(2.4f)
    var todayReached by mutableStateOf(false)
    var cookieValid by mutableStateOf(true)
    var reachDialog by mutableStateOf(false)

    /* 账号页 */
    var loggedIn by mutableStateOf(false)
    var loginBusy by mutableStateOf(false)
    var loginMsg by mutableStateOf("登录成功后显示账号信息与服务器记录的有效距离")
    var accountText by mutableStateOf("加载中…")
    var userNumber by mutableStateOf("")
    var userName by mutableStateOf("")
    var userId by mutableStateOf("")
    var deptId by mutableStateOf("")
    var schoolName by mutableStateOf("")
    var schoolLabel by mutableStateOf("")

    /* 学校选择弹层 */
    var schoolDialog by mutableStateOf(false)
    var schoolKeyword by mutableStateOf("")
    var schoolMsg by mutableStateOf("先输入学校名，再点搜索")
    var schoolResults by mutableStateOf<List<Api27.School>>(emptyList())
    var schoolSearching by mutableStateOf(false)

    /* 设置页 */
    var cadence by mutableIntStateOf(170)
    var cadenceText by mutableStateOf("")
    var runType by mutableIntStateOf(1)

    /** 会话/配置变更计数（用于触发账号页刷新）。 */
    var version by mutableIntStateOf(0)
}
