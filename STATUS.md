# ReHealth 当前状态

> 最后核对：2026-12-22。本文档是仓库唯一的当前状态入口；历史验收记录只保存在
> `docs/archive/acceptance/`，不得作为当前实现或发布状态的依据。

## 2026-12-22 Android 模拟历史回放与云端评估

- OnePlus 10T 的独立测试账号已完成 120 天模拟数据回放。18 批共 4,319 条记录已持久化并发布事件。重启后保留同一批数据，首页、数据、洞察和我的均有内容。洞察的 7、30、90 天各有完整有效日。
- 120 个日期按日回放 CatBoost v2.0，均返回 16 项贡献且没有降级。PIAS 返回 `ready`，历史窗口 90 天，含 54 天干预记录。模拟输入及其结果仅供演练。示例 ECG 波形保留在本机。
- 仅 Debug 同账号全链路模拟绑定可复用演练历史。另修正个性化计划等待时间、累计步数显示及 ECG 详情返回和状态栏留白。Android Debug 单测 474 项通过，Debug APK 构建与 Release Kotlin 编译通过。

## 2026-12-18 Mac 后端退役、190 + 47.80.30.228 frp 永久切换、新正式签名密钥与真机公网 HTTPS 闭环

- **Mac 后端正式退役与 `10.16.16.190` 永久切换**：原 Mac 常驻后端（`wjmlong_mac` / `Horse-Plus7_mac`）及 `ssh -R` 反向隧道于 2026-12-18 退役；全套 12 个长驻容器（`software-db` MySQL 8.0、`hardware-db` TimescaleDB PG17、`redis`、`kafka`、`model-service` 加载真实 `rehealth_v2_final.pkl`、`pias`、`jeecg-boot`、`device-service`、`edge`、`website-redis`、`website-backend`、`website-web`）永久托管于 AI Lab **`10.16.16.190`**（`/home/lab/apps/rehealth`，数据/模型/密钥/每日 03:30 备份位于 `/home/lab/data/rehealth`），经 `frpc`（`rehealth-api` `127.0.0.1:18085 -> 18080`）接入阿里云 **`47.80.30.228`** `frps` 与宝塔 Nginx `:443` 对外提供 `https://rehealth.youngjimmy.store/jeecg-boot/`；内网官网与保险工作台为 `http://10.16.16.190:18086`。
- **生产修复与部署套件回流 Git**：
  - TimescaleDB 迁移编号冲突修复：`V5__outbox_claim_and_batch_digest.sql` 重命名为 `V6__outbox_claim_and_batch_digest.sql`（与 `V5__add_sleep_total_minutes.sql` 共存），同步更新 `TimescaleMigrationIT`（`5->6`、`3->4`）；
  - `model-service/requirements.txt` 锁定 `numpy==1.26.4`（配合 `catboost==1.2.8` / `scipy==1.17.1` / `pandas==2.3.3`）防止 `NumPy 2.4+ X86_V2` 在旧指令集宿主机崩溃；
  - 190 实测验证部署套件（`docker-compose.190.yml`、`docker/*.Dockerfile`、`docker/*.sh`、`edge/nginx.conf` 含 `/jeecg-boot/rehealth/mobile/measurements/` 直连 `device-service:8091` 写 TimescaleDB + Outbox、`edge/website-nginx.conf`、`ops/*.sh` 与 `ops/OPS_RUNBOOK.md`，不含 `.env`/`secrets`/`artifacts`）已归档至 `backend/deploy/rehealth-190/`。
- **新正式 Android Release 签名密钥（替代丢失的原 Mac 密钥库）**：
  - 在仓库外生成 10,000 天有效期的 RSA-4096 PKCS12 密钥库（别名 `rehealth_release`，`CN=ReHealth AI, OU=Mobile, O=Ruihe Health, L=Shanghai, ST=Shanghai, C=CN`），双备份存于 Windows `d:\rehealth\.local\secrets\` 与 `10.16.16.190:/home/lab/data/rehealth/secrets/android-signing/`（`0700`/`0600`，不入 Git）；
  - **新签名证书 SHA-256 指纹**：`13:A6:39:D5:3F:47:D3:B4:FA:B3:94:D2:EB:DD:78:93:FE:37:E4:7A:7E:50:01:D2:0C:FA:E3:7A:1C:C8:40:6E`；
  - `verifyPublishConfiguration assembleRelease` 与 `apksigner verify --print-certs`（APK Signature Scheme v2）全部通过，最新 `1.0.0 (versionCode 1)` 签名 Release APK 大小 `50,417,558` 字节，SHA-256：`9ce7796edfa973bbbf0d10426f477c5c6c353b20d8ad5b367b6c3f92dd9410cf`（已同步备份至 `190`）。
- **OnePlus 10T 真机公网 HTTPS 注册与全链路验收**：
  - OnePlus 10T（`1334da01` / `CPH2415` / Android 15）在清除 `adb reverse` 后直连公网 `https://rehealth.youngjimmy.store/jeecg-boot/` 完成手机号 `13900181220` 短信注册、自动登录进入首页、四 Tab（首页 3D 小禾灵 / 数据页 MT116 卡片与真实云端心血管风险评估 / 洞察页 RHI/RDI/CVD-16 / 我的页已登录档案）实时联调及冷重启会话保持，logcat 零 `FATAL EXCEPTION`/ANR/`502`；
  - 黑盒与数据库级验证（`13900181218` + `local_app_9101_02` + `local_insurance_manager_01`）确认 HTTP→HTTPS 301、伪造内部头 401 拦截、遥测批次经 `device-service` 落 `rehealth_hardware` TimescaleDB（含 `total_sleep_minutes`）与 `hardware_outbox=PUBLISHED`、真实 CatBoost v2 (`rehealth_v2_final.pkl`, `isMock=false`) 原生 SHAP 评分、PIAS 归因与 `10.16.16.190:18086` 保险工作台全部 HTTP 200。

## 2026-12-16 RH-5 / RH-6 / RH-7 / RH-11 保险二期闭环、官网安全收敛与 Android 上架合规

- **RH-7 保险服务关系二期与计划目录管理**：新增 `V20260828_1__insurance_assignment_invite_code.sql`（同步纳入 `init-mac-databases.sh`）；`InsuranceAssignmentController` `POST /rehealth/insurance/v1/assignments/invite-codes` 与 `InsuranceMobileAssignmentController` `POST /rehealth/mobile/insurance/assignments/redeem` 从 `501` 占位转为真实一次性邀请码签发（10 位 Base32、库内仅存 SHA-256 哈希、可选目标手机号绑定）与移动端核销（支持已有专员不消耗码的二次确认更换 `requiresConfirmation`）；新增 `POST /rehealth/insurance/v1/assignments/offboard` 支持员工离职批量转移/批量结束活跃关系并写责任链 `change_log`；新增 `InsuranceAssignmentExpiryScheduler` 定时与查询时幂等将到期 `TEMPORARY` 关系自动置 `ended`；`InsurancePlanCatalogController` 新增 `includeInactive` 查询与 `PATCH/PUT /rehealth/insurance/v1/plans/{planId}` 编辑/停用/启用能力，并在官网仓 `RehealthCore_website` BFF 与 `insurer_assignments.html` 同步接通。
- **RH-11 Android 应用商店首次隐私合规门禁、下拉刷新与邀请码核销 UI**：新增纯系统普通偏好驱动的 `PrivacyConsentStore` 与 `PrivacyConsentGateScreen` 首次安装冷启动独立《用户协议与隐私政策》合规门禁，在用户点击“同意并继续”前通过 `ReHealthApplication.onPrivacyConsentGranted()` 与顶层组合隔离完全阻断 Room、加密存储、后台 Worker 及第三方维亿魄蓝牙 SDK（`VPOperateManager.init`）提前初始化（老版本已登录/已绑设备升级平滑免拦，同意后登录/注册页协议勾选框默认预选）；为 `HomeScreen`、`DataScreen`、`AttributionScreen` 统一接入 Material3 `PullToRefreshBox` 下拉刷新；在个人中心专员关联弹窗新增「一次性邀请码」核销与换专员二次确认闭环。
- **RH-6 官网独立仓安全收敛与 RWE 页面恢复（`RehealthCore_website`）**：`/api/predict` 与 `/api/predict_batch` 收敛为默认强制官网 Redis 会话 + CSRF 鉴权，补齐 `production`/`staging` 严格拒绝开发绕过与匿名公开推理配置门禁；恢复 `frontend/insurer_rwe.html` 完整 RWE 工作台并清理全站工作台原生阻塞 `alert`。

## 2026-12-16 RH-5 用户侧自主撤回保险健康数据授权闭环

