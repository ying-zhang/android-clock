# 时钟与日历：代码审查问题及修复记录（2026-12-21）

## 状态与约束

> 后续更新：已根据 Grok 的第二轮反馈继续修改，见文末“Grok 二次审查后的修复”。前文记录首轮当时的实现和边界；其中草稿恢复、节假日语义、持久缓存和重试的未完成状态已被后续章节取代。两轮代码均未构建或运行 Android 测试。

用户要求：修复上一轮审查的十项问题，记录修改过程，先不构建，供 Grok 二次审查。

本轮仅修改本地工作树。未运行 Gradle、javac、单元测试、APK 签名或设备测试；未安装、提交、推送、打标签或更新 Release，也未触发 Actions。下文“已修改”表示补丁已写入，不表示编译或实机验证通过。

## 复查入口与基线

工作区根目录：`C:/Desktop/RedmiTurbo3/LineageOS-CN`。

| 项目 | GitHub 仓库 | 本轮修复所在本地仓库 | 审查基线 |
| --- | --- | --- | --- |
| 时钟 | ying-zhang/android-clock | `.local/github-work/DeskClock-https` | `46dd9c93b388e892e02280e6677d870b2f2e26c0` |
| 日历 | ying-zhang/android-calendar | `.local/github-work/Calendar-review` | `1ce1fbdbe66464790fe067db3bcddfaf13212809` |

两个仓库所有补丁均未提交。Grok 应以 `git diff HEAD` 和 `git status --short` 检查；只读 GitHub 当前分支或已发布 APK 看不到本轮修复。未跟踪的 `shortcut_config.xml` 和本记录也需要审查。

时钟上游基线为 LineageOS DeskClock `f2a918d77ff90be2c18c4dfed8c09ab1b12781fb`；日历上游基线为 Etar-Group/Etar-Calendar `c756d1e8b74a9f542cb3c4fa6b6115ed76bd4a5d`。

## 问题及修改

以下文件路径均相对所属 GitHub 仓库根目录。

### R01 / P1：日历外部事件链接查询回退为字符串拼接

- 文件：`app/src/main/java/com/android/calendar/GoogleCalendarUriIntentFilter.java`。
- 原行为：把链接解码出的事件 ID 和账户拼入 SQL selection，并传 `null` selectionArgs。此前 `UPSTREAM_REVIEW.md` 声称已包含上游加固，与已发布代码不一致。
- 已修改：恢复上游 `GoogleCalendarEid.parse()`、`GoogleCalendarEid.SELECTION` 和 `eid.selectionArgs()`，让来自 URI 的值通过参数传入查询，沿用上游 LIKE 转义规则。将调试用的 cursor 计数放到空值检查之后。
- 文档：更正 `UPSTREAM_REVIEW.md`，明确已发布版本有回退，修复尚未构建发布。
- 待验证：复用现有 `GoogleCalendarEidTest`，检查引号、通配符、未知缩写域、非法 Base64 和普通事件链接，不编造查询语法或吞掉原有匹配行为。

### R02 / P1：闹钟编辑页的铃声结果返回过晚

- 文件：`src/com/android/deskclock/ringtone/RingtonePickerActivity.java`、`src/com/android/deskclock/DeskClock.java`。
- 原行为：编辑模式停止直接保存铃声，但直到 `onStop()` 才 `setResult()`；主 Activity 的结果处理没有调用 `super`。
- 已修改：在 `finish()` 中先设置结果，再调用 `super.finish()`；移除 `onStop()` 中设置结果的代码；主 Activity 调用 `super.onActivityResult()` 后再处理自己的设置返回。
- 原计时铃声和非编辑模式的自动保存逻辑保留。
- 待验证：新建及修改闹钟选择系统铃声、自定义音频、静音后，分别用返回手势和工具栏返回；确认草稿显示新铃声，保存后实际响铃一致，取消编辑不写入闹钟。

### R03 / P1：小修改取消稍后提醒

- 文件：`src/com/android/deskclock/AlarmClockFragment.java`。
- 原行为：编辑页保存一律 `minorUpdate=false`，删除当前实例并按时间重新排程，可能取消正在等待的稍后提醒。
- 已修改：打开编辑页时复制原始闹钟；保存时仅比较小时、分钟、启用状态、星期/调休重复规则。仅上述调度字段变化才完整重排；只改标签、铃声、振动，或不修改直接保存，使用现有 minor-update 路径更新实例和通知。
- 待验证：重复和一次性闹钟分别进入稍后提醒后修改标签、铃声、振动，确认下次提醒时间、实例 ID 不变；修改时间、重复规则或关闭启用开关时才重新调度。

