# DeskClock lineage-24.0.cn

这是 `android-clock` 基于 LineageOS DeskClock `lineage-24.0` 的中文适配正式版。

## 本版内容

- 闹钟卡片显示用户自定义标签，标签为空时不占用空间。
- 闹钟编辑页底部使用“取消”和“添加”文本按钮，编辑已有闹钟时显示“保存闹钟”。
- 闹钟时间滚轮字号放大，并显示“今天/明天响铃”和距离响铃的天、小时、分钟提示。
- 重复选项改为“法定工作日（含调休）”“法定节假日（非调休）”和“自定义”。
- 自定义重复直接显示周一至周日圆形选择按钮，选中状态清晰可见。
- 重复闹钟响铃后关闭只跳过本次，列表中的闹钟仍保持启用；“稍后提醒”默认推迟 10 分钟。
- 计时器、世界时钟、秒表和标签页左右滑动等中文交互调整均包含在本版中。
- 保留 Launcher3 动态表盘图标支持；图标由启动器绘制，不由应用运行后台更新服务。

## 安装

下载本页的 `DeskClock-lineage-24.0.cn.apk`，执行：

```sh
adb install -r DeskClock-lineage-24.0.cn.apk
```

升级安装会保留闹钟和设置。若系统阻止安装，请允许当前来源安装应用。

## 来源与许可

上游项目：[LineageOS/android_packages_apps_DeskClock](https://github.com/LineageOS/android_packages_apps_DeskClock)

本项目仓库：[ying-zhang/android-clock](https://github.com/ying-zhang/android-clock)

源代码按 Apache License 2.0 发布，版权和许可声明保留在源文件及 `LICENSE` 中。