- **后端认证撤回端点**：`InsuranceMobilePlanController` 新增 `POST /rehealth/mobile/insurance/plans/{bindingId}/revoke`，仅允许 `bindingId` 归属的当前登录用户本人撤回（不存在返回 404、越权返回 403），重复撤回幂等返回；同一事务内终止 `rehealth_insurance_plan_binding`（`status='unbound'` + `unbound_at`）、为关联生效 `rehealth_insurance_consent` 补写 `status='revoked'` 与 `revoked_at`、同步 `rehealth_insurance_subject`/`rehealth_insurance_enrollment.consent_status='revoked'`（无剩余活跃绑定时），并记录脱敏审计事件（`rehealth_insurance_audit_event` + SLF4J 无 PII 日志）；撤回后不再出现在 `active()`/`current()` 中，且后续仍可通过 `bindable-policies` + `bind` 重新授权绑定。契约已同步至 `rehealth-mobile-v1.openapi.json`（v1.9.0）、`INSURANCE_BUSINESS_API.md` 与 `MOBILE_API.md`。
- **Android 端撤回入口与队列停报**：接入 `ReHealthApi`/`ReHealthMobileApi`/`AuthenticatedApiClient` 及 `InsurancePlanRevokeRequestDto`/`ResponseDto`；`ProfileScreen`「已加入的机构计划」卡片内新增「撤回健康数据授权」按钮与二次确认弹窗（明确提示仅停止向该保险机构共享评估与关怀计划反馈数据、本机穿戴健康数据不受影响）；撤回成功后通过 `InterventionFeedbackRepository.cancelPendingForRevokedBinding` 将该绑定/租户下待上传机构干预反馈置为 `superseded` 并停止上报，同时刷新有效计划/候选保单与洞察页绑定状态。

## 2026-12-16 Android 穿戴体验与产品主流程重构

已完成 Android 端 WP-1 ～ WP-8 阶段重构并通过本地单元测试与 Debug/Release 构建校验：

- **WP-1 蓝牙稳定连接与全指标增量同步**：`RealHBandSdkGateway` 补齐 `registerConnectStatusListener` 真实断线监听与电量读取（`readBattery`）；`RingViewModel` 区分用户主动断开与意外掉线，支持退避自动重连（`2s -> 5s -> 12s`）、`ON_START` 回前台恢复及连表自动触发同步；`HBandRingRepository` 扩展日常同步至睡眠/步数/活动及心率、血氧、血压、体温、HRV、压力历史，并修复当天增量同步跳过 `OriginHistory` 的问题（保持至少 2 天窗口），同时支持游客本机会话内断连重连。
- **WP-2 设备管理页减法重构**：`DeviceBindingScreen` 默认隐藏工程调试面板（连续点击顶部「设备管理」标题 5 次展开），将主状态卡收敛为设备名称、连接状态、电量与直觉双键操作；云端绑定按钮仅在登录自动绑定失败时提示重试；耗电的后台主动采样与间隔参数折叠进「高级后台主动采样（可选）」。
- **WP-3 4-Tab 导航收敛与首页重构**：`ReHealthApp` 底部一级导航收敛为 `首页 / 数据 / 洞察 / 我的`，原模型页下沉至「我的 → 健康评估引擎与数据隐私」；`ModelScreen` 修正隐私状态按登录态与实际本地沙盒/AES-256 凭证加密策略动态展示；新增全局 `WatchStatusPill` 胶囊（置于首页与数据页顶部）；`HomeScreen` 移除假通知按钮与大图占位，精简问候头并新增「今日健康概览」四宫格。
- **WP-4 游客/无后端优雅降级与术语/文案收口**：首页小禾灵对话与拍照记录在游客点击时直接引导登录（不预先启动相机或发请求报 401），在云端离线/`ServiceUnavailable`/`NetworkError` 时展示统一温和提示且保留本机手表与体征闭环；洞察页主标题升级为「健康洞察」，收敛游客统一登录引导卡与云端离线状态说明，并将 `RHI`、`RDI`、`CVD-16`、`PIAS`、`Factor16` 主标题通俗化为「综合健康指数」「日常动态健康分」「心血管风险评估」「关键影响因素分析」；清理非 MRD 硬件场景的残留 `"戒指"` 文案与通知栏描述。
- **WP-5 核心指标二级详情页与数据页收敛**：新增 `MetricDetailScreen` 与 `MetricDetailPresentation`，支持心率/血氧/血压（24h 曲线与收缩舒张压胶囊柱、手势选点、日内统计与当日明细、立即测量）、睡眠（深浅睡/REM/清醒分期色带与近 7 天柱状切换）和步数（8,000 步目标环与近 7 天柱状切换），并在顶部提供按日翻页；`RingViewModel.loadMetricDetail` 按账号/游客 owner 隔离查询 Room 并过滤非展示来源及重复云端镜像；重构 `DataScreen` 将「睡眠与活动」前置并更新同步按钮为 `"同步全部穿戴健康数据"`，将无创血糖、血液成分与身体成分收敛至默认折叠的「实验室估算指标（设备估算 · 仅供参考）」面板；打通首页四宫格与数据页卡片直达二级详情页。
- **WP-6 HBand 日常手表控制与国产 ROM 后台保活引导**：`RealHBandSdkGateway` 接入 Veepoo 原生 `startFindDeviceByPhone`（查找手表震动提醒）与 `readCustomSetting` / `changeCustomSetting`（自动心率监测、自动血压监测、夜间自动血氧、抬腕亮屏、久坐提醒与 24 小时制开关，按设备能力动态展示）；`DeviceBindingScreen` 新增 `BackgroundKeepAliveGuide` 卡片，结合 `PowerManager.isIgnoringBatteryOptimizations` 与手机品牌（ColorOS、MIUI/HyperOS、HarmonyOS/MagicOS、OriginOS 等）提供锁屏不断连设置引导与系统设置直达。
- **WP-7 首页主动简报打卡、冷启动减负与个人中心真功能补齐**：`HomeScreen` 新增 `HomeDailyBriefing` 今日身体状态简报与每日微行动打卡（按账号+日期本机保存完成态，支持一键向小禾灵追问）；`SplashScreen` 启动等待缩短至 1.2 秒、支持点击跳过并修正底部隐私文案；`HealthInterviewFlow` 新增右上角 `"稍后填写"` 跳过入口；`ProfileScreen` 按登录态与实际专员/保单关联状态默认折叠机构保险卡片，并补齐 `数据导出`（`LocalHealthDataExporter` 生成本机健康数据 JSON 并经 `FileProvider` 系统分享）、`数据删除`（二次确认真实清空当前用户/游客本机 Room 测量/睡眠/活动/饮食与本地对话缓存）、`通知设置`（直达系统通知设置）、`隐私中心` 收敛至「健康评估引擎与数据隐私」以及 `关于睿禾精灵`（版本号、非医疗诊断声明与协议弹窗）真实功能。
- **WP-8 医院化验单 / 血压读数智能识别快填与文档收口**：新增端侧零依赖纯函数解析器 `rhi/LabReportQuickFillParser.kt`（`parseLabReportQuickFill`），支持从医院微信公众号报告、体检短信/PDF 或手机相册识图文本提取上臂袖带血压（`SBP/DBP` 与有效测量天数）、空腹血糖、总胆固醇、甘油三酯、LDL-C、HDL-C、糖化血红蛋白、eGFR、腰围、最大摄氧量、日均久坐及标准化报告日期；自动过滤 `↑/↓/H/L/*` 异常标记与参考区间、拦截非空腹血糖/`VLDL`/`non-HDL` 等干扰项并执行生理区间校验，仅更新本次命中字段且绝不自动勾选 `cuffConfirmed`/`labConfirmed`；升级 `ProfileScreen` 中 `RhiManualInputDialog` 顶部「智能识别快填（免手敲）」面板（系统 `ClipboardManager` 一键粘贴识别 + 可展开文本解析）及健康档案卡片 `快速录入血压 / 体检单` 入口。

## 2026-12-14 Android 游客连接

Windows Debug 在一加 CPH2415（Android 15）通过未登录 MT116 SDK 扫描、连接、能力读取及五秒连接检查。Room 设备测试覆盖游客过期、登录清理和账号数据隔离。游客前台采集保留最近七天，登录后删除本机游客记录。实际佩戴测量、七天后台调度和联网登录恢复仍待端到端验收。

## 2026-11-30 OnePlus 10T 与 HBand MT116

独立 QA 分支已在 Android 15 上验证同账号恢复联网、已连 MT116 显式确认云端绑定、手动血氧落 Room 后单独入队、Timescale 落库和 recent 回读。HBand 同一日活动的更新曾触发来源冲突；Device Service 已对持续推进的日累计作单行合并，保留批次和其他来源的冲突校验。归因恢复原加载栏，按账号及自然日复用请求结果。首页只在已有当日记录或正在上传时显示行为卡片。数据页按窗口订阅 Room，仪表卡沿用原设计。缺审核 CVD 制品的隔离环境内，独立 RHI 熔断修复已获实机客户端单次及并发验证。生产发布、整夜睡眠和完整设备能力矩阵仍待验收。

## 2026-11-30 CVD 故障与远端 RHI

