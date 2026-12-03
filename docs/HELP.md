# 多点连点器 v1.0.0 帮助与维护文档

## 维护规则

每次新增功能、修改操作流程、增加权限、调整状态机或改变用户可见提示时，必须同时更新：

1. 应用内帮助：`app/src/main/res/values/strings.xml` 中的 `help_body`。
2. 本文件的功能说明、操作链路和模块文件表。
3. 相关需求、开发计划、README 和自动化测试。

如果功能只在内部重构且不改变用户行为，可只更新模块文件表。

## 用户帮助

### 这个应用能做什么

应用会在用户指定的位置自动重复单击，适合需要反复点同一处的普通操作。首版只支持单击，不支持滑动、长按、录制回放、随机偏移或自动定时启动。

### 完整操作链路

1. 从右上角 `?` 打开帮助；首次安装启动时帮助会自动显示一次。
2. 点击“新建脚本”。
3. 打开要点击的目标应用，在悬浮条点击“绑定当前应用”。
4. 在目标画面上添加、拖动准心，并设置准心的点击方式和间隔。
5. 点击“保存”，回到脚本列表。
6. 在列表点击“启动”，应用自动打开脚本绑定的目标应用并显示待启动悬浮条。
7. 点击“开始连点”，等待 3 秒倒计时结束。
8. 按下“暂停”即停止派发新点击。展开后可点击“继续连点”恢复，点击 `×` 结束并清理会话。

### 功能说明

创建与管理脚本

1. 新建、编辑、复制、重命名、删除和导出脚本。
2. 通过 JSON 文件导入脚本，非法文件不会覆盖已有数据。
3. 每个脚本绑定一个目标应用，保存目标应用、屏幕尺寸、方向和准心坐标。

设置准心

1. 每个脚本支持 1 至 10 个准心。
2. 蓝色准心按编号循环点击，共享循环间隔。
3. 橙色常驻准心各自计时，可使用独立间隔。
4. 准心可设为小、中、大三档；准心之间至少保留 8dp 空隙。

运行与停止

1. 运行中可暂停、继续或退出；停止后不会派发新的点击。
2. 按住或拖动悬浮条时暂缓点击，松手后继续。折叠后也能直接暂停。悬浮条盖住准心时会自动暂停，移开后可手动继续。
3. 独立悬浮窗模式的通知可停止、继续或退出会话。
4. 从最近任务划掉本应用、关闭无障碍服务或收回悬浮窗权限时，会话结束并清理资源和通知。

中断保护

1. 目标应用离开前台、锁屏、熄屏、来电、系统全屏窗口或进入分屏时，会停止点击。
2. 运行中旋转屏幕会暂停；用户点击“继续连点”后，按屏幕旋转方向换算准心位置。
3. 倒计时中旋转会取消倒计时并回到待启动状态。
4. 若旋转后目标应用布局变化较大，应结束会话并重新编辑准心。

### 权限说明

| 权限 | 用途 | 用户需要知道的事 |
|---|---|---|
| 无障碍服务 | 识别当前应用、检查可操作的窗口并注入单击手势 | 应用不能自行永久开启。部分手机在重启、更新或清理后台后会关闭，需要重新开启 |
| 显示在其他应用上层 | 独立悬浮窗模式下显示控制条和准心 | 银行、设置、视频等受保护页面可能主动隐藏普通悬浮窗 |
| 通知 | 独立悬浮窗模式下提供停止、继续和退出入口 | Android 13 及以上建议允许；拒绝后悬浮条仍可用，但通知入口不可见 |

### 常见问题

Q：设置了 100 毫秒，为什么实际不是严格 100 毫秒？

A：系统调度、无障碍点击和手机性能都会产生延迟，10–60000 毫秒是目标间隔，实际频率会有偏差。每次点击结束后会留出至少 50 毫秒，方便随时操作悬浮条。

Q：为什么悬浮条会突然消失？

A：通常是系统关闭了无障碍服务、收回了悬浮窗权限或清理了应用进程。重新开启对应权限后重新启动脚本即可；应用不会在进程结束后自动恢复点击。

Q：为什么有些页面看不到准心或无法点击？

A：部分安全、银行、系统设置和应用商店页面会阻止普通悬浮窗或手势注入。应用无法绕过这些系统保护。

Q：为什么准心靠近屏幕顶部时会有提示？

A：通知横幅、状态栏或系统按钮可能挡住点击。建议把准心移到更安全的位置，并开启免打扰、关闭通知横幅；应用不会自动修改免打扰设置。

Q：分屏时为什么不能继续？

A：分屏会改变目标应用实际窗口大小和布局，坐标无法可靠使用。首版只允许全屏运行，切回全屏后才能继续。

## 模块与文件

### 应用入口与配置

| 文件 | 功能 |
|---|---|
| `app/src/main/java/com/clicktool/app/MainActivity.java` | 主界面、脚本列表、权限引导、帮助、导入导出、启动脚本和目标应用 |
| `app/src/main/java/com/clicktool/app/AppPreferences.java` | 悬浮层模式、通知请求记录、首次帮助显示记录 |
| `app/src/main/java/com/clicktool/app/PermissionUtils.java` | 无障碍、悬浮窗和通知权限检查 |
| `app/src/main/java/com/clicktool/app/OverlayMode.java` | 无障碍悬浮层与独立悬浮窗模式枚举 |
| `app/src/main/AndroidManifest.xml` | Activity、两类服务、权限和前台服务声明 |
| `app/build.gradle.kts` | SDK、Java 版本、应用版本和测试依赖 |

