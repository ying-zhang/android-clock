# android-clock

这是基于 [LineageOS/android_packages_apps_DeskClock](https://github.com/LineageOS/android_packages_apps_DeskClock) `lineage-24.0` 分支的中文适配版本。仓库保留上游的 Apache License 2.0 许可和源文件版权声明。

应用包名为 `cn.ying.deskclock`，当前发布版本为 **lineage-24.0.cn**。版本号沿用上游分支名，并追加 `.cn` 后缀，便于追溯来源。

## 主要调整

- 中文闹钟编辑页：时间滚轮、标签、重复规则、铃声和振动设置集中在同一页面。
- 重复规则支持法定工作日（含调休）和法定节假日（非调休），也支持自定义星期。
- 重复闹钟响铃后，“关闭”只结束本次响铃；彻底停用需要在闹钟列表关闭开关或删除。
- 支持“稍后提醒”，默认 10 分钟，时长可在设置中修改。
- 计时器使用列表和新增页面，保留最近时长、结束时间、暂停和连续打点功能。
- 世界时钟按大洲整理城市，显示城市、国家或地区、昼夜状态和日期偏差。
- 标签页可以左右滑动切换。
- 保留 Launcher3 支持的动态表盘图标元数据；不支持该元数据的启动器会显示静态图标。

## 构建

需要 JDK 21 和 Android SDK 37：

```sh
CN_YING_SIGNING_PROPERTIES=/path/to/release.properties ./gradlew assembleRelease
```

签名属性文件包含 `storeFile`、`storePassword`、`keyAlias` 和 `keyPassword`。私钥不提交到仓库。GitHub Actions 使用仓库加密 secrets 构建签名 Release APK，并将结果上传为 `DeskClock-release` artifact。

## 上游关系与许可

本项目是 [ying-zhang/android-clock](https://github.com/ying-zhang/android-clock) fork，跟踪上游 [LineageOS/android_packages_apps_DeskClock](https://github.com/LineageOS/android_packages_apps_DeskClock)。上游基线为 `f2a918d77ff90be2c18c4dfed8c09ab1b12781fb`。本项目继续使用 Apache License 2.0；详见仓库中的 `LICENSE` 文件。

## 安装

从 GitHub Releases 下载 `DeskClock-lineage-24.0.cn.apk` 后执行：

```sh
adb install -r DeskClock-lineage-24.0.cn.apk
```

应用使用系统闹钟服务和 CalendarProvider 兼容接口；首次使用时请按系统提示授予通知、闹钟和全屏提醒权限。