Jeecg 模型客户端按固定上游端点独立熔断。本地以缺少审核制品的 CVD 服务和真实 RHI 预览重放首页请求，记录了基线短时业务 503、修复后的 28 组结果及整服务中断恢复。[复核步骤与实测边界](docs/archive/acceptance/2026-11-30-rhi-circuit.md)。

## 2026-11-28 后端与 Android P1/P2

拍照超时、扫码契约、工作台分页、遥测批量写入、微信会话与可信来源、端云评分和 PIAS 监控已有分支实现。数据库、Redis、Gateway、Android JVM 与 Python 核对方法和实测数字见[本地验收记录](docs/archive/acceptance/2026-11-28-p1-p2.md)。发布状态仍取决于 PR 审查、环境配置及现场验收。

## 2026-11-28 后端切流 P0 修复

- Android 登录回填沿用已有会话和响应结构。Gateway 丢弃内部身份头，Device Service 按会话归属读取最近测量、睡眠和活动。
- 云米拉取和回调共用绑定授权。签名切流后两条写入路径及保险工作台遥测读取使用 Device Service。
- 正式保险风险查询使用保单和授权关系，并保留机构、团队和个人负责范围。
- 生产模板使用文件型凭据、认证的持久化 Nacos、Outbox 发布器和模型 `/ready`。部署、历史数据和切流步骤见 [部署说明](backend/deploy/rehealth/README.md)。

## 2026-11-27 全栈静态审计、OnePlus 10T 真机迁移与 Mac 接力套件

- **全栈审计与加固**：涵盖 BLE 前台恢复、注册/登录/401 统一清会话、`total_sleep_minutes` 跨库贯通（TimescaleDB `V5` / MySQL `V2` / `V20260827_1` 保险表主键与字符集加固）、`model-service` 直连 CatBoost `cat_cols` 原生 SHAP 与 `sync_local_artifacts.py`、Android 账号隔离与游客浏览模式拦截、以及 OnePlus 10T（Android 15）Room `17→20` 迁移与浅色状态栏修复。
- **跨机接力套件**：提供 Mac 原生 `.sh` 启动/建库脚本（`bootstrap-mac-env.sh`、`init-mac-databases.sh`、`start-local-apps.sh`、`start_tunnel.sh`）及山子看板配置，详见 [跨机接力与山子看板协作指南.md](docs/跨机接力与山子看板协作指南.md)。

## 2026-08-27/28 保险侧二期、App 微信登录与文档治理

- **基础保单库重构（08-27）**：`V20260826_4` 新增 `policy_link` 保单-用户关联表，实现一保单可关联多用户；
  JeecgBoot `InsurancePolicyService` 重构为保单库 + 关联两级模型。官网「我的客户」页新增保单库界面
  （新建/编辑/添加给用户/取消关联），经 BFF `/api/insurer/policies`（导入需 `rehealth:insurance:business:import`）。
  取消关联为软取消并级联处理绑定状态；App 保险信息在回前台时强制刷新并提供手动刷新（`e709d92d`）。
- **扫码关联二期（08-27）**：`V20260826_5` 新增 `employee_qr`（员工 8 位 Base32 码，30 天有效）与
  `scan_session`（5 分钟一次性会话）；`InsuranceScanLinkService` 支持生成/刷新/停用员工码、App 扫码建会话、
  用户确认建关系、已有专员时二次确认换人（复用转移逻辑、责任链保留），含防枚举/限流/审计。官网「我的客户」页
  新增扫码关联弹窗（qrcode.min.js 渲染/刷新/停用，BFF `/api/insurer/assignments/qr-code*`）；App 新增
  CameraX 扫码页（`ScanCameraScreen`）+ `ScanCodeParser`，支持 `rehealth://insurance/scan?...` 扫码与手动输码，
  「我的」页展示服务专员卡片；扫码弹窗遮挡相机取景问题已修复（`906f8076`）。
- **团队视图下线（08-27）**：官网「我的客户」页团队视图与对应端点删除，SELF/TEAM/全机构数据范围保留。
- **文档大整合（08-27）**：十余份保险侧分散文档整合为 5 份当前实现版（保单与计划管理、服务关系与扫码关联、
  运营与开户、数据库迁移与种子脚本总览、项目文档总览），删除过时旧版，消除与代码不一致内容。
- **App 微信登录（08-28）**：Android 集成微信开放平台 SDK；JeecgBoot 新增 `POST /rehealth/mobile/wechat/app-login`，
  服务端用仅存于服务端的 AppSecret 换 openid，经 `sys_third_account(thirdType=wechat_app)` 登录或自动注册，
  返回与 mLogin 同构的 `{token,userInfo}` 并复用同一登录后生命周期。微信新建账号手机号为空，App 强制进入
  绑定手机页（复用注册短信频控与 Dypnsapi 校验），绑定成功才进主页。AppSecret 不进 APK，
  `WECHAT_APP_ID` 为空时隐藏入口。方案与开放平台申请清单见 `docs/Android_App微信登录设计方案.md`。
- **文档治理（08-28）**：新增《本地凭据与密钥配置清单》《待办与问题清单_保险侧_App侧_后端_2026-08-27》与
  《项目文档总览》分类导航；本轮核对同步修正官网 `README.md` 过时“已知限制”、全景报告 RHI 快照矛盾行，
  并移除已并入待办清单与整合文档的 `docs/2026-08-27_今日工作总结.md`（内容无丢失）。
  仍待处理：官网公开接口收敛（`/api/predict*`）与生产开关复核（见待办清单 §4.4/§4.7）。

## 2026-08-25/26 保险侧用户服务关系一期与计划目录

- 区间化服务关系（`V20260825_1`）：新增 `rehealth_insurance_project`、`rehealth_insurance_enrollment`、
  `rehealth_insurance_user_assignment`、`rehealth_insurance_assignment_change_log` 四表；
  `active_marker` 生成列 + 唯一索引保证同一参与记录同一时刻至多一条活跃 PRIMARY。
  `V20260825_2` 把旧 `rehealth_insurance_subject_manager` 幂等迁移为新表首条 PRIMARY 历史
  （执行前先跑 `backend/deploy/rehealth/scripts/precheck-legacy-assignment-data.sql` 体检）；
  风险、干预工作台、机构计划与报告范围统一切到新服务关系，旧表写接口停用（返回 `501` 引导新接口）。
- 官网“我的客户”页（`frontend/insurer_assignments.html` + BFF `/api/insurer/assignments`）：
  我的客户/团队视图、被保人池（keyword 搜索）、导入参保人（手机号批量纳入、幂等）、认领
  （手机号或 `enrollmentId`）、转移（结束旧行+新建行+逐行日志）、单条结束与责任链历史；
  权限 `rehealth:insurance:assignment:view/manage/transfer`，SELF/TEAM/全机构数据范围在 SQL 层强制。
- App 侧：零输入一键绑定已上线——`bindable-policies` 返回脱敏保单、产品名与计划名称，
  `bind` 可按保单 `default_plan_id` 自动选租户/保单/计划（`consentVersion` 必填）；“我的”页展示
  “已加入的机构计划”与计划名称，并新增只读服务专员卡片（`GET /rehealth/mobile/insurance/assignments/current`，
  不落 Room）；已修复绑定后剩余未绑定候选保单的展示。
- 计划目录（`V20260825_4`）：`rehealth_insurance_plan_catalog`（`tenant_id + plan_id` 唯一，
  预置 `PLAN-CHRONIC-2026`、`PLAN-CVD-2025`）；JeecgBoot `GET/POST /rehealth/insurance/v1/plans`
  （权限 `rehealth:insurance:care-plan:view/manage`）；官网“我的客户”页顶部「计划目录」弹窗
  （BFF `/api/insurer/plans`）可查看/新增计划；App 绑定候选与绑定结果展示目录 `planName`。
- 提交状态：计划目录 Java 端点与迁移已随 `48f0a6cd` 入库，Android 计划卡分块展示计划名称随
  `c0d711f1` 入库；本次文档同步（契约、OpenAPI、数据库口径、状态与流程文档）随 `7cf1f4f9` 入库，
  OpenAPI 升级到 `v1.7.0` 且 `validate_contracts.py` 全部 74 项门禁通过。

## 2026-08-24 本地运维备注

- 健康问答曾返回 `provider_unavailable`：原因是 JeecgBoot 被手动启动（非受管脚本），进程缺少
  `REHEALTH_LLM_API_KEY_FILE`/`REHEALTH_LLM_BASE_URL`/`REHEALTH_LLM_MODEL` 环境变量。
  已停止手动进程并按 `backend/deploy/rehealth/start-local-apps.ps1` 的完整环境块用
  `jeecg-system-cloud-start-3.9.2.jar` 重启（PID 已写回 `.local-runtime/jeecg.pid`），
  聊天接口复测 `status=ok`。**本地启动 JeecgBoot 必须走受管脚本**，手动 `mvn spring-boot:run`
  不注入 Provider 密钥文件会导致健康问答/视觉分析不可用。

## 2026-08-23 Android 客户端审查修复批次（P0–P3）

对 Android 客户端全量静态审查发现的账号隔离、迁移链、假登录入口与算法占位问题进行了修复：

