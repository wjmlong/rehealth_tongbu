# 小禾灵 3D 模型

[小禾灵](../../app/src/main/res/raw/xiaohelin.glb) 是参照项目开屏吉祥物单独制作的本地模型。构建 Android 应用只需仓库内的 GLB。没有运行时模型下载、外部贴图或第三方建模服务依赖。

## 重新生成

在本目录用 Python 3.11 和 NumPy 1.26 运行 `python build.py`。脚本会覆盖仓库内的 GLB。调整 `sculpt` 中的体型、`paint` 中的材质与 `clip` 中的查看器动画后，检查文件差异并重新运行测试。不要把其他服务导出的任意 GLB 直接覆盖到这个资源上。

## Android 约定

- 使用右手坐标系，Y 向上，+Z 为正面。左右均以正面观察者为准。头部节点包含叶芽及两眼，其余部件围绕各自的肩、髋支点转动。
- `Body`、`Head`、`Leaves`、`EyeL`、`EyeR`、`ArmL`、`ArmR`、`FootL`、`FootR` 各有一组带索引的三角形。顶点依次存放位置、法线及 UV，步长 32 字节。索引为无符号 16 位整数，所有部件共用一张嵌入式 PNG。
- [SpiritModel.kt](../../app/src/main/java/com/rehealth/genie/ui/garden/SpiritModel.kt) 仅读取这个内置资源。App 使用实时交互动画和昼夜着色。GLB 自带的 Idle 与 Wave 可在通用查看器预览。配饰和庭院属于 App 场景。

## 检查

使用 glTF Validator 检查导出的 GLB，从 Android 项目根目录运行 `./gradlew testDebugUnitTest assembleDebug`。单元测试会核对打包资源的顶点、索引、UV 和节点。真机按[小禾灵庭院测试](../../../QA_TEST_PLAN.md#android-小禾灵庭院)检查。
