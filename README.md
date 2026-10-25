# 多点连点器

Android 无 Root 连点工具，基于 `AccessibilityService` 和悬浮层实现。当前版本完成第三阶段：多脚本、多准心配置、循环/常驻点击与 JSON 导入导出。

## 当前能力

- 多脚本新建、编辑、复制、重命名和删除，配置保存在本机
- 每个脚本支持 1 至 10 个准心，可添加、选择、拖动、删除和清空
- 循环点共享统一间隔，常驻点各自独立间隔；可配置范围 10–60000ms，默认 200ms
- 常驻点按独立时间线调度，同时到期按点位编号串行派发，迟到时间片不补点
- 小、中、大三档准心，8dp 防重叠校验
- 按编号顺序循环点击，自动放置新准心并检查控制条遮挡
- 橙色准心表示常驻点；点击、拖动、折叠悬浮条不会暂停运行
- 目标应用显示应用名称和图标；同名不同包名时追加包名区分
- 编辑/浏览模式，屏幕尺寸和方向随脚本保存
- 3 秒倒计时，可暂停、继续和取消
- 注入单击时可停止、继续和退出
- 启动前校验目标应用包名与屏幕方向
- 无障碍悬浮层与独立悬浮窗均可承载控制条和准心
- 悬浮条左上角图标可折叠为最小图标，再次点击恢复
- 目标应用离开前台、屏幕旋转或手势被系统取消时安全停止
- JSON 导入导出，包含文件大小、脚本数量、字符串、schema 和几何校验

## 构建

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 验证状态

前两个阶段已在此前的 Android API 36.1 模拟器验证。第三阶段补充验证了应用名/图标展示、两准心添加拖动保存、点位类型与间隔设置、脚本复制与列表状态回显；数据迁移、循环/常驻调度、碰撞、上限、同名包名消歧和 JSON 校验由单元测试覆盖。`assembleDebug`、`testDebugUnitTest` 与 `lintDebug` 通过，Lint 为 0 error。

间隔允许配置低至 10ms，但 Android 无障碍手势的派发和调度存在设备相关延迟，不承诺严格毫秒周期。应用帮助页已明确说明，阶段四将继续完善该帮助内容。

需求与开发计划见 [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) 和 [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md)。