### R04 / P2：备用源失败阻断优先源

- 文件：`app/src/main/java/org/lineageos/china/ChinaHolidaySync.java`。
- 原行为：进入年度循环之前无条件请求 Apple 和 MIUI，任一故障便退出，连优先博客都不请求。
- 已修改：每年先解析博客，缺失或空数据才惰性请求 Apple，再回退 MIUI。Apple/MIUI 在同一轮中各最多下载一次，异常分别捕获，失败不阻断其他来源或年份。无可用在线数据时保留内置规则。
- 待验证：博客正常且两个备用源不可达时，不访问备用源；博客缺一年且 Apple 超时，仍尝试 MIUI；MIUI 非 JSON 不影响博客已有年份；三个来源均失败保持内置数据。

### R05 / P2：在线更新后缓存与显示不同步

- 文件：`ChinaHolidaySync.java`、`ChinaHolidayData.java`（均在 `app/src/main/java/org/lineageos/china/`）、`app/src/main/java/com/android/calendar/LunarUtils.java`、`AllInOneActivity.java`。
- 原行为：后台逐个移除再写入年度数据；没有清理农历派生文字缓存或刷新当前界面，角标与文字可能分属两个数据版本。
- 已修改：网络线程先收集年度更新，主线程统一发布；`replaceYears()` 使用不可变快照一次切换，避免读到缺少某年数据的中间状态。清除 `LunarUtils` 缓存后通知监听者和小组件。主日历 Activity 只在前台注册监听，暂停时注销；恢复前台也刷新一次。
- 同时将缓存读取/计算和清理方法同步，避免后台读者在清理后重新放入旧派生值。保留 `replaceYear()` 兼容入口及 work/rest distance 辅助 API。
- 待验证：先打开未来年份形成缓存，在线替换后检查月角标、农历文字、标题及小组件同步；在后台完成更新后返回；横竖屏切换无重复监听或 Activity 泄漏。

### R06 / P2：秒表一次暂停可能重复打点

- 文件：`src/com/android/deskclock/stopwatch/StopwatchFragment.java`。
- 原行为：界面先 `doAddLap()`，随后数据层 `pauseStopwatch()` 又补一次打点，可能多出极短一条。
- 已修改：界面层只暂停，数据层继续统一补最终打点，通知栏暂停入口也使用同一行为。现有状态监听器负责刷新列表。
- 待验证：首次暂停、继续后暂停、从通知栏暂停、紧接手动打点后暂停，每次暂停只增加一个最终点；达到最大记录数不越界。

### R07 / P2：最近计时保存了取整后的实际时长

- 文件：`src/com/android/deskclock/timer/TimerSetupDialog.java`。
- 原行为：用户输入 5 分钟，当前为某分 20 秒，实际计时可能是 4 分 40 秒；历史记录把该值保存，重选时又因秒数非零绕过分钟取整。
- 已修改：单独保留 `requestedLength`；实际计时仍按现有设置调整结束时间，但最近记录保存原始输入。
- 待验证：同一 5 分钟快捷项在不同秒数启动，历史均为 5 分钟；显式设置秒数保持原输入并继续跳过取整。
- 数据迁移：本轮不自动修改旧历史值，因为无法区分历史中的秒数是用户输入还是此前取整造成。

### R08 / P2：临近闹钟背景不随时间更新

- 文件：`src/com/android/deskclock/AlarmClockFragment.java`、`src/com/android/deskclock/alarms/dataadapter/CollapsedAlarmViewHolder.java`。
- 原行为：背景只在卡片绑定时计算，持续停留页面不会随一小时/一分钟阈值切换。
- 已修改：前台 fragment 每秒刷新当前闹钟页可见卡片的时间装饰，不重绑开关，不修改数据库或重排闹钟；暂停和销毁视图时撤销回调，恢复时立即刷新。优先使用实际实例时间，以便稍后提醒也按真实触发时间显示。
- 待验证：停留列表跨过 60 分钟和 1 分钟阈值，允许最多约 1 秒刷新误差；暂离返回立即正确；稍后提醒使用新提醒时间；关闭页面无持续后台定时服务。

