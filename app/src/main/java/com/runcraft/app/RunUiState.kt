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
    /* 登录页输入（放这里而不是页面内 remember：切 tab 页面销毁重建后仍保留） */
    var loginUser by mutableStateOf("")
    var loginPass by mutableStateOf("")

    /* 学校选择弹层 */
    var schoolDialog by mutableStateOf(false)

    /* 设置页 */
    var mapCacheBusy by mutableStateOf(false)
    var mapCacheMessage by mutableStateOf("")
    var storageRevision by mutableIntStateOf(0)
    var cadence by mutableIntStateOf(170)
    var cadenceText by mutableStateOf("")
    var runType by mutableIntStateOf(1)

    /* 设置页：检查更新 + 流式安装（PackageInstaller 会话边下载边写入） */
    var updateBusy by mutableStateOf(false)       // 正在检查 / 下载安装中
    var updateMsg by mutableStateOf("")           // 状态文字
    var updateTag by mutableStateOf("")           // 最新版本 tag（如 v3.1.2）
    var updateNotes by mutableStateOf("")         // Release 说明（截断）
    var updateHasNew by mutableStateOf(false)     // 发现新版本
    var updateCanInstall by mutableStateOf(false) // Release 里有 app-release.apk 可下载
    var updateProgress by mutableIntStateOf(0)    // 下载/写入安装会话进度 0..100
    var updateStage by mutableStateOf("")         // checking / installing / ""

    /** 会话/配置变更计数（用于触发账号页刷新）。 */
    var version by mutableIntStateOf(0)
}