- **Room v20**：通用上传队列 `sync_upload_queue` 新增 `owner_user_id`（按登录用户隔离，切换账号
  不再上传他人队列项）与 `claim_time`（Worker 原子认领 in-flight 抢占，10 分钟租约后回收崩溃遗留行，
  周期任务与“立即上传”不再并发重发同一批次）；`rdi_confirmed_labs` 新增 `normalized_point`
  （血检贡献只接受 model-service 标准化点，原始化验值不再直接当作 -10~+10 贡献分）。
- **迁移链修复**：`total_sleep_minutes` 由 `9→10` 迁移显式补列（`13→14` 增加带存在性守卫的补列，
  兼容 v11–v13 新建库），修正 11/12/13 导出的 schema 快照与 `SleepTotalMigrationTest`
  （改为 7→10 全链校验）；此前旧库升级会触发 Room schema 校验崩溃。
- **会话与账号隔离**：401 后立即清除本地 token 并新增 `sessionExpired` 状态流，根导航以该状态
  为准回登录（游客浏览不会被误弹）；退出登录只清认证键、保留 `first_use_at`；HealthChatViewModel
  随登录用户切换刷新账号流（修复换号串看聊天记录）；设备绑定地址与后台采集设置（开关/间隔/冷却）
  全部按账号哈希隔离，旧值一次性认领迁移，FGS/恢复 Worker/重连路径校验绑定归属。
- **入口与文案**：移除假“微信一键登录”按钮（原为无认证直通），游客体验明确标注“浏览模式”；
  登录/注册页加密文案改为“登录凭证加密存储，健康数据仅保存在您的设备内”（Room 为沙盒明文）。
- **上传与调度**：batchId 加入 owner 哈希/source/schemaVersion（崩溃重入幂等）；通用队列 transient
  重试 10 次封顶后进入 `dead_letter`；干预反馈同任务重新提交会把旧 pending/retry/failed/dead_letter
  全部置 `superseded`，dead_letter 30 天后清理；访谈队列项 id 改为确定性哈希；遥测/业务 Worker
  拆分认领循环；`MeasurementSyncWorker`/恢复 Worker 改用 `ExistingPeriodicWorkPolicy.UPDATE`。
- **采集与配置**：删除页面级 15 分钟自动采集循环及其每轮立即上传（D2 待办闭环），前台服务成为唯一
  无人值守调度器；HBand 命令队列锁等待 30 秒上界；测量/上传档位预设补齐契约区间（3–60 分钟 /
  30–1440 分钟）；退出登录不再改动云米服务端测量计划（仅停止本地采集）。
- **权限与算法**：Manifest 移除 READ_CALL_LOG/READ_CONTACTS/ANSWER_PHONE_CALLS/后台定位/忽略
  电池优化/未用前台服务类型/GET_TASKS/REORDER_TASKS/RECEIVE_BOOT_COMPLETED 等未用权限
  （合并清单验证无厂商 AAR 冲突）；RDI 血压 7 日均值改为单点锚定基线（修复永远建不起基线的死代码），
  mock 快照不再进入上传队列；RhiRepository 持久化失败不再吞掉已算出的评分；档案编辑在远端档案
  读取失败时中止保存（不再以空 DTO 覆盖服务端字段）；`RemotePhmError` 死分支与
  `SyncRepository.handleResult` 死代码删除。
- 验证：`testDebugUnitTest` 全量通过、`compileDebugAndroidTestKotlin` 与 `assembleDebug` 通过；
  `connectedDebugAndroidTest` 与物理设备 QA 仍待真机执行。仍待后端：云米计划 GET 回读端点、
  心率/血氧“未佩戴/低电量”厂商回调分支（需 SDK 状态枚举文档）。

当前待发布 Android 版本为 `1.0.0 (versionCode 1)`；该版本包含 HBand/云米连接方式选择，
显示版本和内部版本号均按产品要求固定为 `1.0.0 (1)`。
2026-08-21 已修复风险特征和 HBand 增量窗口的账号/设备作用域：风险输入仅查询当前登录用户，
HBand 近期窗口还必须匹配当前绑定设备与 `hband_wearable` 来源；后端资料失败不再生成本地启发式
风险或固定干预。设备绑定页已增加 HBand/云米主动测量启停和间隔设置。HBand 使用前台服务按
3–60 分钟主动测量（默认 5 分钟），每轮先写 Room v19 并耐久入队，再由独立 Worker 按
30–1440 分钟上传（默认 2 小时）；Android 13+ 启用前申请通知权限。云米由 JeecgBoot 保存
加密设备计划并调度供应商命令，命令码默认关闭，必须经型号/固件确认后由环境变量启用。
相关软件测试已补齐，物理锁屏、重启、功耗、命令码与准确性门禁仍未解除。
2026-08-21 已恢复本地 JeecgBoot LangChain4j 健康问答：清除了占用 8080 的旧非受管进程并以
受管脚本加载 Provider 配置，认证问答已返回真实 `status=ok`。启动脚本新增预期端口占用门禁，
避免新进程因绑定失败退出后仍被误报为已启动。Android 首页消息区改为稳定的完整上下滑动列表，
发送、回复和切换会话后定位最新消息，长消息不再截断。
2026-08-21 健康助手新增当前认证用户的统一健康上下文工具：个体化问题可按需读取个人/临床档案、
访谈、风险与近期历史、RHI/RDI、设备当日行为和近期变化、结构化行为、干预、反馈及归因。
工具不接受模型传入的用户或租户标识，Android 携带 IANA 时区；返回保持有界并标注覆盖状态、
时间与 Mock，单一数据源失败不会使整轮问答不可用，原始信号和直接标识不进入模型上下文。
Release Lint 保留全部既有门禁，但临时禁用会因 AGP 8.10.1/Compose lint 类加载缺失而直接崩溃的
`MutableCollectionMutableState` 单项检测；升级整套 Android 工具链后必须恢复该检测。
2026-08-21 已完成一次全仓“文档 vs 代码”核对并同步修正：根 README 补齐仓库结构与文档索引
（`sql/`、`config/`、`backend/docs/`、管理层全景报告等），RHI Lite 版本统一为
`rhi-deterministic-preview-2.2.0-android-lite`；`BUILD_NOTES.md` 工具链更新为
Gradle 8.11.1 / AGP 8.10.1 / Kotlin 2.2.20；`REHEALTH_INTEGRATION_CONTRACT.md` 默认健康助手引擎
修正为 `langchain4j`（`model-service` 仅显式回滚）并补齐云米/保险端点；`REHEALTH_BACKEND_API.md`
端点列表与数据库拆分状态重写为当前实现；OpenAPI 契约补入 `rhi/rdi daily-snapshot` 两个端点并
通过 `validate_contracts.py` 全部门禁；`REHEALTH_DB_SCHEMA.md` 迁移口径更新至
`software-V20260821.1`；管理层全景报告、`D3`/`NETWORK_FEATURE_EVALUATE`/`CANONICAL_RISK_PATH`
等历史文档补加当前状态说明并修正失效引用；`rehealth-algorithms/README.md` 结构与入口修正。
文档改动未涉及任何运行时代码；当前工作树仅包含本次文档修订，未提交（如需入库请按
“分批提交”约定单独提交文档变更）。

## 2026-08-12 保险业务闭环（本地 MVP）

