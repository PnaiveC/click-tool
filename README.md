# 多点连点器

Android 无 Root 连点工具，基于 `AccessibilityService` 和悬浮层实现。当前版本完成第二阶段：从单准心配置到倒计时、连点、停止和退出的完整闭环。

## 当前能力

- 单脚本、单准心，配置保存在本机
- 在目标应用上绑定前台包名并拖动准心
- 编辑/浏览模式，屏幕尺寸和方向随脚本保存
- 3 秒倒计时，可暂停、继续和取消
- 按 200 ms 间隔循环注入单击，可停止、继续和退出
- 启动前校验目标应用包名与屏幕方向
- 无障碍悬浮层与独立悬浮窗均可承载控制条和准心
- 悬浮条左上角图标可折叠为最小图标，再次点击恢复
- 目标应用离开前台、屏幕旋转或手势被系统取消时安全停止

## 构建

```powershell
.\gradlew.bat assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 验证状态

两个阶段均已在 Android API 36.1 模拟器验证。第二阶段覆盖两种悬浮层模式下的绑定、编辑、保存、倒计时暂停/继续、循环点击、停止/继续、目标离开前台停止、方向校验与恢复、折叠/展开和通知退出。`assembleDebug` 与 `lintDebug` 通过，Lint 为 0 error。

需求与开发计划见 [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) 和 [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md)。
