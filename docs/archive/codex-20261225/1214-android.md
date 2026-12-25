# 项目接管、游客模式与 MT116 断连排查

## 001 · 用户 · 12-14 15:24:06

接管项目到我这个本机

## 002 · 助手 · 12-14 15:24:08

我先读你贴的交接记录，核对本机项目目录和开发环境，再把项目接到这台电脑上跑一遍验证。

## 003 · 助手 · 12-14 15:25:24

本机没有 Android SDK。是否同意 [Android SDK 许可协议](https://developer.android.com/studio/terms)，并授权我在这台电脑上接受该协议、安装编译所需组件？
- 同意并安装
- 暂不接受，只接管源码和其他工具

当前 GitHub 账号 CoderPKH 访问 RehealthAI/RehealthCore_website 返回 404。官网仓库有新地址或本地副本吗？
- 先接管主项目，官网等权限
- 我会补充官网地址或权限

## 004 · 助手 · 12-14 15:25:26

主仓库正在下载。我会把 JDK 17 和 Android 工具放在 `D:\rehealth\.local`，保留本机已有的 Java 8 配置。交接记录里三条分支还没合并，我会先核对各自的改动，保留原分支。

## 005 · 助手 · 12-14 15:26:01

主仓库已检出 `9f5c77de`，9 个厂商 SDK 都在。RHI 修复和旧交接分支各有独立提交，我会给它们建本地跟踪分支。接下来先验证 Gradle 能加载项目，再跑 Android 单测和 Debug 打包。

## 006 · 助手 · 12-14 15:27:04

GitHub 显示 `CoderPKH` 对主仓库只有读取权限。可以在本机开发、提交，直接推回原仓库还需要写权限。项目专用的 `android.cmd` 已验证能调用 JDK 17 和 Gradle 8.11.1，首次构建正在下载依赖。

## 007 · 助手 · 12-14 15:29:00

Gradle 已成功加载项目。首次单测和打包停在 SDK 检查，测试还没开始。我也发现启动脚本把失败返回成了成功，会修正并复测，避免后续误判。

## 008 · 助手 · 12-14 15:31:09

复测确认 Gradle 已识别本机 SDK 目录，当前构建卡在 Android SDK 许可确认。启动脚本也已修好，成功和失败都会返回正确状态。仓库工作区保持干净。

## 009 · 用户 · 12-14 15:31:43

提问：本机没有 Android SDK。是否同意 [Android SDK 许可协议](https://developer.android.com/studio/terms)，并授权我在这台电脑上接受该协议、安装编译所需组件？

回复：同意并安装
提问：当前 GitHub 账号 CoderPKH 访问 RehealthAI/RehealthCore_website 返回 404。官网仓库有新地址或本地副本吗？

回复：仓库 授权了，重新试试呢？

## 010 · 助手 · 12-14 15:31:46

收到，我现在重新检查官网仓库权限，同时按你的授权安装 Android SDK 并继续构建。

## 011 · 助手 · 12-14 15:32:27

查到 GitHub 的 RehealthAI 组织邀请仍为 pending。接受会让 CoderPKH 成为该组织成员。是否由我接受邀请并重新拉取官网？
- 接受邀请并拉取
- 我自己处理邀请

## 012 · 用户 · 12-14 15:32:33

提问：查到 GitHub 的 RehealthAI 组织邀请仍为 pending。接受会让 CoderPKH 成为该组织成员。是否由我接受邀请并重新拉取官网？

回复：接受邀请并拉取

## 013 · 助手 · 12-14 15:33:34

组织邀请已接受，官网仓库也已拉到本机，提交 `12debe6` 与交接记录一致。`CoderPKH` 对官网有写权限。现在我会跑官网自带的前端测试，并继续检查 Android 组件下载。

## 014 · 助手 · 12-14 15:35:27

官网前端 3 项、后端 146 项测试全部通过。Android SDK 36、Build-Tools 36.0.0 和 ADB 已安装，构建已通过 SDK 检查，开始处理应用依赖。

## 015 · 助手 · 12-14 15:37:05

Android 构建已处理完资源和 Debug 签名配置，正在编译打包。ADB 没有检测到已连接设备，这次能验证单测和 APK，真机安装及蓝牙联调还需要设备。

## 016 · 助手 · 12-14 15:38:48

已经接管到本机 `D:\rehealth`，两个仓库均已拉取，开发环境配置完成，**452 项测试全部通过**。

### 项目接管情况

| 项目 | 当前版本 | 状态 |
|---|---|---|
| Android 及后端主仓库（本地引用） | `9f5c77de` | ✅ 已接管 |
| ReHealth 官网（本地引用） | `12debe6` | ✅ 已接管 |
| RHI 503 修复分支 | `b381dd73` | ✅ 已保留 |
| Windows/Mac 交接分支 | `21f1b496` | ✅ 已保留 |

### 环境及验证

- ✅ JDK 17、Android SDK 36、Gradle 8.11.1
- ✅ Python 3.11 独立虚拟环境
- ✅ Android 单元测试 303 项
- ✅ 官网前后端测试 149 项
- ✅ Debug APK 编译及签名校验

**打开编译好的 APK（本地引用）**

### 后续开发

在 `D:\rehealth` 下执行：

```powershell
.\android.cmd     # Android 测试及打包
.\web-test.cmd    # 官网测试
```

本机开发说明（本地引用）

### 尚未完成的事项

- 官网已有读写权限，主仓库 `wjmlong/rehealth_tongbu` 目前只有读取权限。
- 尚未连接安卓真机，未进行蓝牙联调。
- 服务器私钥、正式签名文件等非 Git 资产尚未迁移，完整后端服务尚未启动。

两个仓库工作区均保持干净，未修改业务源码、合并分支或推送远端。现在可以直接在这台电脑上继续开发。

## 017 · 用户 · 12-14 15:58:37

Ran fetch latest refs and dry-run merge-tree on both ReHealth repos\
\
已完成双仓拉取与合并预演：\`RehealthCore_website\` 可无冲突线性快进到 \`governance/architecture-20261128\`（\`12debe6\`）；\`rehealth_tongbu\` 合并 3 条分支时有少量常规冲突（\`oneplus-home-data\` + \`rhi-503-fix\` 仅冲突 \`STATUS.md\`，再合入 \`handoff/win-to-mac-20261128\` 有 15 个文件需逐一融合）。现在开始在 \`rehealth_tongbu\` 创建 \`handoff/sync-20261213\` 并依次合并与消解冲突。\
\
Ran checkout handoff/sync-20261213 and merge rhi-503-fix in rehealth_tongbu\
Edited STATUS.md\
Ran commit rhi-503-fix merge and start merge of handoff/win-to-mac-20261128\
Ran show conflict hunks for backend, contract, doc, and Python files\
Ran show conflict hunks for Android Kotlin files\
Analyzed output.txt:L1-276\
Analyzed output.txt:L276\
Analyzed output.txt:L1-450\
Analyzed output.txt:L451-460\
Analyzed TimescaleRecordWriter.java:L75-135\
Analyzed TelemetryIngestionIT.java:L255-305\
Analyzed JdbcHardwareTelemetryWriter.java:L165-220\
Analyzed LoginController.java:L630-715\
Analyzed TimescaleRecordWriter.java:L180-284\
Ran check handleSingleSignOn references in LoginController.java\
Edited REHEALTH_INTEGRATION_CONTRACT.md\
Edited STATUS.md\
Edited rehealth-mobile-v1.openapi.json\
Edited TelemetryIngestionIT.java\
Edited JdbcHardwareTelemetryWriter.java\
Edited rhi.py\
Edited TimescaleRecordWriter.java\
Edited LoginController.java\
Edited AuthenticatedApiClient.kt\
Edited RhiRepository.kt\
Edited BehaviorRecordViewModel.kt\
Edited ReHealthApp.kt\
Edited AttributionScreen.kt\
Edited DataScreen.kt\
Edited RingCloudRepository.kt\
\
已完成 \`rehealth_tongbu\` 3 条分支合并及全部 15 个冲突文件的逐一融合（保留了 11/28–11/30 OnePlus/P0/P1/P2/RHI-503 修复、Windows 6 域审计与游客模式加固以及 Mac 原生 \`.sh\` 套件）。接下来校验零残留冲突标记，并运行契约门禁、Python \`pytest\`、后端 Maven 与 Android 单元测试确认合并后全栈可编译通过。\
\
Ran verify zero conflict markers and run contract, pytest, Maven, and Android unit tests · Exited with code 1\
\
正在后台依次执行契约校验、\`model-service\` \`pytest\`、后端 Maven 编译/单测与 Android \`testDebugUnitTest\`，验证通过后立即提交并推送两仓 \`handoff/sync-20261213\` 到 GitHub。\
\
Ran run contract gate, model-service pytest, Maven tests, and Android unit tests · Exited with code 126\
\
契约门禁（\`status: passed\`, \`rejected: 0\`）与 \`model-service\` \`pytest\`（\`77 passed\`）均已通过，当前正在后台继续执行后端 Maven 编译/单测与 Android \`testDebugUnitTest\`。\
\
Ran run Android testDebugUnitTest on merged branch · Exited with code 1\
\
后端 Maven（\`contracts/telemetry\`、\`device-service\`、\`jeecg-boot\`）已全部通过，正在后台运行 Android \`testDebugUnitTest\` 做最后验证。\
\
Analyzed DataScreen.kt:L1-85\
Edited DataScreen.kt\
Ran re-run Android testDebugUnitTest after removing duplicate import · Exited with code 1\
\
已清理 \`DataScreen.kt\` 重复引入的一行 \`ReHealthApplication\` import，正在重跑 Android \`testDebugUnitTest\`。\
\
Analyzed RhiRemoteRequestMappingTest.kt:L60-115\
Analyzed RhiRepository.kt:L295-335\
Edited RhiRemoteRequestMappingTest.kt\
Edited 跨机接力与山子看板协作指南.md\
Ran re-run Android testDebugUnitTest to verify all 349 tests pass\
\
已对齐 \`RhiRemoteRequestMappingTest\` 的 \`productTier\` 断言并补充了 \`handoff/sync-20261213\` 迁移备忘，正在完成最后一轮 Android \`testDebugUnitTest\` 复跑，通过后立即提交并推送双仓到 GitHub。\
\
全部验证已通过（契约门禁 77/77、\`model-service\` \`pytest\` 77 passed、后端 Maven 3 模块、Android \`testDebugUnitTest\` 349 passed）。现在提交合并结果，并将双仓的 \`handoff/sync-20261213\` 推送到 GitHub。\
\
Ran commit unified merge and push handoff/sync-20261213 on both repos\
\
双仓 \`handoff/sync-20261213\` 均已推送至 GitHub，正在完成远端引用核验。\
\
已将两仓全部最新分支合并并通过全栈验证，正式推送至 GitHub 统一交棒分支 \*\*\`handoff/sync-20261213\`\*\*（原有 \`origin/main\` 均保持未动，零敏感文件入库）：\
\
\### 一、GitHub 远端同步结果\
\| 仓库 | 新交棒分支 \`handoff/sync-20261213\` | 已合并包含内容 | 原 \`origin/main\`（未动） |\
\| --- | --- | --- | --- |\
\| \*\*\`wjmlong/rehealth_tongbu\`\*\* | \`dee1828d\` | \`wjmlong/rehealth-oneplus-home-data\`（含 \`p0-fixes\` / \`p1-p2\` / \`oneplus-live\`） + \`wjmlong/rehealth-rhi-503-fix\` + \`handoff/win-to-mac-20261128\` + Mac/Android 迁移备忘 | \`992cafab\` |\
\| \*\*\`RehealthAI/RehealthCore_website\`\*\* | \`12debe6\` | 最新 \`governance/architecture-20261128\`（已完整包含 \`handoff/win-to-mac-20261128\`） | \`1728bd0\` |\
\
\### 二、合并后已通过的验证基线\
\- \*\*跨端契约门禁\*\*（\`validate_contracts.py\`）：\*\*77 accepted\*\*, 0 rejected\
\- \*\*\`model-service\`（\`pytest\`）\*\*：\*\*77 passed\*\*, 2 skipped\
\- \*\*后端 Maven\*\*：\`backend/contracts/telemetry\`、\`backend/device-service\`（\`-Dtest=\*Test\`）、\`backend/jeecg-boot\`（\`test-compile -pl jeecg-server-cloud/jeecg-system-cloud-start -am\`）全部通过\
\- \*\*Android 单元测试\*\*（\`bash ./gradlew testDebugUnitTest --no-daemon\`）：\*\*349 passed\*\*, 0 failed（顺手修复了合并产生的 \`DataScreen.kt\` 重复 import 及 \`RhiRemoteRequestMappingTest\` 的 \`productTier\` 断言对齐）\
\- 已将本次 \`handoff/sync-20261213\`、Mac 实测备忘（\`admin@[已隐藏]\`、\`REHEALTH_AGENT_PROVIDER_ENABLED=false\`）与 Android 新机环境基线补充写入 [跨机接力与山子看板协作指南.md]\(file:///Users/USER/Projects/rehealth_tongbu/docs/跨机接力与山子看板协作指南.md)。\
\
\### 三、新开发机一键拉取命令\
\`\`\`bash\
mkdir -p \~/Projects && cd \~/Projects\
git clone -b handoff/sync-20261213 https\://github.com/wjmlong/rehealth_tongbu.git\
git clone -b handoff/sync-20261213 https\://github.com/RehealthAI/RehealthCore_website.git\
\`\`\`\
拉完后按上一轮给你的 \*\*Android 环境配置清单\*\*（JDK 17 + SDK \`android-36\` + \`build-tools;36.0.0\` + \`local.properties\`）及 [跨机接力与山子看板协作指南.md]\(file:///Users/USER/Projects/rehealth_tongbu/docs/跨机接力与山子看板协作指南.md) 即可直接开工。

## 018 · 助手 · 12-14 15:58:40

我会在现有两个仓库里拉取交接分支，先核对提交和本机改动，再切换到 `handoff/sync-20261213`，用新版本重新验证。

## 019 · 助手 · 12-14 15:59:52

两个仓库都已切到交接分支，提交与记录一致。主仓库已包含原来的三条分支，契约 77 项和官网 149 项测试通过。检查时发现 Jeecg 的 README 里有历史冲突标记，`main` 上也有同样内容，本次同步没有改动它。

## 020 · 助手 · 12-14 16:00:48

新版 Android 349 项单测全部通过，Debug APK 签名校验也通过了。模型测试最初跳过了 3 项，我按仓库脚本同步并校验了官网的 4 个模型文件，复跑后 79 项全部通过。后端 Maven 还在下载依赖。

## 021 · 助手 · 12-14 16:02:17

后端三个 Maven 模块都已通过，其中 Jeecg 按交接记录验证到测试代码编译。我会再跑一次新建的本机验证脚本，确认能直接复用，并检查两仓是否有未提交改动。

## 022 · 助手 · 12-14 16:03:14

已完成本机最新交接版本同步，**两个仓库均已切换到 `handoff/sync-20261213`，全栈验证通过。**

| 仓库 | 当前提交 | 远端同步 |
|---|---|---|
| rehealth_tongbu（本地引用） | `dee1828d` | ✅ 一致 |
| RehealthCore_website（本地引用） | `12debe6` | ✅ 一致 |

### Windows 本机验证结果

| 验证项目 | 结果 |
|---|---|
| 跨端契约 | ✅ 77 项通过 |
| Android 单元测试 | ✅ 349 项通过 |
| 模型服务 | ✅ 79 项通过，无跳过 |
| 遥测契约 | ✅ 10 项通过 |
| 设备服务 | ✅ 19 项通过 |
| JeecgBoot | ✅ 12 个模块编译通过 |
| 官网前后端 | ✅ 149 项通过 |
| Debug APK | ✅ 构建及签名校验通过 |

已额外配置 Maven 3.9.11、模型服务独立 Python 环境，完成四个模型文件的同步及 SHA-256 校验。

**最新版 APK（本地引用）** · 本机开发说明（本地引用）

### 后续开发

在 `D:\rehealth` 执行：

```powershell
.\android.cmd       # Android 测试及打包
.\backend-test.cmd  # 后端、模型及契约验证
.\web-test.cmd      # 官网测试
```

两仓工作区均干净，`main` 保持不变。另发现 JeecgBoot README 存在历史冲突标记，已确认是原有内容，未修改。

目前可以直接基于统一交接分支继续开发。生产部署、真机联调及服务器私钥迁移尚未进行。

## 023 · 用户 · 12-14 16:25:36

github仓库地址是什么？

## 024 · 助手 · 12-14 16:25:40

目前接管的是两个 GitHub 仓库：

- **主项目（Android、后端、算法模型）**
  https://github.com/wjmlong/rehealth_tongbu

- **官网（前后端）**
  https://github.com/RehealthAI/RehealthCore_website

两个仓库当前使用的最新交接分支均为 `handoff/sync-20261213`，尚未合入 `main`。

## 025 · 用户 · 12-14 16:28:39

， 现在插了一个手机，你看到了

## 026 · 助手 · 12-14 16:28:41

我查一下 ADB 和 Windows 的 USB 设备列表，看看手机是否已识别、能否调试。

## 027 · 助手 · 12-14 16:28:54

看到了，手机已成功连接。✅

- **品牌**：一加（OnePlus）
- **型号**：CPH2415
- **系统**：Android 15（API 35）
- **USB 调试**：已授权
- **ADB 状态**：正常在线

现在可以直接安装 ReHealth APK、查看运行日志和进行真机调试。

## 028 · 用户 · 12-14 16:29:11

嗯，可以的。你直接安装一下这个 APK，然后去连接一下我们这个表，做一个简单的连通性调试

## 029 · 助手 · 12-14 16:29:13

我先核对手机上已有的 ReHealth 版本和 APK 签名，尽量保留登录和配对数据。安装后会从应用里连接手表，检查能否读到设备数据。

## 030 · 助手 · 12-14 16:29:37

手机已有同包名的 ReHealth，但签名和本机 APK 不同，无法覆盖安装。你希望怎么处理？
- 保留原版，另装同代码的调试版测手表
- 允许卸载原版并清除其本地数据，再安装这个 APK

## 031 · 用户 · 12-14 16:29:47

提问：手机已有同包名的 ReHealth，但签名和本机 APK 不同，无法覆盖安装。你希望怎么处理？

回复：允许卸载原版并清除其本地数据，再安装这个 APK

## 032 · 助手 · 12-14 16:29:50

我会按你的选择卸载 `com.rehealth.genie`，清除它的本地数据，再安装刚验证过的 APK。手机上的其他测试版本会保留。

## 033 · 助手 · 12-14 16:30:39

新版 APK 已装好，系统蓝牙里能看到 MT116。手机目前在登录页，请你在手机上完成登录，密码不用发给我。进入应用后我来操作手表连接。

## 034 · 助手 · 12-14 16:32:43

已搜到 1 台 MT116，点连接后应用提示需先完善性别、年龄、身高和体重。请你在手机上补齐并保存这些资料，完成后告诉我即可，不用把个人信息发到聊天里。我会继续检查是否还有其他连接条件。

## 035 · 用户 · 12-14 16:32:59

但是目前好像连接不上呢，你先尝试连接上吧

## 036 · 助手 · 12-14 16:33:02

刚才已经搜到 MT116，但应用在发起蓝牙连接前就拦住了。我会先检查是不是切换设备时没加载已保存的档案，再重试连接，不会替你编造健康数据。

## 037 · 助手 · 12-14 16:33:47

确认了，应用当前是游客模式，拿不到手表初始化需要的个人档案。我会用临时诊断程序直接连接 MT116，检查能否建立蓝牙连接、读取服务和电量。测试后会移除诊断程序，不改手表设置。

## 038 · 用户 · 12-14 16:35:01

首先，我们 APP 的后端目前还没搭或者说还没运行，你看一下后端是叫什么来着？\
其次，这个逻辑能不能改一下？即使是游客模式，我也需要可以做连接啊，这个逻辑是哪里给它截断掉了吗？

## 039 · 助手 · 12-14 16:35:05

刚才已通过蓝牙直接连上 MT116，读到 8 个服务、21 个特征，信号为 −40 dBm。现在我会移除临时诊断程序，核对后端名称和游客连接的拦截位置，再检查能否跳过档案写入、直接用 App 连表。

## 040 · 助手 · 12-14 16:35:47

App 的主后端叫 **JeecgBoot**，负责登录、档案和云端绑定。拦截点在 Android 的 `HBandRingRepository.connect()`，它在调用蓝牙 SDK 前强制检查四项档案。我要把游客连接改为只做本地握手和能力读取，跳过档案写入与云端绑定，保留登录用户原有流程。改完会跑 Android 单测、打包并在这台手机上复测。

## 041 · 助手 · 12-14 16:37:18

游客连接的修改已通过 351 项 Android 单测，新 APK 已覆盖安装。现在我会在手机上以游客身份重新扫描 MT116，确认 App 能完成手表握手。

## 042 · 助手 · 12-14 16:37:37

新版已装好。手机提示需先阅读并同意《用户协议》和《隐私政策》才能进入游客模式。请在手机上自行确认并点「游客体验」，进入首页后我继续连表。

## 043 · 用户 · 12-14 16:38:00

我觉得这里是这样：\
首先，后端这个功能应该不需要大调。\
其次，我们这边离线模式尽可能增加一些可以调试或开放的功能，把这个逻辑补充完整。不一定非得用户登录，但在界面上说明的一些逻辑（比如数据保存在本地、几天后删除等）不用改。我们肯定是希望用户去登录的，因为我们也需要用户数据。

## 044 · 助手 · 12-14 16:38:05

我会把改动集中在 Android，保留现有登录引导和数据留存文案。接下来核对游客数据实际怎么保存、清理和隔离，再把离线能用的测量、同步和查看功能接通，避免游客数据混入登录账号。

## 045 · 助手 · 12-14 16:38:22

当前代码里没找到游客手表数据的具体保留天数。为保持现有界面文案不变，游客数据在本机保留多久？
- 保留最近 7 天，过期自动清理
- 保留最近 3 天，过期自动清理
- 仅当前游客会话，退出后清除

## 046 · 助手 · 12-14 16:39:31

我又找到了两处限制。游客测量后，保存逻辑会因为没有账号 ID 丢掉结果，数据页也会直接返回空列表。我会按手表区分游客数据，让手动测量、历史同步和本地查看共用同一份记录，云端上传仍要求登录。

## 047 · 用户 · 12-14 16:39:49

提问：当前代码里没找到游客手表数据的具体保留天数。为保持现有界面文案不变，游客数据在本机保留多久？

回复：不清楚吧。如果游客要登录了，这个数据应该是跟着这个账号走才对。那这个逻辑对吗？如果这个账号原先在别的设备上登过了，那怎么办呢？这里考虑过吗？

## 048 · 助手 · 12-14 16:39:58

现在的代码没有处理游客数据迁移。我的建议是登录后先恢复这个账号已有的记录，再让用户确认是否合并这台手机上的游客数据。这样换手机登录能保留原历史，共用手机也不会把上一位游客的数据自动挂到下一个账号。我会先核对后端现有的恢复和去重逻辑，确认能做到哪一步。

## 049 · 用户 · 12-14 16:40:22

还是说简单一点，游客的数据可以保留，比如说 1 天数据或者 7 天数据，但是登录账号之后，这些数据就清空。对，这样也可以

## 050 · 助手 · 12-14 16:40:26

那就按简单方案做。游客保留最近 7 天的本地数据，登录成功后清空，不合并、不上传。账号原来在其他设备上已上传的记录，仍走现有的云端恢复流程。当前接口请求上限是 200 条，旧手机上没上传的数据不会自动出现。

## 051 · 助手 · 12-14 16:42:05

游客手表数据已经按设备单独保存，测量和同步都不会进入上传队列。我正在补两类测试，一类检查超过 7 天的记录，另一类检查登录清理是否只删除游客数据、保留已有账号记录。

## 052 · 助手 · 12-14 16:44:47

真机测试通过了。新版 App 在没有登录、没有个人档案的情况下，通过 HBand SDK 连上 MT116，读到了设备能力，保持连接 5 秒后按测试流程主动断开。手机上的数据库测试也验证了过期清理和登录清空都只影响游客记录。

## 053 · 助手 · 12-14 16:46:57

最终版已覆盖安装，第二次真机连接和两项数据库测试也都通过了。我会移除测试包，保留新版 App，并把代码和验证记录提交到本地交接分支。

## 054 · 助手 · 12-14 16:47:15

已经改好并安装到你的一加手机上了，**游客模式成功连接 MT116，真机测试两次均通过。**

### 现在的功能逻辑

| 功能 | 游客模式 | 登录模式 |
|---|---|---|
| 蓝牙连接手表 | ✅ | ✅ |
| 主动测量、同步数据 | ✅ | ✅ |
| 本地查看历史数据 | 最近 7 天 | 按原有规则 |
| 云端数据同步 | ❌ | ✅ |
| 后台自动采集 | ❌ | ✅ |
| AI 分析及健康干预 | ❌ | ✅ |

游客登录成功后，自动清空本机游客记录，不与账号原有数据合并。原有登录引导保留。

### 验证结果

- Android 单元测试 352 项通过。
- 真机蓝牙连接及数据库测试 3 项通过。
- 跨端契约 77 项通过。
- 实际佩戴测量、联网登录恢复尚未验证。

后端仍使用 **JeecgBoot**，本次没有修改后端。

代码已提交到本地 `6df053bf`，尚未推送 GitHub。

手机已装好新版 APK（本地引用）。测试结束后已主动断开手表，你现在可以直接进入游客模式体验。

## 055 · 用户 · 12-14 16:50:07

现在应该是连接上了吧

## 056 · 助手 · 12-14 16:50:09

我现在查一下手机上的 App 连接状态和系统蓝牙记录，确认 MT116 的数据连接是否还在。

## 057 · 助手 · 12-14 16:50:31

刚才确实连上过，随后在 16:49:49 断开了。现在 App 仍能看到 MT116，我会重新连接，再观察一段时间，看看能否保持在线。

## 058 · 用户 · 12-14 16:51:25

这里就存在一个问题啊，为什么连上之后老是会断？对，看一下这个蓝牙的持久性问题啊，是不是因为我这个表锁屏还是因为别的功能的原因导致的？帮我看看
因为我以前了解到的，像这种蓝牙持久性一般是因为采用了惰性策略，比如说 10 秒或者十几秒没有交互，蓝牙就会自动断开或者休眠

## 059 · 助手 · 12-14 16:51:28

我会用系统化调试方法对照掉线时间、蓝牙断开原因和 App 的调用记录，再分别测试空闲和有交互时的表现。先确认是谁发起断开，再判断跟手表熄屏有没有关系。

## 060 · 助手 · 12-14 16:51:54

手机日志看不到手表的屏幕状态。请让 MT116 自然熄屏、保持在手机旁边，先不要操作手表。现在表屏是什么状态？
- 已熄屏，放在手机旁边
- 亮着，等它自然熄屏
- 暂时无法观察

## 061 · 用户 · 12-14 16:52:17

提问：手机日志看不到手表的屏幕状态。请让 MT116 自然熄屏、保持在手机旁边，先不要操作手表。现在表屏是什么状态？

回复：已熄屏，放在手机旁边

## 062 · 助手 · 12-14 16:52:50

16:49:49 那次断开前，你有没有在手机或手表上点过「断开」、切换设备，或进行其他操作？这会影响对断开原因的判断。
- 没操作，自己断了
- 点过断开或切换过设备
- 不确定

## 063 · 助手 · 12-14 16:52:53

你确认表屏已熄灭后，手机仍显示同一条蓝牙数据连接，累计已超过 2 分钟。我会把 App 暂时切到后台，再回到前台，检查连接有没有中断或重建。不会锁手机，也不会触发健康测量。

## 064 · 用户 · 12-14 16:52:56

提问：16:49:49 那次断开前，你有没有在手机或手表上点过「断开」、切换设备，或进行其他操作？这会影响对断开原因的判断。

回复：没操作，自己断了

## 065 · 助手 · 12-14 16:55:09

我刚实测了一轮，**目前手表仍然连接正常，已连续连接超过 4 分钟，中途没有重连。**

### 一、实测结果

| 测试场景 | 结果 |
|---|---|
| 手表自然熄屏 | ✅ 保持连接 |
| 无主动操作超过 4 分钟 | ✅ 保持连接 |
| App 切到后台约 70 秒 | ✅ 保持连接 |
| App 返回前台 | ✅ 保持连接 |
| 手机锁屏、长时间待机 | 尚未验证 |

目前可以初步排除固定 10～15 秒无操作就断开的策略。

### 二、之前为什么断开？

我查到了 16:49:49 的蓝牙底层日志，数据连接和音频连接几乎同时断开，错误码均为：

```text
REMOTE_USER_TERMINATED_CONNECTION (0x13)
```

按照[蓝牙官方协议](https://www.bluetooth.com/wp-content/uploads/Files/Specification/HTML/Core_v7.0/out/en/architecture,-change-history,-and-conventions/controller-error-codes.html)，该错误表示远端设备终止了连接或停止广播。

这次更值得排查手表端的省电策略、固件行为或 SDK 指令触发的断开，具体原因还需要进一步验证。

### 三、App 本身确实存在一个问题

我检查了现有代码，发现**游客模式缺少断线自动恢复机制**。

目前一旦意外断开，游客通常需要手动重新连接。

我建议后续这样处理：

- 意外断线后，分别在 2、5、10、30 秒后尝试重连。
- 仅重连当前游客主动连接过的手表。
- 用户主动断开时停止重连。
- 登录、退出游客模式时清除临时连接状态。
- 暂时不增加高频心跳，避免额外耗电。

这轮只做了诊断，没有修改代码。当前手表仍保持连接。

## 066 · 用户 · 12-14 16:56:51

你不能看这个设备的固件代码吗？你自己去查一下呗，为什么断开？

## 067 · 助手 · 12-14 16:56:53

我会查仓库里的 MT116 固件、厂商 SDK 和协议文档，再搜公开源码与厂商资料，对照手机日志判断这次断开能追到哪一层。

## 068 · 助手 · 12-14 16:58:29

我从手机里的 HBand SDK 缓存读到了手表固件版本 `00.39.01`。仓库和公开资料里暂时没找到这版手表端源码，但 App 使用的 SDK 可以直接检查。我发现它有一条会请求手表断开的代码路径，正在核对触发条件。

## 069 · 助手 · 12-14 17:00:21

SDK 里确实有连接确认超时和设备授权检查。我核对了这只表的缓存，基础授权有效。之前两次测试是我主动调用断开，但手机也记录了 `0x13`，所以单凭这个码不能认定是手表固件自行断开。

## 070 · 助手 · 12-14 17:00:41

我查了一圈，已经定位到手表的具体固件版本，并检查了厂商 SDK 的内部代码。

### 1. 手表固件信息

| 项目 | 实际版本 |
|---|---|
| 手表型号 | MT116 |
| 厂商设备编号 | 已隐藏 |
| 固件版本 | `00.39.01` |
| 蓝牙 SDK | `vpbluetooth-1.20` |
| 通信协议 SDK | `vpprotocol-[已隐藏]` |

厂商的 [HBandSDK 官方仓库](https://github.com/HBandSDK/Android_Ble_SDK) 公开了手机端 SDK，但我没有找到这款手表的固件源码。因此目前可以分析手机端通信逻辑，无法直接查看手表内部的休眠策略。

### 2. SDK 内部确实存在自动断开机制

我检查了项目实际使用的 SDK 字节码，发现以下机制。

| 机制 | 实际情况 |
|---|---|
| 蓝牙连接超时 | 30 秒 |
| 蓝牙服务发现超时 | 20 秒 |
| 设备连接确认超时 | 默认 12 秒 |
| 厂商设备授权校验 | 校验不通过时可以主动断开 |
| 连接成功后无操作自动断开 | 暂未发现对应逻辑 |

其中 12 秒是设备连接确认超时，并非连接后的空闲超时。[厂商 API 文档](https://github.com/HBandSDK/Android_Ble_SDK/wiki/VeepooSDK-Android-API-文档)

另外，这只手表当前缓存的基础授权有效，有效期至 2027 年 1 月 3 日。

### 3. 之前断开的真正原因

有一个重要发现，我需要修正之前的判断。

我主动调用 SDK 断开手表的两次测试，系统同样记录了 `0x13`。因此，**这个错误码不能单独证明是手表固件自行断开的。**

而刚才重新连接后，已经连续保持约 **10 分钟**，期间手表熄屏、App 切后台，均没有掉线。

### 4. 我的建议

目前没有足够证据支持固定空闲休眠导致断连。我建议优先完善三个功能：

- **断线原因追踪**，记录 App、SDK 主动断开及蓝牙异常回调。
- **自动重连**，意外断开后自动恢复，用户主动断开则停止。
- **连接状态检测**，避免界面显示已连接，实际通信已经失效。

暂时不需要增加高频心跳，也不需要修改手表固件。

这轮没有修改代码或手表配置，手表目前仍处于连接状态。