### R09 / P2：日历桌面快捷方式使用旧包名

- 文件：`app/src/main/res/xml-v25/shortcuts.xml`，新增 `app/src/main/res/values/shortcut_config.xml` 和 `app/src/debug/res/values/shortcut_config.xml`。
- 原行为：长按图标的新建活动仍跳转 `org.lineageos.etar`。
- 已修改：`targetPackage` 使用资源值，正式版为 `cn.ying.etar`，debug 资源覆盖为 `cn.ying.etar.debug`，保留现有 activity alias。
- 待验证：release/debug 同时安装、旧系统日历存在/不存在时，各快捷入口均打开自身的新建活动页；也需在后续资源编译和支持快捷方式的启动器实测。

### R10 / P3：农历和调休开关未控制月角标

- 文件：`app/src/main/java/com/android/calendar/month/MonthWeekEventsView.java`。
- 原行为：绘制节假日颜色及角标后才检查开关，关闭只隐藏农历文本。
- 已修改：一次读取 `showChinaCalendar`，为关闭状态跳过节假日数据、特殊日期着色、休班角标及农历文字；普通周末配色保留。
- 待验证：同一休假日和调休上班日分别切换设置，检查数字、角标与农历一致，重新打开可恢复；日期事件彩条不受影响。

## 修改过程与镜像

1. 对照上一轮十项发现核对两个仓库的调用链和上游基线。
2. 先恢复查询参数绑定，修复结果返回、调度字段比较、暂停打点和历史时长。
3. 改同步为来源独立回退，并为年度数据发布、缓存和 UI 增加统一更新链。
4. 加入可见闹钟卡片刷新、快捷包名资源和月视图开关保护。
5. 将相同源文件同步到 `apps/DeskClock/`、`apps/Etar/` 和 `open-source/Etar-Calendar/` 的已有镜像。未同步 build.gradle、签名材料、构建目录或其他未审查文件。
6. 本地旧版 `apps/Etar/` 的年度数据类缺少在线替换 API，本次同步为审查仓库的修复实现，同时保留 work/rest distance 重载，避免现有调用失效。
7. 调整工作区 `tools/generate_holidays.py`：对已存在的数据类只替换静态例外表和覆盖年份，不再覆盖各应用运行时 API，防止后续生成数据把本次同步接口抹掉。本轮未执行生成器。该工具仍只更新 `apps/`；独立 GitHub 副本的数据更新继续需要显式同步。
8. 修正文档中错误的上游加固状态，准备本记录和源代码 diff 供独立复查。

## 静态检查与边界

本轮检查只包含 `git diff --check`、修改 XML 的标准库解析、Python 生成器语法解析，以及逐项对照修改文件和调用链。没有编译、没有执行测试，也没有验证 APK 运行行为；所有待验证场景仍需 Grok 审查后另行构建和实机确认。

未在本轮十项补丁中扩展：

- 闹钟编辑草稿在 Activity 重建时的保存恢复仍需后续处理，前一轮作为额外建议而非十项正式发现。
- “法定节假日（非调休）”目前按非工作日实现，包含普通周末；前一轮过程曾指出此语义差异，但最终十项清单没有包含它。需要确认产品语义后调整，尤其不能简单改为查不到日期就抛异常。
- 在线同步当前仍是每进程一次，无持久在线缓存/定期重试；备用源的年度完整性验证也仍有限。本次修复来源故障隔离，不宣称解决上述扩展问题。
- 新版本号、构建和发布由后续流程处理，本轮不改版本。

## 提供给 Grok 的命令

在工作区根目录执行，只读检查：

```bash
git -C .local/github-work/DeskClock-https status --short
git -C .local/github-work/DeskClock-https diff HEAD -- src/
git -C .local/github-work/Calendar-review status --short
git -C .local/github-work/Calendar-review diff HEAD -- app/src/ UPSTREAM_REVIEW.md
```

请另读两个仓库中的 `docs/code-review-fixes-2026-12-21.md` 和未跟踪的两个 `shortcut_config.xml`。重点审查 Activity 结果生命周期、minor-update 的实例保留、暂停计数、监听注册注销、主线程发布顺序与快捷资源解析。独立复查前不要构建、提交或推送。


