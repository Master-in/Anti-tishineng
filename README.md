# 你跑不过我（Anti-tishineng）

体适能（`com.bxkj.student`）的第三方开源跑步客户端，用来自动跑步的。

## 使用教程

### 1. 获取高德 Key

打开 [高德开放平台控制台 → 应用管理 → 我的应用 → 创建新应用 → 添加 Key](https://console.amap.com/dev/key/app)：

- 服务平台选择 **Android 平台**
- 包名填：`com.anti.tishineng`
- 安全码 SHA1 填：`A9:AD:5D:AA:79:B3:A3:09:A8:CB:CE:CA:20:35:62:BE:C7:A3:6E:2E`

创建后复制生成的 Key，打开 App 的「设置」页，填入「高德 Key」并点「保存 Key」。

### 2. 登录

切到「账号」页，选择学校（可搜索学校名），输入学号 / 账号和密码，点击「登录」。

登录成功后页面会显示学校、账号信息与服务器记录的有效距离、有效次数、有效时间。

### 3. 确认路线和速度，开始跑步

回到「跑步」页：

- 在地图上选好路线（点击地图选节点；路线至少 2 个节点）
- 拖动「速率」滑块调节速度（m/s）
- 确认路线和速度后点「开始」

开始后 App 会沿节点直线自动运动，到最后一个节点自动结束并提交；运行中可看实时时长、距离、步数进度与三行进度条（时间 / 步数 / 公里）。

## 主要功能

- 体适能 `app/addExerciseRecord` 上传协议逐字段对齐（29 字段 + `environment` 等）
- 自动沿路线跑步，到终点自动结束提交
- 今日跑步里程进度、每日达标弹窗、登录态（cookie/token）有效性检测与重新登录
- 运行中实时显示：时间 / 步数 / 公里 三行进度条

## 构建

```bash
gradlew assembleRelease
```

release 版本由 GitHub Actions（`.github/workflows/release.yml`）用 release keystore 签名构建，产物为 `app-release.apk` 并发布到 [Releases](../../releases)。

> `libtsnsecret.so` 内嵌的签名校验 MD5 已改为 release 证书（`BB:14:AF:0B:DA:6E:DD:2F:45:A6:21:0E:13:2D:CC:F3`），只有 release key 签名的 APK 才能通过 native 校验。

## License

[MIT + NO CLAUDE License (MITNC-1.0)](LICENSE) — 官方许可文本来自 [the-shop/mitnc](https://github.com/the-shop/mitnc)（`versions/MITNC-1.0/LICENSE`）。