- 官网保险页面统一使用保险角色守卫；FastAPI 会话把 Jeecg Token 和当前租户保存在服务端，不接受浏览器伪造租户作为访问范围。保险机构成员管理已复用 Jeecg 租户成员、部门、角色和细粒度权限，支持租户内新建账号、邀请、部门/角色调整及启停；新建账号原子绑定当前租户和白名单业务角色，仅一次性返回临时密码，待接受邀请不能由管理员绕过确认直接启用。
- JeecgBoot/MySQL 已完成投保人、保单、理赔的幂等导入，风险工作台与风险池读取真实业务汇总；没有非 Mock 风险结果时评分和评估时间保持空值。
- 干预改善工作台已接入真实 JeecgBoot 聚合接口：看板、列表和详情统一执行“当前保险租户 + 已授权主体 + 当前员工负责关系”，详情组合 CVD 风险/Factor16、RHI 日趋势、独立 RDI 日趋势与结构化贡献、计划、APP 反馈、人工行动和 PIAS 归因；人群队列与机构概览的依从性优先按版本化机构计划近 28 日到期任务及每个任务最新执行事实加权计算，仅无版本化计划和任务时回退旧绑定事件。“应该采取什么行动”优先逐项展示当前生效的机构发布版本及当天任务/APP 反馈状态，人工行动作为独立补充记录展示待执行、执行中、已完成或已取消且不覆盖计划版本，无生效机构计划时才回退旧个人计划绑定。人工行动进度不等同于用户完成或健康改善；改善图限制为最近 14 个 RHI 观察点并在证据不足时使用警示色。保险详情不接收原始 `latest_measurements`，而是按已授权被保人的 `user_id` 从硬件库读取最近遥测并输出不含设备/记录标识的 `health_metrics` 白名单聚合值；RDI 结构化贡献可补足步数、睡眠或活动证据。仍缺少值时显示即将上线，不在真实模式生成伪造健康数据；本地 QA 种子值明确标记为合成数据。只有工作流已改善且归因为非 Mock、数据充分时才展示改善结论。机构管理员、部门经理和运营员可按 `rehealth:insurance:intervention:manage` 创建/更新人工行动并写审计，其他保险角色只读。
- 保险后台已支持人群级《干预效果评估报告》PDF：工作台顶栏一键生成，JeecgBoot 新增 `GET /rehealth/insurance/v1/interventions/report-data`（复用 `rehealth:insurance:risk:view` 与负责关系范围），聚合在管/待行动/干预中/已改善四指标、风险分布、近 N 日风险迁移、近 28 天执行事实依从性漏斗、高风险优先行动清单、RHI/RDI 人群均值差与 RDI 贡献 Top 因素；官网 BFF 新增 `/api/insurer/interventions/report.pdf`，由 `backend/reporting/` ReportLab 包按模板样式渲染（容器安装 fonts-noto-cjk，新增 reportlab 依赖）。范围内存在 Mock 数据时封面强制标注“演练数据 · 不可作为真实改善结论”；收缩压/LDL-C/月均赔付未形成前后对比口径时输出“待复测口径/未接入”占位不伪造数据；演练快照默认不进入因素贡献与 RDI 差值统计（空表输出占位说明），`rehealth.insurance.report.include-mock=true` 仅限本地联调放开；报告只输出计数、均值与 subject_ref 编号并附医疗免责声明。口径详见 `backend/docs/保险干预依从性完整链路.md` 第 15 节。
- JeecgBoot 已增加通用机构计划版本核心和保险适配 API：草稿可编辑，发布版本内容冻结，再次修改必须克隆新草稿；计划级 `lock_version` 防止并发覆盖，发布/撤回会维护生效区间并取消旧版本未来任务实例。查看、草稿编辑和发布分别使用 `rehealth:insurance:care-plan:view/manage/publish`，保险计划禁止诊断、用药和治疗类项目。迁移 `V20260819_1` 建立 5 张带注释的版本表，`V20260819_2` 增加不可变执行事实；App 聚合接口按生效版本展开 `daily`、`weekly`、`once` 任务并返回 28 日到期任务依从性。本地 `LOCAL_VERSIONED_CARE_PLAN_QA` 脚本可复用 36 个保险服务对象验证计划、版本、项目、任务实例及审计；医疗机构适配器仍待接入。
- 投保人风险分层已支持在 JeecgBoot 当前租户/负责人范围内按保单渠道和档案年龄过滤，官网可按相同条件导出最多 10000 条 CSV；页面已取消批量激励的多选、按钮和弹窗。服务端批量行动接口仍保留给受控流程，并继续执行管理权限、负责人范围、单事务回滚和审计约束。
- 已建立细分角色模板：查看员、分析员、运营员和审计员；本地 `admin` 仅用于验收授权，不替代正式账号配置。
- 已实现研究项目、不可变快照、持久化异步任务、PSM 结果审核、RWE 报告审核/Word 导出，以及不可变结算包的提交、审批、退回和重算状态机。
- RWE 默认读取 `docs/ReHealth_PSM_RWE_Report_Draft_V0.1.docx`；FastAPI 不直连数据库，PSM 输入和结果均通过 JeecgBoot API 持久化。
- App 已有保险计划绑定兼容链路和版本化机构计划聚合链路；归因页“个性化干预计划”优先展示当前机构、版本、28 日依从性与今日任务，并提供完成、部分完成、稍后和不适用反馈。反馈先写入 Room v19 durable queue，再按稳定 `occurrence_id` 幂等上传；界面监听具体队列记录，成功显示“已同步”，临时失败自动退避重试，永久拒绝或 10 次重试耗尽显示失败而非长期“正在同步”。服务端按到期任务权重计算，完成 100%、部分 50%、跳过 0%、不适用排除。绑定/撤回授权 UI 仍待完成。
- JeecgBoot 已提供认证的 `POST /rehealth/mobile/rhi/daily-snapshot` 和 `POST /rehealth/mobile/rdi/daily-snapshot`，均校验请求用户与登录用户一致并按用户/日期幂等保存日级聚合结果；RDI 另保存不含本地化证据文本的结构化贡献。APP 通用干预反馈只保留在个人计划链路，保险机构反馈必须按具体 `bindingId + planItemId` 上传，避免同一 APP 用户的反馈被复制给所有服务机构。
- 保险租户隔离已补齐多机构共享 APP 用户场景：成员部门调整只删除当前租户拥有的部门关系；租户专用角色优先于平台角色；APP 用户不进入后台机构成员目录，计划绑定、当前计划和反馈实时复核服务关系、租户、保单和授权状态，并按 `tenant_id` 隔离读取；任一机构关系失效都只阻断该机构绑定。
- 本地 `LOCAL_MULTI_INSURER_QA` 已提供 3 个合成保险租户、各 2 个业务部门、分层保险角色、待接受邀请和跨 3 租户共享审计账号的幂等种子，用于验证官网成员管理及 Jeecg 租户隔离；默认 `admin` 会加入这些 QA 租户、关联各机构根部门但保留原默认登录租户，需在 Jeecg 中切换到 `9101`–`9103` 后查看对应部门；种子会拒绝任何测试机构成员缺少当前租户有效部门的结果，固定测试编号不得用于 staging/production。
- 本地 `LOCAL_MULTI_INSURER_APP_QA` 已在上述 3 家机构上提供 14 个全局 APP 账号、36 条保险服务关系和 120 条员工负责关系；每家机构工作台有 12 位负责对象，四种状态各 3 位，每位详情至少包含 30 个风险点、7 个 RHI 点、7 个明确标记为 Mock 的 RDI 点、3 个 RDI 贡献、4 个 Factor16、3 个计划项、3 条 APP 反馈和 3 条人工行动，每条关系另有 118 天测量、睡眠、活动和饮食全链路数据。Factor16 和干预计划按血压、血脂、睡眠运动、代谢四类画像生成不同因素、实测值和行动标题，避免所有测试对象展示同一套字段。跨机构服务用户复用同一全局 APP 身份，业务关系、计划、反馈和员工范围仍按租户隔离；所有数据幂等、合成、非临床，密码统一为 `123456`。为覆盖本地 UI 的风险分布与改善状态，风险及指定改善组归因使用显式 `local_qa_fixture` 非 Mock 口径；机构、人员、产品、计划等业务展示字段使用自然业务文案，不附加“测试”“合成”或 `[LOCAL QA]`，但内部仍保留非模型制品名、`source_system`、`synthetic=true` 和 `clinicalUseAllowed=false`，禁止进入预发布或生产。APP 用户不加入 `sys_user_tenant`，风险看板、列表和详情从 `rehealth_insurance_subject` 识别服务用户，并对机构管理员、部门经理、分析员、运营员、查看员和审计员统一执行“保险角色 + 负责关系”SQL 范围过滤。
- 保险机构员工与平台 APP 用户的匹配、多机构服务、后台角色、负责人范围及团体客户员工场景已形成持续分析文档；目标模型明确投保人无需匿名，机构员工只使用 WEB 后台，所有角色均可读取其负责用户的全部业务数据、只在操作权限上区分。保险阶段确认优先复用 `sys_tenant/sys_user_tenant/sys_user_role`、`rehealth_insurance_subject`、`rehealth_insurance_subject_manager` 和现有审计表，不预建通用服务或跨领域负责人表。保险移动接口已从 `sys_user_tenant` 后台成员校验切换为有效服务关系校验；后台负责用户详情与负责人目标角色继续沿用现有保险工作台权限链路。
- 本地真实 MySQL 已验证幂等重放、错误密码、伪造租户头和跨租户 `403`。正式发布前仍需确定真实理赔来源，并以两个正式租户、最小权限业务账号和生产级 PSM 数据量复验。

## 2026-08-05 云米云端手表接入

- 后端已增加 `/rehealth/mobile/viomi/bind` 与 `/viomi/sync`，支持 S8、S9、GS20、GS17、A67、K9L 共用的 IMEI 验证和历史拉取流程。
- 心率、血压、血氧先经硬件入库端口持久化，再返回 Android 写入 Room；云端来源不会被 App 重复上传。
- App 已增加 `VIOMI_CLOUD` provider、产品目录与 IMEI 绑定 UI；生产包允许选择真实设备产品。
- Debug 与 Release 的正式连接选择统一收敛为“HBand”和“云米（IMEI 云端）”；
  两种构建默认 HBand，旧 MRD/RWFit 保存选择升级后迁移到 HBand，已有云米绑定保持不变。
