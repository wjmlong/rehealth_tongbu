# 小禾灵 3D 模型

[小禾灵](../../app/src/main/res/raw/xiaohelin.glb) 采用 Meshy 6 Lite 全身曲面，保留了上色版的脸颊、下巴、四肢和叶芽。APK 只打包生成好的动画模型，无需运行时网络请求、外部贴图或第三方建模服务。

## 来源与署名

[Sproutling Mascot](Meshy-6-Lite.glb) 由 [Meshy](https://www.meshy.ai/) 6 Lite 根据项目开屏原画生成，采用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 许可。原始下载名为 `Meshy_AI_Sproutling_Mascot_20261218_generate.glb`。这里保留了原始数据，供离线构建与核验。再分发模型或其改编版本时请保留署名、许可链接和改动说明。

睿禾修平了侧面、后脑和身体的小凹陷，分离可替换的叶芽，重建法线和 UV，制作了渐变肤色、五官、配饰适配及骨骼动画。眼睛、眉毛和嘴沿原始脸部三角面定位。App 内署名位于“我的 → 关于睿禾精灵”，两种导出文件也包含署名。

## 重新生成

在本目录使用 Python 3.11 和 NumPy 1.26。

- `python build.py` 更新 App 的全身动画模型，包含 61,620 个三角面。
- `python build.py --painted Meshy-Painted.glb` 单独导出同样修整过的固定姿势对照版，保留眨眼和整体漂浮。它没有身体骨骼或可替换的叶芽，不能直接替换 Android 资源。

[mesh_head.py](mesh_head.py) 根据原文件的校验值、构图和网格位置对齐头部、提取表面并计算五官深度。[surface.py](surface.py) 以头部中心为原点拟合侧后方半径，在眼窝、脸颊和叶根逐渐降低修整强度，分离部件前计算连续法线。[skin.py](skin.py) 沿网格边缘平滑肩、髋和颈部的骨骼权重。以上过程均在构建模型时完成。[build.py](build.py) 中的 `paint`、`sculpt` 和 `clip` 分别控制颜色、部件和查看器动画。

## Android 约定

- 使用右手坐标系，Y 向上，+Z 为正面。左右均以正面观察者为准。叶芽和双眼是头部的子节点。躯干、双臂与双腿共用连续网格。
- `Body`、`Head`、`Leaves`、`EyeL`、`EyeR` 各有一组带索引的三角形。顶点依次存放位置、法线及 UV，步长 32 字节。索引为无符号 16 位整数，所有部件共用一张嵌入式 PNG。
- `Body` 另有每顶点 8 字节的 `JOINTS_0` 和 `WEIGHTS_0`。每组包含 4 个无符号字节，最后一位留空，权重之和为 255。骨骼顺序为 Spine、Head、ArmL、ArmR、FootL、FootR。颈部边界点完全跟随头部，确保点头和跳跃时接缝两侧使用相同变换。
- [SpiritModel.kt](../../app/src/main/java/com/rehealth/genie/ui/garden/SpiritModel.kt) 仅读取这个内置资源。App 使用实时交互动画和昼夜着色。GLB 自带的 Idle 与 Wave 可在通用查看器预览。配饰和庭院属于 App 场景。

## 检查

使用 glTF Validator 检查导出的 GLB，从 Android 项目根目录运行 `./gradlew testDebugUnitTest assembleDebug`。单元测试会核对打包资源的顶点、索引、UV、后脑曲面、侧脸深度、骨骼权重和颈部接缝。真机按[小禾灵庭院测试](../../../QA_TEST_PLAN.md#android-小禾灵庭院)检查。