## Grok 二次审查后的修复

本节对应用户提供的四个直接使用问题和三个仍未修好的问题。审查范围及上游基线不变；修复继续叠加在本地未提交工作树中，不修改版本、不构建、不安装、不发布。

### G01：法定节假日误包含普通周末

- `ChinaHolidayData.distance(..., workday=false)` 现在只匹配年度例外表中 `dayOff=true` 的日期，不再以 `!isWorkday()` 作为判断。
- 普通周六/周日不匹配；明确处于公布放假区间内的周末仍匹配；调休上班日不匹配。文案保留用户指定的“法定节假日（非调休）”。
- 一次搜索使用同一份不可变快照，避免后台发布时先读到旧年份范围、再读到新日期值。
- 文件：两应用各自的 `org/lineageos/china/ChinaHolidayData.java`。

### G02：时钟无法获得新年份或调整后的数据

- 时钟补充 `INTERNET` 权限，并采用与日历相同的 `ChinaHolidaySync` 代码、来源优先顺序和持久化 schema。两应用独立请求博客 → Apple → MIUI，不依赖对方运行，也不新增跨应用导出的数据 Provider。
- 两应用缓存到各自的 device-protected SharedPreferences `china_holidays_v1/years`，启动时先恢复缓存；在线下载在线程执行，持久化成功后才发布内存快照。离线/失败保留已有年度数据，不抹掉内置或缓存记录。
- 新增 `ChinaHolidayJobService`：联网条件的 12 小时周期任务，持久任务需 `RECEIVE_BOOT_COMPLETED`。前台恢复也检查是否应刷新；最近成功 12 小时、最近失败尝试 30 分钟内不重复请求。周期任务受 Android 调度及省电策略约束，不能保证精确时刻更新。
- 日历的 JobService 不声明 direct-boot，避免其 Application 在解锁前访问原有 credential-protected 设置。时钟保留 direct-boot 支持及可在解锁前使用的缓存。
- 年度覆盖 `covers()` 现在包含网络快照中的年份。调度搜索遇到未知年份返回无匹配，`Alarm.getNextAlarmTime()` / `createInstanceAfter()` 对两种法定重复模式返回 `null`；卡片和编辑页显示“等待节假日数据，尚未安排响铃”。保持闹钟启用，数据到达后再安排，**不默默退回普通周一到周五，也不抛无日期异常**。
- 检查并补齐所有 `getNextAlarmTime` / `createInstanceAfter` 调用点，包括新建/修改、API、备份恢复、数据库迁移、重复排程、时间变化和卡片显示的空值处理。修复 `fixAlarmInstances` 对原本可能为空的 previous time 的判断。
- 时钟 `AlarmStateManager.refreshHolidayAlarms()` 重新计算已启用的法定模式闹钟，只调整待响实例；保留响铃、稍后提醒、已跳过实例，避免恢复被用户跳过的本次。若进程恰为投递已到点的实例而启动，则交由正常 receiver 完成，不在 startup 删掉该实例。
- 编辑增删改操作改用现有 `AsyncHandler` 队列，与同步重排及 receiver 同序，减少数据库实例互相覆盖。Job 完成回调等待时钟排程完成，避免先结束任务、再被系统终止导致缓存已更新而调度未完成。
- 明确边界：两应用独立缓存，可能短时不同步，不宣称原子跨应用共享。年度有效性检查是启发式（至少 15 个例外日且有 1/5/10 月放假记录），可拒绝明显残缺年度，不能证明来源权威或全年准确。保留后续审查重点。
- 相关文件：`ChinaHolidaySync.java`、新增 `ChinaHolidayJobService.java`、两个 Manifest / Application；时钟 `AlarmStateManager`、`AlarmUpdateHandler`、`Alarm`、`AlarmInitReceiver`、各调用点；英文和简体中文 `china.xml` 新增等待提示。

### G03：编辑草稿在旋转和进程重建时丢失