- 绑定成功自动执行首次 31 天回填，后续按设备最新记录以 2 天重叠窗口增量同步；数据页仅展示已支持的心率、血氧、血压。
- Room v15 为测量增加用户与设备作用域；Room v16 将相同作用域扩展到睡眠、活动和信号/ECG；Room v17 增加按登录用户隔离、带 `is_mock` 与模型版本的 PIAS 展示缓存。HBand/MRD/RWFit 新采集及认证云端回填均写当前用户，UI、RHI/RDI、历史和上传按用户读取；14→15、15→16 与 16→17 迁移均保留既有数据。
- 真实联调仍需注入 `REHEALTH_VIOMI_APP_ID`、`REHEALTH_VIOMI_APP_KEY` 和 `REHEALTH_VIOMI_USER_ID`。

## 发布结论

当前 MVP 发布状态：**BLOCKED**。

主要阻塞项：

1. 物理 MRD/RWFit 戒指及 HBand 手表/手环与 Android 13+ 真机的扫描、重连、锁屏长时间采集、功耗和准确性 QA 尚未完成；HBand 已开始首次真机联调，完整重装后的连接验证仍待完成。
2. Android 运行时端到端证据仍需覆盖登录、采集、离线队列、遥测上传、风险评估和反馈回传。
3. 签名 Release APK 的真实设备运行时 logcat、权限、隐私和真实 HTTPS 全链路仍需验收。

2026-08-11 已将当前 `1.0.0 (versionCode 1)` 签名 Release APK 发布到睿禾健康官网，
首页行动按钮已由“了解小禾灵”改为“下载小禾灵”，公开下载地址为
`https://ruihehealth.cn/downloads/xiaoheling-1.0.0.apk`。公网响应已验证为 HTTP 200，文件大小为
`20661106` 字节，SHA-256 为
`DD3883823310575720C6AC9E468C04FDBE4E638E99B4323F248C4949A83A7138`。
官网桌面端下载卡片同时展示“手机扫码下载”二维码，二维码内容为上述 HTTPS APK 直链；
移动端保留直接下载按钮。公网二维码 PNG 已完成反向解码校验。
该记录仅表示分发入口可用，不解除上述物理设备、运行时和隐私验收阻塞。

2026-08-04 发布整理已完成 Release 源集门禁：`testDebugUnitTest`、R8、Lint Vital 和
`assembleRelease` 在显式 HTTPS 联调地址下通过；Mock 商品资源、设备演练 UI、
`synthetic_qa`、Debug Factor16 版本、占位域名和 API Key 样式值均未进入 Release APK，
Manifest 禁止 cleartext，所有模拟开关为 `false`。完整 `lintRelease` 发现并移除了未使用的
`QUERY_ALL_PACKAGES` 与尚未接线的 Health Connect 写权限，修正后已通过。该阶段的 unsigned
产物仅用于边界审计，已由下述正式签名产物取代。

2026-08-06 已按产品要求重新完成 `1.0.0 (versionCode 1)` 正式签名构建。
`testDebugUnitTest`、`verifyPublishConfiguration`、`lintRelease`、R8、`bundleRelease` 与
`assembleRelease` 均通过。签名 APK SHA-256 为
`5EC3E54093FBB5F842ECF34ACC8111E33F3589C42747FFAF9DCCD1C945E40E40`，签名 AAB SHA-256 为
`6137E651B7925941B2F7ADB1AE86E3A725F6E6EB0A15D31E7E7F9BDD0ABBF869`；APK 使用既有批准证书的
v2 签名。Release APK 内仅包含 HBand 与 Viomi Cloud 商品目录，不包含 Debug 商品目录。
MuMu（API 35）中的 `versionCode 2` 应用及本地数据已先卸载，再全新安装该 APK；安装成功，
包信息显示 `versionName=1.0.0`、`versionCode=1`，并已成功启动账号登录页。设备选择页和
物理 MT116 连接仍需登录后的人工真机验收。

2026-08-05 已完成 `1.0.1 (versionCode 2)` 正式签名构建：Debug/Release 连接选择仅展示
HBand MT116 蓝牙与云米 IMEI 云端，Release 默认 HBand，旧 MRD/RWFit 保存选择迁移到 HBand。
`testDebugUnitTest`、`verifyPublishConfiguration`、`lintRelease`、R8、`bundleRelease` 与
`assembleRelease` 均通过。签名 APK SHA-256 为
`6D9F4C28BAED5F3614D3745CEBAC770FC240A1EC16A8DB41EDE1A0AB62B0728D`，签名 AAB SHA-256 为
`3437A437BCDB5A86978D8D3DABC352855DF74A924A2D11555BB22F0B617C1EFC`；APK 仅使用批准上传证书的
v2 签名，证书 SHA-256 与既有批准指纹一致。Release APK 内商品目录只含 HBand 与 Viomi Cloud，
不含 Debug 增量目录。
MuMu（API 35）已从同证书 `1.0.0 (1)` 覆盖安装到 `1.0.1 (2)` 并成功启动登录页；
设备选择页仍需登录后的人工点击验收，物理 MT116 连接继续保持发布阻塞。

2026-08-04 已在仓库外创建 RSA 4096 位 PKCS12 Android Upload Key，并把仓库默认 Release
地址确认为 `https://rehealth.youngjimmy.store/jeecg-boot/`。上传证书 SHA-256 为
`84:56:D2:47:A4:9E:A4:71:9B:95:A0:9D:AD:AB:7C:83:0F:1E:1C:74:D8:E3:22:A0:6D:BB:53:D6:A2:BA:C9:75`；
keystore 和 DPAPI 凭据不进入 Git。`testDebugUnitTest`、`verifyPublishConfiguration`、
`lintRelease`、R8、`bundleRelease` 与 `assembleRelease` 已通过；签名 APK SHA-256 为
`295CE48A64D6FB37FF95B40D3D0E09374B20E000E79EB6C11501ACECAD060845`，签名 AAB SHA-256 为
`F02CE90E0713585C52FA9EEE4DE568565CA34D664BB86E4A6B0FB4ACEC1C9A9E`。MuMu 已强制卸载旧包、
安装并启动 `1.0.0 (versionCode 1)` 正式签名 APK，系统未标记 debuggable且可见页面无 Debug
入口。生产 API 路径保持 HTTPS 并返回预期 200/401；站点根路径的文档跳转仍生成 HTTP URL，
虽不影响 App API 调用，仍应在网关补齐可信 `X-Forwarded-Proto`/HTTPS 重定向后再完成公网验收。
Play Console 内测、物理设备与完整线上闭环验收仍保持发布阻塞。

## 已实现能力

2026-08-09 已补齐官网管理后台与 App 后端的最小安全只读连接：JeecgBoot 新增
`/rehealth/admin/v1/patients` 分页/搜索/风险等级筛选和患者详情，使用标准登录令牌、
`rehealth:admin:patient:view` 权限并校验当前管理员的活动租户成员关系。列表只读取当前租户内
存在类型化患者档案的用户，机构员工不会作为患者返回；同时批量读取 `software_db` 的最新 CVD
风险和干预计划，不逐用户访问硬件库；详情在目标成员校验
后仅调用一次 Device Service。由于软件档案/风险表暂未携带租户列，多活动租户用户会被
fail-closed 排除。Device Service 健康摘要的每条 TimescaleDB 查询均同时限定 `tenant_id`
与 `user_id`，并返回 `provenance` / `isSynthetic`；`LOCAL_TEST_SEED`、`ring_sim`、mock、demo、
sample 和 synthetic 来源仅在风险、RHI/RDI、Factor16 和干预计划分别明确标记为 Mock 时作为
测试预览展示；只有非空且全部属于已登记真实设备来源的详情才是 `verified_real`，空或未知来源
保持 `unknown` 并清除风险、指数和干预结果。测试预览不得进入临床统计或作为医疗建议。
凭据缺失或 Device Service 不可用时详情返回 503。列表逐条标记 `provenanceStatus=unknown`，BFF
不得将 unknown 记录计入临床风险统计。Compose 使用的 `jeecg-system-cloud-start` JAR 已包含并
启用权限 Flyway 迁移，但未授权任何默认角色。返回 DTO 不含手机号、邮箱和账号名，旧全库
`/rehealth/admin/v1/users` 已禁用。RHI 云端日快照端点仍未实现，本次未改变该状态。

