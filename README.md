# DeskClock CN

基于 LineageOS DeskClock 的中文适配版本，包名为 `cn.ying.deskclock`。项目保留 LineageOS 上游许可和各文件的 Apache License 2.0 声明。

本仓库是 [LineageOS/android_packages_apps_DeskClock](https://github.com/LineageOS/android_packages_apps_DeskClock) 的 fork，跟踪 `lineage-24.0`。本地适配包含中文闹钟编辑与重复规则、法定工作日和调休、计时器与世界时钟交互，以及中文界面调整。

## 构建

需要 JDK 21 和 Android SDK 37。Debug 和 Release 均可在本地构建；Release 需要提供签名属性文件。可用 `CN_YING_SIGNING_PROPERTIES` 指向属性文件，格式如下：

```properties
storeFile=/absolute/path/to/release.p12
storePassword=由本机安全保存
keyAlias=ying-release
keyPassword=由本机安全保存
```

构建命令：

```sh
./gradlew assembleRelease
```

GitHub Actions 只构建已签名的 Release APK。签名密钥通过仓库 Actions secrets 注入，不存入 Git；运行结果以 `DeskClock-release` artifact 提供。