- 保留当前 AlertDialog 布局，但增加明确的状态保存恢复，不依赖窗口自身保活。
- `onSaveInstanceState` 先捕获滚轮及标签输入，把原始闹钟、草稿（Alarm Parcelable）、新建标志、自定义星期展开状态写入 Bundle；`onCreate` 恢复对象，`onResume` 重新构造编辑界面。
- `onDestroyView` 保存内存草稿，移除 dismiss 清理监听后关闭旧窗口和重复选项窗口，清空旧 View 引用；用户主动取消/保存仍正常清理草稿。
- 由于草稿在 `onCreate` 恢复，铃声 Activity 的结果即使在视图重建前返回也能写入草稿；新建草稿仍仅在点击添加时才入库。
- 待实测：旋转、开发者选项“不保留活动”、在铃声选择页时系统回收主界面、返回取消和添加各场景。系统未给状态保存机会的强制停止不在恢复承诺内。
- 文件：`src/com/android/deskclock/AlarmClockFragment.java`。

### G04：城市折叠显示与标题数量不一致、火奴鲁鲁分洲错误

- 新列表默认折叠；每洲保留排序靠前的最多 5 个城市，再保留该洲已选城市，保持原相对位置，因此允许超过 5 个。展开时显示全部。
- `hidden` 按完整城市数减实际折叠可见数计算，与“展开其余 N 项”一致；不再折叠到 0 项。
- `Pacific/Honolulu` / `US/Hawaii` 明确归北美洲，其他 Pacific 分组行为保留。
- 更新旧版基于“平铺 340 行”的城市 UI 测试，改为验证分组、折叠展开、已选城市保留及搜索。
- 文件：`worldclock/CitySelectionActivity.java`、`Continent.java` 及对应测试。

### G05：稍后提醒卡片仍绑定到原定时间

- 修复点在 `ClockProvider` 的关联实例子查询，而不只是在 ViewHolder 使用实例时间。
- 排序优先级：响铃/稍后提醒 → 待响实例 → 已错过/结束/跳过等历史实例；同优先级按年月日时分及 ID 排序。
- 已有卡片装饰更新读取该实际实例，保证稍后提醒进入一小时/一分钟阈值时使用其真实触发时间。
- 用 Python SQLite 执行从修改后的 Java 字符串提取出来的实际 ORDER BY：存在 snooze + silent + missed 时选中 snooze；移除 snooze 后选中未来 silent 而非历史 missed。该检查通过，不等同于 Android ContentProvider 或实机验证。

### G06：无改动保存仍写入实例并修剪原标签

- 保存时不再 `trim()` 标签，保留用户原始首尾空格；原始 null 标签在界面空字符串时保持 null，避免无操作转成空字符串。
- 分别比较调度字段和详情字段（标签、铃声、振动、渐增音量）。只有存在实际变化才调用更新；无改动保存仅关闭界面。
- 非调度修改继续使用保留实例的 minor-update；调度字段变化才完整重排。
- 文件：`AlarmClockFragment.java`。

### G07：日历更新通知不保证月格和日/周标题重画

- `MonthByWeekFragment.eventsChanged()` 主动 notify adapter 并 invalidate list rows，不依赖事件 Cursor 内容发生变化。
- `DayFragment.eventsChanged()` 对 current/next DayView 都 invalidate，标题绘制时重新读取已清理的农历缓存；current view 仍正常重新查询事件。
- 主 Activity 的节假日回调还以 controller 当前时间刷新 toolbar title，同时刷新 secondary title/menu；不改变用户当前选中日期和视图。
- 待实测：事件数据完全不变，仅替换同日假期记录，月角标、农历名称、日/周头部和小组件无需切换日期即更新。

## 第二轮验证记录

已执行（不编译）：

- 两仓库 `git diff --check` 通过。
- 对所有修改及新增 Java 使用 Tree-sitter Java 语法解析；对修改 XML 用标准库解析；生成器 `ast.parse` 语法检查。语法解析不进行 Java 类型检查和 Android 资源链接。
- Python 读取实际 Java 静态日期表，解释实际调度 if 条件的 AST，验证普通周末不匹配法定节假日、公布放假日匹配、调休日只匹配工作日；通过。
- Python SQLite 执行实际提取的实例排序 SQL，验证稍后提醒和未来待响实例优先级；通过。
- 新增两应用的 `ChinaHolidayDataTest`，覆盖普通周末、元旦、调休、未知年份和数据替换；更新城市列表测试。**Java/JUnit/Android 测试代码只完成语法检查，未编译、未执行。**
- 镜像同步及字节一致性检查随本节更新完成。