| 范围 | 当前实现 |
| --- | --- |
| Android | 单一有效设备 Provider 路由；Release 只注册 HBand/Viomi Cloud，正式选择只展示 HBand MT116 蓝牙和云米 IMEI 云端，默认 HBand 并迁移旧 MRD/RWFit 选择；Debug 保留 MRD/RWFit/Mock 工程入口。已接入真实 SDK/BLE、云米 IMEI 绑定、Room、本地优先、Foreground Service、WorkManager、CVD 16 特征、认证感知上传队列及风险/干预/反馈 UI。HBand 已按能力接入心率、步数/活动、睡眠、血氧、HRV、血压、血糖、压力、MET、ECG、血液/身体成分与设备设置；MT116 的 HRV/压力优先走一键体检或真实历史，MET 只读真实历史，体温已移除，完整真机准确性仍待验收。 |
| Device Service | 遥测校验、TimescaleDB 持久化、幂等批次、Transactional Outbox、Kafka 发布；`telemetry-v2` 新增饮食行为记录，并向受信 Jeecg 调用提供租户/用户/自然日隔离的今日行为与近 7 日描述性变化 |
| JeecgBoot | 登录与权限、用户/设备绑定、结构化档案/访谈/干预/行为业务数据、风险/干预/反馈编排、LangChain4j 健康问答、视觉食物/OCR 和结构化生活方式干预、安全策略、用户/租户隔离会话历史和 software_db；健康问答个体化工具仅按认证用户/租户有界聚合档案、临床输入、风险/RHI/RDI、Device Service 行为、干预与反馈；公司官网本地联调已增加独立 `WEB` 登录客户端，复用现有用户/租户/角色并与 PC/APP 单点会话隔离，官网 BFF 只在服务端持有 Jeecg Token；注册短信已切换到独立阿里云号码认证服务 `Dypnsapi`，使用赠送登录/注册模板 `100001`，由 `SendSmsVerifyCode` 生成 6 位/5 分钟验证码并由 `CheckSmsVerifyCode` 云端核验，Redis 只保存发送会话、60 秒冷却、集群频控和注册锁，缺配置失败关闭；真实发送仍待 RAM 凭据和赠送签名到位后验收；每次生成干预都重新读取权威画像、最新访谈/风险和 Device Service 行为上下文，不采信客户端画像/风险；拍照分析只持久化验证后的结构化结果，不保存原图；模型证据继续保留版本化 JSON 快照 |
| model-service | CVD 风险评分、模型制品校验；旧干预生成仍保留作兼容路径；新增隔离的 `/v2/rhi/evaluate` research preview，提供 32 维确定性 RHI、五域、动量和可信度，明确不生成临床概率；旧健康助手接口保留为可配置回退 |
| PIAS | 独立服务提供个体归因；Android 不执行生产归因 |
| 部署 | Gateway、MySQL、TimescaleDB、Kafka、Redis、Nacos、Prometheus、Grafana 的 Compose 拓扑 |
| 真机联调通道 | `https://rehealth.youngjimmy.store`（SSH 反向隧道 + ECS nginx，Let's Encrypt SAN 证书，2026-07-29 端到端 200；备用 `rehealth.47.80.30.228.sslip.io`），Debug/Release 均可联调；见 `tools/dev-tunnel/README.md` |

HBand 的 HRV、压力、MET 页面策略已经按 MT116 实测收紧：HRV/压力仅通过一键体检或真实历史取得有效值，MET 仅通过真实设备历史取得有效值；HRV/MET 专用 SDK 能力仍保留在底层以便兼容与诊断，但产品页不触发 MET 实时命令。三项只有真实 Provider 的 HRV/MET 正值或 `1..100` 压力值才写入 Room 并显示，无有效值、越界值或模拟来源时隐藏卡片。

## 已验证边界

- Android 采集先写 Room，再创建上传任务；网络不可阻塞 BLE。
- 遥测上传不直接触发风险评分。
- 硬件时序数据归 Device Service/TimescaleDB，业务数据归 JeecgBoot/software_db。
- TimescaleDB V4 增加 `hardware_diet_record` hypertable；批次、饮食及 Outbox 在同一事务提交。结构化干预每次生成前重新读取基本健康信息、最近变化和今日行为，返回 1–5 条带类别、目标、时机、依据引用和优先级的保守行动。
- Android Room v11 增加用户隔离的 `diet_records` 和显式 10→11 迁移；归因页支持餐次、内容、热量及可选三大营养素录入，先本地保存再写 durable queue。没有真实绑定或网络时记录不会丢失，取得绑定后以稳定 `telemetry-v2 dietRecords` 批次补同步。
- CatBoost、SHAP、LLM 和生产归因不进入 Android APK。
- 生产和 staging 不允许把 Mock 结果伪装成真实模型结果。
- Android Release 源集不包含模拟戒指实现；远程风险失败不会生成本地模拟结果。
- `productCode` 只选择一个懒加载 Provider；绑定存于加密偏好且不迁移 Room，
  未绑定地址时后台采集不会使用固定 MAC 自动连接；RWFit SDK 类型不进入 UI、
  ViewModel 或 Room Entity；HBand SDK 类型同样被限制在 Gateway 文件内，未支持的指标不生成占位记录，
  ECG 波形只写本地 Room 且不进入云端上传；HBand SDK 疾病风险不作为诊断展示，
  新记录保存校准 mV 和结构化导联/采样元数据，旧整数记录保留并仅按相对幅值展示。
- Debug 与 Release 设备页均只向用户提供 HBand MT116 蓝牙与云米 IMEI 云端两种连接方式；Debug 另保留 Mock、MRD/RWFit 工程测试能力与演练入口。
  切换会先暂停采集、断开旧 Provider，且不会删除历史 `ring_*` 数据。
- 三个真实 Provider 的后台同步只重连已绑定地址且不做环境扫描；前后台操作共享
  路由互斥锁。HBand 恢复画像使用按用户哈希隔离的加密缓存，外部协程取消会断开 SDK。
- MySQL 8 staging 已有迁移、用户隔离、幂等和重启回读证据；生产容量与恢复仍待验证。
- Android 重新登录和进入个人页会刷新当前用户的类型化个人资料与最近健康问答，且不再受风险/干预接口失败影响；每个新登录令牌（以及有效会话的进程重启）会先通过认证 `GET /measurements/recent?limit=200` 幂等恢复当前用户的测量、睡眠和活动到 Room，同一客户端记录选最终累计值并触发本地 RHI 重算，失败不阻塞登录或 BLE；步数展示按本地自然日取累计最大值，睡眠数据页/个人页共用最终夜间记录口径；健康初识完成前先持久化 Room 队列，麦克风入口具备用途说明、运行时授权和拒绝后的设置引导。
- Android 归因页只读取今日已持久化干预，空计划由用户按钮显式生成并展示加载和失败状态；已有计划默认按 01–05 编号行动清单展开，显示 16 项健康输入说明、展开状态和整宽收起/展开按钮，不重复显示重新生成按钮。客户端兼容 snake_case/camelCase 计划响应。类型化档案字段保存后同步覆盖贡献因素展示并触发新一轮特征评估，经确认血压/血检保存同样触发重算。退出登录或未授权暂停会话由根导航直接返回登录页。
- 健康问答 Java 纵向链路已实现：可在 `model-service` 与 `langchain4j` 间配置切换，每轮装配类型化画像/访谈/风险/干预；个体化问题可调用无参数服务端工具，按认证用户/租户重新查询个人和临床档案、风险历史、RHI/RDI、设备行为摘要、结构化行为、干预、反馈与归因，分区故障独立降级。问答中明确自述的五项基本资料先合并入库再装配同轮画像，MySQL 会话与消息按用户+租户隔离，Android Room v7 本地先写并管理会话；后端仍只有最新会话恢复，没有列表/删除契约，真实 Provider 个体化回答和跨设备手工 QA 仍待执行。
- 拍照行为记录已完成系统相机、私有临时 URI、方向校正/缩放重编码、认证上传、Java LangChain4j 视觉分析、用户/租户隔离幂等落库及首页/数据页今日展示；有效 FOOD 结果会在拍照成功或今日行为刷新时以服务端行为 ID 幂等写入当前用户 Room 今日餐食并复用 `telemetry-v2 dietRecords` 离线队列，缺少有效热量时不伪造营养数据；餐食/RHI/RDI ViewModel 按账号分 key，退出登录清空测量、睡眠、活动、ECG、风险和档案内存状态。服务端按设备本地日查询，Android 再按本地自然日边界过滤；真实手机拍摄的食物/OCR 准确性与失败恢复仍待手工 QA。
- MIUI 相机返回早于私有文件完全写稳时，拍照读取现会等待文件大小稳定并直接从受控缓存路径解码；Android 14 真机仪器测试已覆盖延迟写入和 2400×1800 JPEG 的 1600 边界压缩，真实食物拍摄仍需用户手工确认。
- 拍照识别现使用独立于普通 API 的长超时：Android 最多等待 110 秒，JeecgBoot 单次视觉调用默认 75 秒且不自动重试；Provider 超时会显示“图片识别超时”而非误报网络断开。真实食物图片在修复后的端到端结果仍需真机复测。
- RHI v2 已完成研究规划、32 维 typed schema、确定性预览引擎、验证工具和 Android DTO/迁移映射；Android 本地 `rhi-deterministic-preview-2.2.0-android-lite` 已接入 Room 可穿戴数据、可信个人资料及“我的 > 健康档案”手填指标。Room v9/v10 以显式 8→9→10 迁移保存久坐、腰围、正式 VO₂max、HbA1c、eGFR、确认袖带血压和带日期医院血检；空白值不补正常值，无袖带戒指血压不进入 RHI。手填健康档案现为 Room-first，并通过稳定队列同步到 MySQL `rehealth_rhi_manual_health_input`，GET/PUT 按认证用户和 `updatedAt` 合并；这不改变 RHI 的研究预览属性，生产风险仍走 CVD-16。
- RHI 2.2.0 修正四处计算缺陷并落地日度持久化，未改动 UI：按
  LITE/STANDARD/CLINICAL 分级判定可信度分母（分级由实际提取到的证据决定，
  不区分手填或设备同步），消除 `total_cholesterol` 重复计数与纯可穿戴用户被
  化验项虚高分母压制的问题；MVPA 个人基线改用 7 日滚动总量对齐量纲；
  `steps_7d_mean` 恒除以 7，未佩戴日按零暴露计入；新增四类质量提醒
  （`activity_duration_missing` / `wear_time_incomplete` /
  `blood_pressure_unavailable` / `steps_all_zero`），仅解释可信度、不改分数。
  Room v14 以纯新增迁移 13→14 拆出 `rhi_daily_health_index` /
  `rhi_daily_domain_score` / `rhi_daily_feature_snapshot` /
  `rhi_data_quality_snapshot`，按 `(user_id, scored_on)` 重算即覆盖，未计分域存
  `NULL` 而非中性 50，持久化失败不阻断评分；`delta_7d` / `delta_28d` 改为固定
  回看窗。已通过 `:app:testDebugUnitTest`（含 21 项 RHI 用例）与
  `assembleDebug`；`:app:connectedDebugAndroidTest` 已在 MuMu（API 35 / x86_64）
  跑通全部 10 项仪器化用例，其中 13→14 由 `runMigrationsAndValidate` 校验建表
  SQL 与 Room 期望 schema 一致，`RhiSnapshotPersistenceTest` 以真实
  `RhiRepository` + 真实 Room 验证四张表确实被写入、重算覆盖而非追加、质量提醒
  落库、未登录时仍出分但不落库。覆盖安装后设备端实测 `user_version=14`、四表
  与 8 个索引就绪且无 SQLite 异常。云端日快照表与 JeecgBoot 公共路由仍未提供。
