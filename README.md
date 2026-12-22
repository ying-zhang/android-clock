# 时钟 / Clock

基于 LineageOS 的国内适配版本，包名 `cn.ying.deskclock`，版本 `lineage-24.0.cn (6)`。保留上游许可证和版权声明。

更新内容、中英文发布说明与验证限制见 [2026-12-23 发布说明](docs/RELEASE-2026-12-23.md)。具体修改及已知问题见 [修复记录](docs/confirmed-fixes-2026-12-22.md)。

## Build / 构建

Requires JDK 21 and Android SDK 37. Configure `sdk.dir` in an ignored `local.properties` file, then run:

```sh
./gradlew assembleDebug
```

Release builds use `.local/signing/release.properties` or `CN_YING_SIGNING_PROPERTIES` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. Relative keystore paths are resolved against that properties file. Private keys are never committed. See `tools/release-signing.gradle`.

Releases: https://github.com/ying-zhang/android-clock/releases

These are independently installable forks. Calendar uses the system CalendarProvider; keep calendar storage when uninstalling the calendar UI. Clock requires notification and exact-alarm access for its intended behavior.
