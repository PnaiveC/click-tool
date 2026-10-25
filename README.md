# 多点连点器

Android 无 Root 连点工具，基于 `AccessibilityService` 和悬浮层实现。当前版本完成第一阶段：应用界面、两种悬浮层模式、权限引导、悬浮条拖动与关闭。

## 当前能力

- 无障碍悬浮层与独立悬浮窗两种模式
- 无障碍服务及悬浮窗权限检测与引导
- 点击“启动测试悬浮条”后退到后台
- 在其它应用上方显示、拖动和关闭悬浮条
- 第一阶段不执行任何点击

## 构建

```powershell
.\gradlew.bat assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 验证状态

已在 Android API 36.1 模拟器上验证两种悬浮层模式的显示、跨应用保留、拖动和关闭，以及无障碍关闭后的自动清理。`assembleDebug` 与 `lintDebug` 均通过。

需求与开发计划见 [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) 和 [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md)。