未执行：Gradle、javac、Android lint、APK 构建/签名、JUnit/仪器测试、设备安装或 UI 操作、提交、推送、Actions 或 Release 更新。

## Grok 后续复查重点

请同时检查 tracked diff 和 untracked 新文件。优先审查：

1. 未知年度的 `null` 是否在所有调度/显示入口处理完整，等待模式在数据到达、重启、时间变化后是否恢复安排。
2. 在线更新是否保留 snooze/fired/predismissed 实例，启动时到点投递是否会被重排干扰，编辑和 receiver 队列是否仍存在未覆盖竞态。
3. JobService 的完成/停止、持久缓存失败、来源年度残缺及年度跨界；两应用独立刷新不是跨进程原子共享。
4. 普通 AlertDialog 的 Bundle 恢复是否覆盖在铃声页旋转/回收、恢复的回调顺序和旧窗口注销。
5. 月格、日/周绘制、工具栏、小组件各自更新路径，确保无需事件数据库变化。

本轮新增的同步、JobService、测试源码仍是未跟踪文件；只看 `git diff` 会漏掉。`git status --short` 必不可少。


## DeepSeek 第三轮反馈后的修复与构建（2026-12-21）

本节取代前文“先不构建”的当前状态；前文仍保留为历史记录。用户已授权本轮修复、构建及测试，未要求提交、推送、安装或创建 Release。

### D01：编译阻断

DeepSeek 的实际 javac 报错确认 `AlarmUpdateHandler` 跨类访问 private 方法。此前只有语法解析的检查漏掉此问题，不能宣称当时源码可编译。现将 `updateNextAlarm()` 改为包内可见，不扩大成 public；本轮主代码编译已通过。

### D02 / D03：年度校验、替换和缓存

- 新增 `ChinaHolidayPolicy`，共用的纯 Java 校验逻辑可通过 JUnit 验证。年度例外需 15–80 条，放假日 15–60 条、调休日不超过 20 条，并覆盖元旦／五月／十月放假。没有调休日的非明确完整响应被拒绝；个人 JSON 明确声明 `complete=true` 时允许未来无调休的制度安排。这仍是启发式，不是权威证明。
- 替换必须保留内存已知年度例外的日期类型，缺失或相反类型拒绝，不用合并掩盖残缺。此保守策略不能自动处理官方撤销／移动已有日期，届时须人工核对并更新内置规则；新增年度或新日期仍可自动获取。
- 缓存升级为同一 device-protected preferences 中的 `annualV2`。每年保存来源、抓取时间、完整声明和当时内置规则的精确规范化文本；这是内容比对，不依赖 APK 版本。新 APK 内置年度内容有变化时拒绝旧缓存。无元数据的旧 `years` 缓存不导入，保留内置规则并联网，成功后删除旧键。
- 缓存保留当前年前五年到未来一年；年龄本身不抹掉仍匹配内置版本的离线数据，避免把唯一可用的新年份丢掉。`lastSuccess` 原先确实存在，但只有全局时间，不能解决年度版本覆盖问题。

### D04：对话框 ownership

关闭旧 editor 前清除旧 dismiss 监听并清理旧字段；新监听仅在回调对象等于当前 dialog 时清理。旧窗口的延迟消息不会清掉新草稿。草稿 Bundle 恢复保持不变；未运行旋转／进程重建 UI 测试。

### D05：退避及请求预算

`lastAttempt` 先在后台线程持久化，再开始网络 IO；进程重启仍遵守 30 分钟失败退避。单轮最多 8 次请求，约 40 秒单调时钟预算，连接和读取各最多 5 秒；读取过程中检查期限，禁用隐式跳转。DNS、操作系统调度不保证严格实时 deadline，不能承诺所有环境绝不超时。按当前年、未来年、上一年的顺序请求。

### D06：状态并发

采用同一个 `AlarmStateManager.class` 可重入 monitor，覆盖编辑增删改完整事务、同步重排、receiver 的完整处理和既有 UI/Service 状态方法，而不是声称所有入口都迁移到 AsyncHandler。UI/Service 的稍后提醒、关闭、替换响铃操作在 monitor 内按 ID 重新读取实例，且只处理仍处于 FIRED 的实例；旧 Activity/Service 对象不能恢复被删掉或已经处理的实例。