### 脚本数据

| 文件 | 功能 |
|---|---|
| `ClickPoint.java` | 单个准心的坐标、顺序、循环/常驻方式和间隔 |
| `ClickPointMode.java` | 循环与常驻点击类型 |
| `ClickScript.java` | 脚本模型、目标应用、参考屏幕、旋转方向、校验和 JSON 映射 |
| `ClickTimeline.java` | 循环点与常驻点的单线程串行调度 |
| `CoordinateMapper.java` | 普通缩放与 90°/180°/270° 屏幕旋转换算 |
| `MarkerSize.java` | 准心大小及直径 |
| `PointPlacement.java` | 新准心自动放置和 8dp 防重叠距离 |
| `ScriptJsonCodec.java` | 导入导出格式、文件限制、迁移和导入冲突处理 |
| `ScriptStore.java` | 本机脚本存储、初始化和 CRUD |
| `AppInfoResolver.java` | 目标应用名称和图标解析 |
| `TargetDisplayFormatter.java` | 同名应用显示包名消歧 |

上述文件位于 `app/src/main/java/com/clicktool/app/`。

### 悬浮层

| 文件 | 功能 |
|---|---|
| `overlay/FloatingOverlay.java` | 控制条布局、折叠后的暂停按钮、拖动、位置保存和触摸状态 |
| `overlay/MarkerOverlay.java` | 可编辑准心窗口、编号、大小、颜色和拖动 |
| `overlay/OverlayGeometry.java` | 屏幕尺寸、方向、显示旋转、风险区域和全屏窗口判断 |
| `overlay/PointSettingsDialog.java` | 循环/常驻类型及间隔设置弹窗 |
| `session/ClickSessionController.java` | 编辑、倒计时、运行、暂停、旋转、锁屏、失焦、分屏和清理状态机 |
| `session/TapDispatchGate.java` | 串行派发、手势结束后的触摸窗口和悬浮条按住时的派发避让 |

### 服务与系统事件

| 文件 | 功能 |
|---|---|
| `service/ClickAccessibilityService.java` | 依据活动窗口和应用焦点识别前台、检查窗口、注入手势并处理屏幕关闭和服务生命周期 |
| `service/OverlayService.java` | 独立悬浮窗前台服务、通知停止/继续/退出和最近任务清理 |

### 界面资源

| 文件或类别 | 功能 |
|---|---|
| `res/layout/activity_main.xml` | 主界面、右上角帮助按钮、脚本列表和权限设置区 |
| `res/layout/item_script.xml` | 单个脚本卡片 |
| `res/layout/overlay_control.xml` | 控制条、工具按钮、主/次操作和折叠图标 |
| `res/layout/overlay_marker.xml` | 单个准心视觉 |
| `res/values/strings.xml` | 全部用户文案、QA 帮助和运行状态提示 |
| `res/values/arrays.xml` | 脚本菜单动作 |
| `res/values/colors.xml`、`themes.xml` | 颜色和主题 |
| `res/drawable/bg_*.xml` | 页面、按钮、卡片、悬浮条和准心背景 |
| `res/drawable/ic_*.xml` | 应用、准心、拖动、通知图标 |
| `res/xml/accessibility_service_config.xml` | 无障碍事件、窗口读取和手势能力声明 |
| `res/xml-v31/accessibility_service_config.xml` | Android 12 及以上的无障碍声明 |
| `res/xml/data_extraction_rules.xml` | 禁止脚本随备份迁移 |

### 测试

| 文件 | 覆盖范围 |
|---|---|
| `ClickScriptTest.java` | 脚本模型、JSON、模式、大小和重叠 |
| `ClickTimelineTest.java` | 调度顺序、独立间隔和迟到不补点 |
| `session/TapDispatchGateTest.java` | 触摸窗口、按住避让、单手势派发和过期回调 |
| `CoordinateMapperTest.java` | 缩放、旋转和边界 |
| `OverlayGeometryTest.java` | 全屏窗口识别 |
| `PointPlacementTest.java` | 自动放置和间距 |
| `ScriptJsonCodecTest.java` | 编解码、数量限制和导入冲突 |
| `TargetDisplayFormatterTest.java` | 同名应用消歧 |

测试位于 `app/src/test/java/com/clicktool/app/`。

## 已知限制

- 点击精度受设备、系统版本和目标应用性能影响，不承诺严格毫秒周期。
- 安全页面、游戏反作弊和部分厂商定制系统可能拦截手势或悬浮窗。
- 旋转后只按屏幕比例与方向换算，不能自动适配目标应用完全不同的横竖屏布局。
- 锁屏、屏幕关闭和普通系统窗口已处理；部分厂商不公开的私有窗口无法可靠识别。
- 进程被系统杀死后不会自动恢复点击，重启应用后默认处于空闲状态。