- RHI 上传侧（Android）已实现：本地算好并落库后，`RhiRepository.persist` 把当天
  快照投影为 `RhiDailySnapshotBatchDto`（`RhiSnapshotMapper.toUploadDto`，只含聚合
  输出、不含原始可穿戴序列），通过现有离线上传队列 `SyncRepository` 的
  `rhi_daily_snapshot` kind 入队，复用其 401 暂停、指数退避与死信逻辑；新增
  `RhiSnapshotUploadClient` 接口与 `AuthenticatedApiClient.uploadRhiSnapshot`
  实现，Retrofit 端点在 `ReHealthApi` / `ReHealthMobileApi` 声明为
  `POST /rehealth/mobile/rhi/daily-snapshot`（契约见 `backend/docs/MOBILE_API.md`）。
  端点尚未在 JeecgBoot 落库实现，故上传会收到 404/失败并进入死信，但不会崩溃，
  也不影响本地评分与持久化；后端实现后即可即通。未改动任何 UI。新增
  `RhiSnapshotPersistenceTest.refreshPeriod_enqueuesRhiSnapshotForUpload` 在 MuMu
  上以真实 `RhiRepository` + 真实 `SyncRepository` + 真实 Room 验证入队行为，5 项
  仪器化用例全过；`:app:testDebugUnitTest` 与 `assembleDebug` 均通过。
- 全量 Mock Debug 构建显式启用 `USE_FAKE_RING` 与 `SEED_FAKE_HEALTH_DATA` 时，
  118 天模拟戒指历史按当前登录账号幂等写入，当前日补齐血糖、MET、ECG、血液成分和
  身体成分；数据页仅在该构建中允许展示带模拟来源的高级指标。归因页明确标识为
  “Debug 模拟”的 PIAS 图表预览先写入 Room v17 `pias_attribution_cache` 再读取展示；
  普通 Debug 与 Release 不读取 `is_mock=1` 缓存，仍不把模拟数据冒充真实结果。
- Android 已保留独立本地 `RDI rdi-rule-1.0.1` 算法骨架：Room v8 通过显式
  7→8 迁移保存每日快照与贡献证据，但它不再驱动归因页。“健康改善得分”现由
  Android RHI Lite 透明引擎按所选 1/7/30/90 日窗口计算最后与第一个有效 RHI 的差值，
  因而展示本周期累计改善，折线展示同一窗口的 RHI 历史。右侧“RDI-16 风险指数”
  聚合相同窗口内已确认、已落库的 RDI-16 返回并显示为 `x/100`。下方个人风险趋势
  只以相同窗口的 RDI-16 历史绘制蓝色实线，不再以 PIAS 填充当前值或趋势。
  Android 已增加 RDI 原生 30 日反事实预测：在活动、睡眠、HRV 各至少 7 个有效日且
  存在明确活动/睡眠计划时，按所选 7/30/90 日个人模式构造“维持现状”和“执行计划”输入，逐日
  调用同一 RDI 引擎；所选周期 RDI 分作为水平的维持现状参考线，原生两臂差值形成计划轨迹，
  以第 30 日差值显示预计降低；95% 情景区间由近期个人波动的确定性
  敏感性扰动生成，不表示疾病概率置信区间。未来输入和分值不写入 Room，条件不足时仍显示
  暂不可用，且不以 PIAS 填充。趋势卡按所选 7/30/90 日窗口计算周期末与周期起点的原生
  RDI 因素贡献差，分别展示本周/本月/本季度风险变化贡献 Top 3；不再把周期平均风险负担
  误写成改善贡献，负值明确标为降低风险、正值明确标为增加风险，也不再
  把输入完整性系数显示成“可信度 100%”，改用充分/一般/有限的定性数据依据等级。
  图表中的蓝色实际线、两条情景线和灰色 95% 情景区间从所选周期最左端的第一个真实
  RDI 点开始，共用整段横轴，允许实际线与情景线重合；底部数值不受图表对齐影响。
  页面明确情景模拟不代表未来疾病发生概率。
  模型页采用固定端侧学习视觉稿，不参与实际风险计算，也未把 CVD 16 项迁入。
  RDI 骨架不覆盖 CVD-16 风险历史，不把无袖带血压、缺失血检或跨设备
  HRV 当正式贡献；手工餐食录入和拍照行为记录已实现，有效 FOOD 拍照结果会进入用户隔离的今日餐食及结构化遥测队列；医院报告 OCR 自动入档仍未实现。
- Android 数据页已移除硬编码健康指数 `87`：风险卡标为 RDI-16，复用既有
  16 特征评估接口且只展示真实、有限、范围有效、非 Mock 的云端结果，不改变
  原特征提取规则；健康指数圆环展示 RHI-100；今日取当前自然日有效 RHI，7 日取近 7 个自然日有效 RHI 稳健中位数（至少 3 个有效日），
  30/90 日取有效日稳健中位数，缺少数据时保持积累状态。
- 归因页 16 项已与 RDI16 解耦：model-service 额外返回
  `factor16-rule-v1.0.0` 规则贡献和血压/血检 80/20 分量，Android 展示同次
  送评估向量的真实字段值；经确认的 3–7 日上臂袖带均值和带日期医院报告
  由 Room v10 入口提供，无袖带设备血压及未确认血检保持缺失。控制支持趋势
  尚无可验证输入时 20% 明确为 0，不伪造临床值。每项展开区只显示字段解释和
  保守固定建议，不展示来源、规则版本、规则贡献说明或 80/20 技术分量；
  建议不改变规则贡献，也不作为服务端干预计划。

## 当前仓库治理决定

- `backend/jeecgboot-vue3` 保留，作为 JeecgBoot 管理前端。
- `jeecg-boot-module-airag` 保留，不在本轮清理范围。
- `jeecg-module-demo`、`jeecg-demo-cloud-start` 与 `jeecg-cloud-test` 已确认不含 ReHealth 用途并移除。
- Git 历史不重写；已删除内容仍可从历史 commit 恢复。
- 本地代理状态、构建产物、虚拟环境、APK、截图和下载工具不进入 Git。

## 下一验收顺序

1. 确定真实保单/理赔数据来源与字段字典，用两个独立保险租户和四类最小权限账号复跑导入、PSM、RWE、结算及越权验收。
2. Docker 引擎恢复后补跑 Device Service 的 TimescaleDB/Testcontainers 集成测试，重点验证 V4 饮食 hypertable、压缩/保留策略和混合批次事务回滚。
3. 在发布环境挂载已审核模型制品并复核真实模型门禁。
4. 使用包含完整 JieLi/Nordic/JNI 依赖的 APK 完成 HBand 连接与 ECG 实时/历史波形复测，再完成 MRD/RWFit/HBand 与 Android 运行时端到端 QA。
5. 完成签名 Release APK 和真实部署环境验收。

## 历史证据

- 阶段验收快照：`docs/archive/acceptance/`
- G3 静态隐私审计：`docs/archive/qa/G3_PRIVACY_AUDIT_2026-07-20.md`
- 当前接口与行为以根 `README.md` 的文档索引所列契约为准。