这在单进程中提供互斥，数据库不是全系统原子事务；也不宣称已经通过真实并发／锁屏／重启实测。原有同步 UI 入口保持同步，因此后台批量重排时可能短暂等待 monitor，不在锁内下载网络数据。

### D07 / D08 / D09：标签、装饰和数据类

标签在 editor 原始对象／草稿中统一 null→空串；写库和建实例边界同样归一化，保持用户空格。详情保存还补齐渐增音量到实例的复制。标签显示及通知使用空安全判断。

View 本来就会跳过相同背景资源 ID；本轮仅增加 holder 档位缓存，减少不必要的调用，不宣称解决严重 drawable 泄漏。每秒仅检查可见闹钟卡片的策略保留。

不可变快照同时保存 map 和覆盖年份集合，原子发布；查 coverage 不再每次遍历，调度不再重复构造集合。移除未使用的 supportedYearsLabel，并同步更新生成器和旧主机测试的过时预期。生成器在临时目录从空文件生成、再次生成均与生产源码逐字节一致。

### 文档、镜像及测试入口

更新根 README 的版本和未知年度行为、后台同步说明；历史 UI 日志加已被取代说明，不伪造旧版本验证。在线来源文档明确博客配置和此次 HTTP 403 的访问限制。日历 fork 链接改为 android-calendar。

补齐 apps/Etar 缺失的 GoogleCalendarEidTest。时钟旧 JVM test sourceSet 错把依赖设备及已删除 timer UI 的 tests/src 编入主机测试，产生 22 个编译错误；现将纯 Java 测试放在 tests/unit/java，JVM sourceSet 只编译这里，旧设备测试保留而非伪称通过。修复后的时钟运行时主代码已编译通过。

### 已完成测试

- 主机真实生产 Weekdays、节假日和农历代码：2736 个断言通过。
- Python：10 项测试通过，其中日期推算还验证 54 个断言。
- 时钟 JUnit：ChinaHolidayDataTest 4/4，ChinaHolidayPolicyTest 4/4。
- 日历 JUnit：上述两类 8/8，GoogleCalendarEidTest 12/12，共 20/20。
- 新 policy 用例覆盖缺少调休、显式完整的无调休年度、缺失／改变已知日期、年度边界、缓存内置内容改变、抓取时间及离线保留。
- 初次复用共享 Gradle daemon 的日历测试进程退出；改用 --no-daemon 后通过。release 构建初次并行时遇到本机提交内存不足和 JVM 退出，后改为单任务与较低 heap，最终结果在下一节记录，不把重试过程掩盖成首次成功。

未执行：设备安装、旋转与回收、锁屏响铃、稍后提醒、后台任务和快捷方式的实机操作。未提交或推送，未创建 GitHub Release。


### 最终构建与 lint 结果

- 两应用 `assembleRelease` 和 `lintVitalRelease` 均成功；时钟已完成 R8。只生成本轮 release APK，未构建 debug APK（debug 仅用于 JVM 测试任务）。
- 签名校验通过，两 APK 使用既有 Ying Apps RSA-3072 release 证书，证书 SHA256 为 `d6f7bd1dbba5e377a122a39d265ede6bcbdd77a649cdddbf31469d51cf9db2ef`。
- 产物：`dist/review-2026-12-21/DeskClock-CN-release.apk`（`cn.ying.deskclock`, `lineage-24.0.cn`, code 6）和 `Etar-CN-release.apk`（`cn.ying.etar`, `1.0.59.cn`, code 74）。保持用户指定的版本规则，未创建新线上 Release。该目录另有 APK SHA256、签名报告、JUnit XML、构建日志及 lint 报告。
- 完整 lint 首次报告生成内部 IndexOutOfBounds；使用本地临时 init script 只输出 XML 后可获得报告，不修改项目 lint 检查或屏蔽规则。
- **完整 lint 未通过质量门槛**：时钟 49 error / 1229 warning（任务失败）；日历 251 error / 864 warning（工程原有 `abortOnError=false` 导致任务退出 0，不代表 lint 零错误）。不能以 release 构建成功或 task 退出码替代检查内容。
- 时钟 48 个 error 位置的源码行在修改前 HEAD 中已经存在，另 1 项为本机 ignored local.properties 路径转义。此对照不是对问题正确性或可忽略性的证明。完整错误分类和日历逐项对照见产物目录 `lint-summary.json`。这些遗留的 API 兼容性、权限、资源及多语言等项目未在本轮扩大修复，需后续专项处理。
- 所有本轮要求的修复已落实，测试通过不代表已完成设备验证。未安装到当前 ADB 手机，未打断前台应用；未运行旧 UI instrumentation 测试。


