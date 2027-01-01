# 你跑不过我（Anti-tishineng）

体适能（com.bxkj.student）的第三方开源跑步客户端，包名 `com.anti.tishineng`。

- 基于对体适能 2.0.16 / 2.0.26 协议的逆向分析实现
- 上传协议与官方 `app/addExerciseRecord`（commitV3_2）逐字段对齐
- 内置今日里程进度、每日达标弹窗、登录态检测、三行实时进度条

## 构建

```bash
gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`（需自备高德 Key 与账号）。

## 声明

本项目仅供学习交流使用，请勿用于任何商业用途。使用本项目产生的一切后果由使用者自行承担。

## License

[MITNC License 1.0](LICENSE)（MIT + Non-Commercial）

## Release 构建（GitHub Actions）

`.github/workflows/release.yml` 在推送 `v*` tag 或手动触发时，用 release keystore 签名执行 `assembleRelease`，产出 `app-release.apk` 并发布到 GitHub Releases。

所需 Secrets：

- `RELEASE_KEYSTORE_BASE64`：`keystore/release.keystore` 的 base64
- `RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`：签名口令

> 注意：`libtsnsecret.so` 内嵌的签名校验 MD5 已改为 release 证书（`BB:14:AF:0B:DA:6E:DD:2F:45:A6:21:0E:13:2D:CC:F3`），只有 release key 签名的 APK 才能通过 native 校验。
