# StagePower

StagePower（Footlights Rig Level）是一款 Android 舞台调平工具。把手机面朝上放在参考平面上校零，再按相同方向测量其他位置。应用显示俯仰角和横滚角，并按设定的容差判断测点是否需要调整。

## 测量与复测

- 读数稳定后，可以冻结当前角度，或在测点簿中按演出、舞台区域和位置名称保存。
- 在舞台地图中勾选 `Only fixtures needing adjustment`，选择区域并点击 `Retake`，即可重新采样或录入外部仪表读数。历史详情可比较前后两次测量。
- 在测点簿的 `History` 页面选择 `Export CSV`，可以导出读数、采样时间、来源和容差。

## 本地构建

使用 JDK 17、Gradle 8.2.1 和 Android SDK Platform 35。在已配置 Android SDK 路径的环境中，从项目根目录运行以下命令。

```shell
gradle assembleDebug
```

调试 APK 位于 `build/outputs/apk/debug/`。应用包名为 `org.footlights.riglevel`，最低支持 Android 6.0（API 23）。