## DeepSeek 第四轮复查：剩余风险修复

### 并发入口补齐

- 语音稍后提醒按 ID 重读；语音关闭先拿同一锁并按 ID 重读。已删除实例不再执行关闭／稍后状态转移。
- 语音设闹钟的查找、启用／新建、删除实例和创建下次实例纳入同一 monitor；`setupInstance()` 的写入和注册也纳入。
- 恢复闹钟整段删除旧实例并重建排程纳入同一 monitor；`ACTION_UPDATE_ALARM_STATUS` 接收器在同一 monitor 内查找、修改实例。
- `AlarmStateManager` 仍以 class monitor 串行多个已有同步入口；这不是跨进程数据库事务或压力测试证明。恢复路径执行期间 monitor 持有时间较长，是仍需实机评估的限制。

### 缓存与显示细节

- 启动刷新只有在本年及下一年的缓存记录均存在、时间戳和对应内置规则匹配时才受 12 小时成功间隔约束。新 APK 改了内置规则或只同步部分年度时，缺失／过期记录触发重新联网；已有 30 分钟失败退避仍适用。
- `Alarm.getLabelOrDefault()` 和 `AlarmUtils` 也改用空安全标签判断。
- 收到数据更新时通知列表 adapter 重新绑定，卡片文案不再只依赖实例集合变化。

### 第四轮验证

时钟 `compileReleaseJavaWithJavac` 与 `testDebugUnitTest` 通过，指定 JUnit 8/8；时钟在接收器锁保护修改后再次执行 `compileReleaseJavaWithJavac`、指定 `testDebugUnitTest`、`assembleRelease` 和 `lintVitalRelease`，均通过，仍使用同一已校验证书。请使用归档目录中的最终时钟 APK。签名证书指纹不变。

日历完整 `:app:testDebugUnitTest` 已执行并失败；总测试中只报告本轮指定的 20 项全部通过，其余上游 JVM 测试因 Android framework stub/not mocked 失败（例如 `TextUtils`、`Time`、`Log`、`MatrixCursor`、`AndroidTestCase`）。这符合 DeepSeek 提示，不能称完整 JVM 测试通过。日历生产代码本轮未改，第三轮 release APK 与 JUnit 结果仍有效。

在线同步 JSON/ICS/Apple/MIUI 解析、偏好缓存、退避和 JobService 生命周期仍没有自动化测试，本轮未新增这些覆盖。并发尚未在真机、备份恢复或 API 语音交互中实测。完整 lint error 也未因此减少，相关报告仍在产物目录。

完整日历 JVM 本次报告 271 tests、223 failures：其中 20 项目标测试通过，另有 28 项不失败；失败均在 Android framework stub/not mocked 的上游测试组。


## 2026-12-22 再审查与验证

复查发现 Blog JSON 端点可达但返回 `complete=false` 或缺字段时，原实现直接返回 null，不再尝试同一个人服务的 ICS。现将这些响应视为不完整输入并进入 ICS 回退。ICS / Apple 纯解析入口改为包可见，新增三个 JUnit 回归：跨年事件按目标年裁剪、DTEND 排他、非法／超长区间被拒绝；Apple 只导入显式官方放假类型。

时钟最新指定 JVM 测试 11/11 通过（data 4、policy 4、parser 3）；最新主代码编译、`assembleRelease`、`lintVitalRelease` 通过。日历指定测试 23/23（data 4、policy 4、parser 3、Google event 12）和 `assembleRelease`、`lintVitalRelease` 通过。两份 APK 已用现有 release 证书校验并覆盖产物归档。

重跑完整 Etar JVM 任务仍有 223 项 framework-stub 失败；不能把新增指定测试通过表述为上游全量单测通过。完整 lint 报告的既有 error 未作专项清理。JSON 在线解析、MIUI JSON、缓存文件损坏／读写、退避计时、JobService 生命周期和真实并发仍缺测试；当前新增 parser tests 不涵盖这些路径。真机验证、安装、提交、推送和发布均未进行。
