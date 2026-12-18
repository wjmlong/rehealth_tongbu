# 小禾灵 3D 模型

[小禾灵](../../app/src/main/res/raw/xiaohelin.glb) 将 Meshy 头部曲面和睿禾可动躯干组合在一起。APK 只打包生成好的动画模型，无需运行时网络请求、外部贴图或第三方建模服务。

## 来源与署名

[Sproutling Mascot](Meshy-6-Lite.glb) 由 [Meshy](https://www.meshy.ai/) 6 Lite 根据项目开屏原画生成，采用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 许可。原始下载名为 `Meshy_AI_Sproutling_Mascot_20261218_generate.glb`。这里保留了原始数据，供离线构建与核验。再分发模型或其改编版本时请保留署名、许可链接和改动说明。

睿禾分离了头部与叶芽，重建法线和 UV，制作了渐变肤色、五官、配饰适配及动画。眼睛、眉毛和嘴沿原始脸部三角面定位。App 内署名位于“我的 → 关于睿禾精灵”，两种导出文件也包含署名。

## 重新生成

在本目录使用 Python 3.11 和 NumPy 1.26。

- `python build.py` 更新 App 的九部件动画模型，保留可独立挥动的四肢和可替换的叶芽。
- `python build.py --painted Meshy-Painted.glb` 单独导出全身上色对照版。它保留 Meshy 原始网格的身体和四肢，增加五官、胸环、领口、眨眼和整体漂浮。其节点不同，不能直接替换 Android 资源。

[mesh_head.py](mesh_head.py) 根据原文件的校验值、构图和网格位置对齐头部、提取表面并计算五官深度。[build.py](build.py) 中的 `paint`、`sculpt` 和 `clip` 分别控制颜色、部件和查看器动画。

## Android 约定

- 使用右手坐标系，Y 向上，+Z 为正面。左右均以正面观察者为准。头部节点包含叶芽及两眼，其余部件围绕各自的肩、髋支点转动。
- `Body`、`Head`、`Leaves`、`EyeL`、`EyeR`、`ArmL`、`ArmR`、`FootL`、`FootR` 各有一组带索引的三角形。顶点依次存放位置、法线及 UV，步长 32 字节。索引为无符号 16 位整数，所有部件共用一张嵌入式 PNG。
- [SpiritModel.kt](../../app/src/main/java/com/rehealth/genie/ui/garden/SpiritModel.kt) 仅读取这个内置资源。App 使用实时交互动画和昼夜着色。GLB 自带的 Idle 与 Wave 可在通用查看器预览。配饰和庭院属于 App 场景。

## 检查

使用 glTF Validator 检查导出的 GLB，从 Android 项目根目录运行 `./gradlew testDebugUnitTest assembleDebug`。单元测试会核对打包资源的顶点、索引、UV 和节点。真机按[小禾灵庭院测试](../../../QA_TEST_PLAN.md#android-小禾灵庭院)检查。
