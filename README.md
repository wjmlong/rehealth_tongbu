# ReHealth AI / 睿禾健康

ReHealth 是面向可穿戴设备和健康干预场景的软硬件一体化系统。当前 MVP
正式客户端以 HBand MT116 蓝牙设备和云米云端手表为用户可选接入，完成从设备采集、本地持久化、离线上传、
云端时序存储，到 CVD 风险评分、干预建议和用户反馈的闭环。

本文档是仓库级项目入口和结构说明。具体接口、数据契约、部署细节和当前
验收状态，以“文档索引”中列出的专项文档为准。

## 1. 项目目标

当前主链路：

```text
登录与健康访谈
  -> 按 productCode 绑定单一可穿戴设备
  -> BLE 前台/后台采集
  -> Room 本地持久化
  -> 本地上传队列
  -> Gateway / Device Service
  -> TimescaleDB + Transactional Outbox
  -> CVD 16 维特征与模型评分
  -> 干预建议
  -> 用户反馈与风险趋势
```

云米 S8/S9/GS20/GS17/A67/K9L 使用云端拉取链路。App 以 IMEI 绑定，JeecgBoot
负责厂商认证与绑定归属，先将心率、血氧、血压持久化再返回 App 写入 Room。厂商上报
与拉取共用遥测契约，签名切流后经 Device Service 写 TimescaleDB 和 Outbox。首次绑定
回填最多 31 天，后续增量同步；Room v15 隔离测量，Room v16 将相同的登录用户/设备归属扩展到睡眠、活动和信号/ECG，Room v17 增加按登录用户隔离的 PIAS 展示缓存，Room v18 将保险干预反馈队列按登录用户、保险租户、计划绑定和计划项隔离，Room v19 再为版本化机构计划反馈增加稳定 `occurrence_id`；旧的无归属行保留但不向其他账号展示。

Android 按 `productCode` 选择单一有效 Provider，Release 只注册 HBand 和 Viomi Cloud；
MRD/RWFit 仅保留在 Debug 工程测试目录。HBand 已完成
隔离 Provider 并进入真机联调，已按设备能力接入心率、步数/活动、睡眠、血氧、HRV、血压、
血糖、压力、MET、ECG、血液成分和身体成分的测量或历史同步，并接入血糖校准与经期设置；
固定 SDK 仍保留 HRV/MET 专用 API 及其双能力位识别，但 `RH-HB-E01` 产品流程按 MT116
真机证据将 HRV/压力优先路由到一键体检或真实历史，MET 只读取真实设备历史。三项只有
真实 Provider 返回有效正值时才写 Room 并显示；MET 不提供实时测量按钮，空值、零值、越界值
和模拟来源直接隐藏。MT116 三项专用命令返回全零 `unknown action` 的证据作为该策略的回归基线；
HBand 体温因当前真机验证不通过，已从 `RH-HB-E01` 商品能力和数据页移除；MT116 已加入
该商品的扫描优先提示，能力判定合并新版分包报告，并由 2 号能力包优先确认 ECG；
采购设备的完整连接、能力与数据验收仍待完成。当前不支持多设备同时连接或数据融合。
HBand ECG 已补齐与固定 SDK 匹配的四 ABI 原生库，实时 ADC 按设备增益换算为 mV；Android Room v5
保存导联、采样/绘制频率、时长、校准方式、平均心率和接触质量，并提供实时及本机历史单导联波形详情。
ECG 和身体成分在下发设备测量命令前先展示电极接触与稳定姿势说明，用户确认后才开始测量。
SDK 疾病风险不作为诊断展示，界面明确标注仅供健康参考、不能替代医疗诊断。
Debug 与 Release 的用户选择器都只展示“HBand”和“云米（IMEI 云端）”；Mock 与旧 MRD/RWFit
工程测试入口只存在于 Debug。两种构建首次安装都默认 HBand，覆盖安装时旧 MRD/RWFit 选择会迁移到 HBand。
后台恢复只重连加密保存的当前绑定；HBand 所需四项真实画像使用按用户哈希隔离的
加密缓存，不使 BLE 采集依赖网络。用户可将 HBand 主动测量设为 3–60 分钟（默认 5 分钟），
将独立遥测上传设为 30–1440 分钟（默认 2 小时）；每轮先写 Room v19 并耐久入队。
云米主动测量由 JeecgBoot 持久计划调度，App 不持有供应商凭据或命令码。
Android 在重新登录和进入个人页时按当前用户读取类型化个人资料及最近健康问答；这些读取与
风险/干预服务解耦，退出后清除上一用户的内存资料。健康问答用户消息先写按用户隔离的
Room v8 本地库（v7 会话/消息表及可空的设备睡眠总时长），再调用服务端并由 `software_db` 保存完整会话；
Android 同时发送 IANA 时区。问答中明确自述的姓名、性别、年龄、身高和体重由 JeecgBoot 合并写入
类型化个人档案，并在同轮回复中确认更新字段；麦克风语音入口按需解释并申请权限，应用不保存录音。
新注册账号的健康初始问答状态按账号隔离，既有账号登录不重复提示；每次认证创建新的活动健康
对话，历史仍按账号保留。数据页默认今日，跨午夜睡眠按结束日统计；HBand 优先展示 SDK 的
`allSleepTime`，不会把起止跨度或清醒时长计为实际睡眠；同一晚的累积回调按结束日只取最终
有效记录，数据页与“我的”页共用相同的夜间选择规则，周期睡眠只平均每天最终值。步数按本地
自然日保留手表累计值的最大值，避免把本地采集和登录云端回填的同一天记录重复相加。周期健康指数仅聚合已确认的
每日真实风险结果。
注册短信在本地可通过 `JEECG_SMS_DEV_MODE=true` 使用固定测试码；生产由 JeecgBoot 独立调用阿里云
号码认证服务 `Dypnsapi`：`SendSmsVerifyCode` 使用赠送登录/注册模板 `100001`、
`{"code":"##code##","min":"5"}` 让云端生成 6 位验证码，注册时再以
`CheckSmsVerifyCode` 的 `VerifyResult=PASS` 为唯一通过条件。RAM AccessKey 仅挂载在服务端，
Redis 只保存 5 分钟发送会话、60 秒冷却、集群频控和注册锁，不保存生产验证码明文；配置缺失时
失败关闭，也不复用 OSS 凭据或标准短信服务 `Dysmsapi` 的签名模板。具体部署入口见
`backend/deploy/rehealth/README.md`。
Android 同时支持微信登录（微信开放平台移动应用）：App 集成微信官方 SDK 拉起授权，把一次性
code 交给 JeecgBoot 的 `/rehealth/mobile/wechat/app-login`，服务端用仅存于服务端的 AppSecret
换 openid 并经 `sys_third_account`（`thirdType=wechat_app`）登录或自动注册，返回与 mLogin 同构的
`{token, userInfo}` 并复用同一登录后生命周期；AppSecret 不进入 APK，配置缺失失败关闭，BuildConfig
`WECHAT_APP_ID` 为空时登录页隐藏微信入口。微信新建账号手机号为空，App 强制进入绑定手机页
（复用注册短信频控与 Dypnsapi 校验，只写 `sys_user.phone`），绑定成功才进入主页，从而保证
导入被保人、分配保单等按手机号反查账号的既有链路对微信用户同样成立。方案与开放平台申请清单见
`docs/Android_App微信登录设计方案.md`。
公司官网本地联调使用独立 `POST /sys/webLogin`：复用现有 Jeecg 用户、租户、角色、失败锁定和
JWT 校验，但以 `WEB` 客户端类型签发令牌，单点登录缓存与管理 PC 端、Android APP 分离。
官网 FastAPI BFF 在服务端 Redis 保存 Jeecg Token，并只向浏览器设置 HttpOnly 会话 Cookie；
浏览器中的兼容 Token 仅用于 CSRF 校验。该本地阶段保留官网滑块交互，邮箱验证码和机构自主注册
尚未接入统一认证，不能作为生产人机校验或生产开户注册方案。
健康问答默认由 JeecgBoot Java LangChain4j 执行；身份类问题通过只绑定当前认证账号的资料工具读取。
个体化健康问题使用同样不接受 `userId`/`tenantId` 参数的服务端工具，按当前认证上下文有界读取档案、
访谈、临床手填项、风险及趋势、RHI/RDI、设备行为摘要、干预与反馈；原始信号不进入模型上下文，
单一数据源不可用只标记该分区缺失。`model-service` 对话接口仅保留为显式回滚。
首页拍照记录使用系统相机的应用私有临时文件，经客户端方向校正、缩放和重编码后上传到 JeecgBoot；
Java LangChain4j 调用独立的服务端视觉模型进行食物分析/OCR，仅把当前用户的结构化结果保存到
`software_db` 并展示在今日行为记录；有效 FOOD 结果同时以服务端行为 ID 幂等写入当前用户的
Room 今日餐食并进入既有离线上传队列，OCR/OTHER 不进入餐食。服务端按设备本地日查询，客户端
再次按本地自然日边界过滤；登录或页面刷新拉回的营养完整 FOOD 也会幂等回填餐食，避免拍照回调
中断后只剩行为记录。原始照片和模型凭据均不进入数据库或 APK。退出登录会清空用户健康
页面的内存状态，餐食、RHI/RDI 与问答 ViewModel 均按当前账号隔离。
Android 主界面底部一级导航收敛为 `首页 / 数据 / 洞察 / 我的`（端侧模型与隐私状态位于「我的 → 健康评估引擎与数据隐私」）；首页与数据页顶部常驻手表状态与电量胶囊栏，首页第一屏直接展示今日心率、血氧、步数与睡眠概览、主动式每日状态简报与微行动打卡，游客或云端评估/助手离线时保留手表连接、体征测量、本地指数与饮食记录闭环并展示温和引导；冷启动健康初识支持「稍后填写」跳过。数据页核心区突出生命体征与睡眠/活动，无创血糖及血液/身体成分估算项默认折叠，并支持心率、血氧、血压、睡眠与步数五大指标按日翻页、24h 曲线与 7 日趋势二级详情页；设备管理页提供 HBand 原生「查找手表」、自动监测/抬腕亮屏/久坐提醒等日常开关及国产 ROM 锁屏后台保活引导；个人中心按是否关联机构保单/专员动态折叠保险模块，提供本机健康数据 JSON 导出分享、二次确认数据清空、系统通知直达与关于弹窗。数据页的同步操作只在设备已连接（或可恢复连接）时执行日常增量同步；HBand 使用当前登录用户（或游客当前会话设备）、当前绑定设备和 `hband_wearable` 来源的至少两天重叠窗口，拉取睡眠、步数/活动以及心率、血氧、血压、体温、HRV、压力等日常体征历史，当日增量同步同样包含最近 `OriginHistory` 读取。`RealHBandSdkGateway` 已接入 GATT 真实断线监听与电量读取，意外掉线或回前台时按退避策略自动重连；风险特征读取只查询当前登录用户的 Room 数据。后台前台服务仅在用户从“我的 → 设备绑定 → 高级后台主动采样（可选）”显式启用后运行，Android 13+ 会先申请通知权限。风险/资料服务失败时保持不可用或既有已确认服务端结果，不再生成本地启发式风险或固定干预计划。

## 2. 系统架构

```mermaid
flowchart LR
    Ring["当前 productCode 对应的单一设备"] --> Android["Provider 路由 / Android BLE"]
    Android --> Room["Room 本地数据与上传队列"]
    Room --> Edge["Edge / Gateway"]

    Edge --> Device["Device Service"]
    Edge --> Jeecg["JeecgBoot ReHealth"]

    Device --> Timescale["TimescaleDB 硬件时序数据"]
    Device --> Outbox["Transactional Outbox"]
    Outbox --> Kafka["Kafka 遥测事件"]
    Kafka --> Projection["Jeecg 运营与质量投影"]

    Jeecg --> SoftwareDb["MySQL software_db"]
    Jeecg --> Model["model-service"]
    Jeecg --> Agent["LangChain4j 健康问答"]
    Model --> Risk["CatBoost / SHAP"]
    Jeecg --> PIAS["PIAS 归因服务"]
```

架构边界：

| 组件 | 主要职责 | 不应承担的职责 |
| --- | --- | --- |
| Android | BLE/厂商 SDK、Room、本地轻量特征、离线队列、用户交互 | CatBoost、SHAP、LLM、云端归因 |
| Gateway | 统一公网入口、路由、安全头处理、未来限流 | 业务数据持久化、模型推理 |
| Device Service | 硬件遥测与饮食行为校验、设备授权、TimescaleDB、Outbox、按租户/用户/自然日提供有界行为摘要 | 用户业务档案、模型推理 |
| JeecgBoot | 账号、租户、设备绑定、业务编排、LangChain4j 健康问答与结构化生活方式干预、后台权限、software_db | 直接拥有硬件时序库、运行 CatBoost/SHAP/归因模型 |
| model-service | CVD 风险、SHAP；保留旧干预与健康助手接口用于兼容/灰度回退 | 用户认证、设备接入、业务主数据、权威聊天历史 |
| PIAS | 生产个体归因 | Android 端计算、静默 Mock 回退 |
| rehealth-algorithms | 训练、仿真、算法研究及独立 PIAS 实现 | 患者移动端业务入口 |

## 3. 仓库结构

```text
rehealth_tongbu/
├─ Android-apk/                 Android Compose 客户端
│  ├─ app/src/main/java/com/rehealth/genie/
│  │  ├─ ring/                  可穿戴领域、BLE 仓库、MRD/RWFit/HBand 适配
│  │  ├─ ring/provider/         单一有效绑定、商品目录与 Provider 路由
│  │  ├─ ring/data/             Room 遥测实体与 DAO
│  │  ├─ service/               前台采集服务
│  │  ├─ work/                  WorkManager 上传与恢复任务
│  │  ├─ data/sync/             本地上传队列与反馈同步
│  │  ├─ features/              CVD 16 维特征提取
│  │  ├─ rdi/                   本地 RDI 透明规则、每日快照与证据
│  │  ├─ rhi/                   本地 RHI Lite 透明评分与周期聚合
│  │  ├─ network/               认证客户端、API 与 DTO
│  │  ├─ phm/                   风险/干预服务抽象
│  │  └─ ui/                    Compose 页面
│  └─ docs/                     Android 契约、同步计划和 QA 文档
│
├─ backend/
│  ├─ contracts/                公共 OpenAPI、遥测 Java 契约、事件 Schema、ADR
│  ├─ device-service/           独立硬件遥测接入服务
│  ├─ jeecg-boot/               JeecgBoot Java 后端
│  │  └─ jeecg-boot-module/
│  │     └─ jeecg-module-rehealth/  ReHealth 业务模块
│  ├─ jeecgboot-vue3/           JeecgBoot 管理前端
│  ├─ docs/                     后端架构、API、数据库与保险链路文档
│  ├─ deploy/rehealth/          Compose、Gateway、Kafka、TimescaleDB、监控
│  └─ qa/                       拓扑、迁移和发布门禁
│
├─ model-service/               FastAPI 模型与健康助手服务
│  ├─ app/                      API、模型加载、执行保护和安全策略
│  ├─ models/                   本地模型制品挂载位置
│  ├─ config/                   本地 ai-chat 示例配置（真实密钥不入库）
│  ├─ tests/                    Python 自动化测试
│  └─ docs/                     模型契约、制品和注册表文档
│
├─ rehealth-algorithms/         HealthAgent、PIAS、训练和算法研究
├─ sql/                         多数据库结构快照、初始化与测试数据（入口 `sql/README.md`）
├─ config/                      Jeecg 在线代码生成模板
├─ docs/                        管理层全景报告、保险侧整合文档（服务关系与扫码关联/保单与计划管理/运营与开户）、数据库迁移与种子脚本总览、待办与问题清单、本地凭据与密钥配置清单、App 微信登录设计方案、项目文档总览、云米接口测试等运营文档
├─ .agents/skills/              仓库级代理技能说明
├─ docs/archive/                历史验收与 QA 快照（只读参考）
├─ tools/                       仓库级源码辅助工具（不存放下载的工具链）
├─ STATUS.md                    当前实现与发布状态唯一入口
├─ ENGINEERING.md               MVP 工程实施总纲
├─ QA_TEST_PLAN.md              测试计划
└─ RELEASE_CHECKLIST.md         发布检查清单
```

公司官网（FastAPI BFF + 静态前端）位于独立仓库 `E:\code\RehealthCore_website`，
通过 `POST /sys/webLogin` 复用本仓库 JeecgBoot 的用户/租户/角色认证；其结构与运行方式见该仓库根 `README.md`。

## 4. 核心数据流

### 4.1 设备采集与本地优先

```text
productCode / 单一有效绑定
  -> ActiveRingRepository
  -> HBand SDK 或 Viomi Cloud（当前 productCode 对应的唯一 Provider）
  -> RingRepository
  -> 规范化测量、睡眠、活动记录
  -> Room
  -> durable upload queue
  -> WorkManager
```

必须先完成 Room 写入，再创建上传任务。网络或后端不可用不得阻塞 BLE 采集。

### 4.2 硬件遥测上传

公共路径保持稳定：

```text
POST /jeecg-boot/rehealth/mobile/measurements/batch
POST /jeecg-boot/rehealth/mobile/viomi/bind  (云米 IMEI 验证与用户绑定)
PUT  /jeecg-boot/rehealth/mobile/viomi/measurement-plan  (云米主动测量计划启停与间隔)
POST /jeecg-boot/rehealth/mobile/viomi/sync  (按时间窗拉取心率/血压/血氧并入库)
GET  /jeecg-boot/rehealth/mobile/measurements/recent
POST /jeecg-boot/rehealth/viomi/report        (云米/viomi 平台主动上报回调；JWT HS256 验签)
```

Android 在每次登录令牌建立后（以及持有有效会话的进程重启后）优先调用一次
`measurements/recent?limit=200`，校验返回用户归属并按稳定记录 ID 幂等回填测量、睡眠和活动到
Room；同一客户端睡眠/活动记录只保留最终累计结果，再刷新档案。回填成功会触发本地 RHI 重算；网络或硬件库查询失败不会阻塞登录、BLE
采集或后续重试。App 不直接连接数据库，数据库访问始终经过认证 API。

`/rehealth/viomi/report` 是手表厂商（云米 miwitracker）主动上报的回调端点：云米平台
先把数据发给自己的云，再按我们提供的回调地址（AppId/AppKey 鉴权）推送到本端点，
复用与手机 batch 同一条 `hardware` 落库链路。端点契约与字段映射见
`backend/docs/HARDWARE_INGEST_ARCHITECTURE.md` 的"Viomi Adapter"一节。

Gateway 在完成切换审批后把这两个路径路由到 Device Service。Device Service
校验批次、通过 JeecgBoot 确认用户/租户/设备绑定，并在一个 TimescaleDB
事务中写入：

1. 上传批次和幂等收据；
2. 规范化测量、睡眠、活动和质量事件；
3. 对账状态；
4. 待发布的 Outbox 事件。

只有数据库事务成功后，Android 才能把本地队列项标记为完成。

### 4.3 风险、干预与反馈

遥测上传不直接触发模型评分。当前标准路径是：

```text
Android Room
  -> HealthFeatureExtractor
  -> CVD 16 feature vector
  -> JeecgBoot /features/evaluate
  -> model-service /v1/cvd/risk/evaluate
  -> software_db 持久化风险结果
  -> POST JeecgBoot /interventions/generate
  -> 每次重新读取 software_db 画像/访谈/最新风险
  -> Device Service 读取 TimescaleDB 今日活动/睡眠/测量/饮食及近 7 日变化
  -> JeecgBoot LangChain4j 生成 1–5 条结构化保守行动
  -> software_db 持久化计划
  -> Android 本地反馈队列
  -> 通用计划反馈写入 JeecgBoot /interventions/{id}/feedback
  -> 保险计划项反馈按 bindingId 写入 /insurance/plans/{bindingId}/feedback
  -> 保险工作台按近 28 日完成次数 / 应完成次数加权汇总依从性
```

机构修改计划使用独立的版本化核心：草稿可编辑，发布后内容冻结；再次修改必须从最新发布版本
克隆新草稿，并用 `expected_lock_version` 防止并发覆盖。新版本按 `effective_at` 生效，旧版本在该
时间后的未执行任务实例会取消并排除。App 归因页的“个性化干预计划”优先展示当前有效机构计划、
机构和版本，并把 `daily`、`weekly`、`once` 规则展开为稳定任务实例；28 日依从性以已到期任务为
分母，以完成 100%、部分完成 50%、跳过 0%、不适用排除计算。旧 `insurance_plan_binding` 仅作为
既有保险计划兼容链路保留，不替代版本化机构计划。

保险侧用户服务关系一期（2026-08-25）已上线：官网“我的客户”页支持导入参保人、被保人池认领、
服务关系转移与责任链历史；App 保单绑定改为零输入一键绑定——`bindable-policies` 返回脱敏保单、
产品名与计划目录 `planName`，`bind` 可按保单 `default_plan_id` 自动选租户/保单/计划（用户只需勾选
同意授权），绑定后“我的”页展示“已加入的机构计划”与计划名称，并新增只读服务专员卡片
（`GET /rehealth/mobile/insurance/assignments/current`，不落 Room）。计划目录由
`GET/POST /rehealth/insurance/v1/plans` 维护（官网 BFF `/api/insurer/plans`），保单
`default_plan_id` 引用目录中的计划标识。

保险侧二期（2026-08-27）已上线：基础保单库重构为“一保单可多用户”（`policy_link` 关联表），
官网「我的客户」页支持新建/编辑/添加给用户/取消关联（BFF `/api/insurer/policies`，导入需
`rehealth:insurance:business:import`），取消关联为软取消并级联处理绑定状态；扫码关联上线——
员工 8 位 Base32 码 30 天有效 + 5 分钟一次性扫码会话，官网二维码弹窗可渲染/刷新/停用
（BFF `/api/insurer/assignments/qr-code*`），App 用 CameraX 扫码或手动输码建立服务关系，
已有专员时需二次确认换人且责任链保留；官网「我的客户」页团队视图按产品决定下线
（TEAM 数据范围保留）。

保险侧“干预改善工作台”详情复用同一个当前生效发布版本，并把版本化计划项目逐项展示在
“应该采取什么行动”；保险员工创建的人工行动作为独立补充行动展示并保留自己的状态与审计，
不会反向覆盖机构计划。计划项按 APP 最新反馈展示待反馈、部分完成、已完成、未完成或不适用，
人工行动按后台工作流展示待执行、执行中、已完成或已取消；人工行动状态不等于用户完成计划，
也不作为健康改善证据。列表中的当前干预优先使用未完成的人工行动，否则取机构计划首项；只有
不存在生效机构计划时，详情才回退到旧个人计划绑定。“执行后是否真的改善”只绘制最近 14 个
RHI 观察点并限制在卡片内，证据不足使用警示色。保险详情不透传原始 `latest_measurements`，而是
按已授权被保人的 `user_id` 从硬件库聚合最近心率、血氧、血压、步数、睡眠时长、活动时长与热量等
白名单指标，通过 `health_metrics` 返回且不包含设备 ID 或原始记录 ID；页面同时可用 RDI 结构化贡献
补足步数、睡眠或活动聚合证据。仍缺少对应值时显示相关指标即将上线，不在真实模式生成伪造健康
数据；本地 QA 种子值必须返回 `synthetic=true` 并显示“测试/合成数据”。改善判断改为三态证据结论：
真实非 Mock、历史基线达到 PIAS 返回门槛（生产默认至少 14 天）、干预执行至少 7 天、数据充分且
存在可计算效果信号时，根据效果方向显示“阶段性改善”或“暂未改善”；否则明确显示证据不足，
并逐项展示缺少的证据。该结论只用于当前健康管理观察期，不表示诊断、长期疗效或必然因果。

App 提交机构任务完成情况后继续先写 Room v19，再异步上传；归因页会监听对应队列记录并在服务端
持久化成功后显示“已同步”。临时网络失败进入有界退避，永久拒绝或 10 次重试耗尽进入
`dead_letter` 并显示失败，不再把重试或终止状态长期统称为“正在同步”。

饮食记录自 `telemetry-v2` 起作为 `dietRecords` 随本地持久化后的上传批次进入
TimescaleDB `hardware_diet_record`。干预生成忽略客户端提交的画像/风险上下文，
只信任当前认证用户的服务端数据，并将今日行为置于历史趋势之前；趋势仅作为描述性
证据，不解释为诊断或因果改善。

Android 进入归因页时只读取今日已持久化计划，不再在资料刷新中静默生成；用户通过
“生成个性化干预计划”明确触发服务端生成，并可看到加载与失败状态。客户端同时兼容
规范 snake_case 与既有 camelCase 干预响应。已有计划在归因页默认展开为 01–05 编号行动
清单，显示围绕 16 项健康输入的说明、展开状态和整宽收起/展开按钮；空计划仍保留显式
生成入口。健康档案核心字段更新后覆盖旧归因展示值，
档案或经确认的血压/血检保存会触发 CVD-16 重新评估。退出登录与 401 暂停会话由根导航
统一清理并直接返回登录页，不在主界面停留为“会话已过期”横幅。

RHI v2 当前以可回滚的 preview 链路接入，不替代既有临床风险链路。Android
默认在本地用 32 维可用子集计算 RHI；正式数据页和归因页不向用户暴露计算源切换。
开发验收仍可通过 JeecgBoot 远程复算：
`POST /rehealth/mobile/rhi/evaluate-series` 由 JeecgBoot 逐日调用
`model-service /v2/rhi/evaluate`，Android 不直连 model-service。该 preview
不把 RHI 当作疾病概率。Android 可在本地持久化并完成计算后，通过认证的
`POST /rehealth/mobile/rhi/daily-snapshot` 上传日级聚合快照，供保险干预工作台展示趋势；
服务端校验当前用户且不接收原始遥测。持续云端特征生产仍应由独立 Feature Pipeline
负责。算法规划见
`rehealth-algorithms/docs/RHI_V2_ALGORITHM_PLAN.md`。

Android 当前保留独立的本地 `RDI rdi-rule-1.0.1` 算法与持久化骨架，但它
不再驱动“健康改善得分”。归因页顶部改由 `RHI Lite
rhi-deterministic-preview-2.2.0-android-lite` 从 Room、经核对的健康档案
和当前用户资料计算 RHI-100；阈值曲线、适用域权重、可信度收缩和
`0.25/0.75` 平滑与 RHI v2 预览规范一致。Room v10 通过显式 8→9→10
迁移保存日均久坐、腰围、正式 VO₂max、HbA1c、eGFR、经确认上臂袖带
7 日血压和医院血检；「我的 → 健康档案」提供端侧零依赖「智能识别快填（免手敲）」，支持从系统剪贴板或粘贴文本离线提取医院化验单与家用血压计读数并跳过异常箭号和参考区间，提示用户核对后手动勾选确认。无法安全推导的字段保持缺失/中性而不填正常值，
戒指无袖带血压不进入 RHI。登录用户保存这些字段时先写 Room，再以稳定队列项调用
`PUT /rehealth/mobile/rhi/manual-inputs` 写入 MySQL；重新登录或打开健康档案时按
`updatedAt` 合并云端较新副本。
模型页采用固定的端侧学习视觉稿，仅调整展示层，不改变实际云端风险评分链路。
原 RDI 骨架可从 Room 的近
7/28 日活动、睡眠及满足同设备/有效天数要求的 HRV 生成近期可干预负荷，
将可信度直接乘入贡献，并对展示值做 `0.30/0.70` 平滑和普通日 `±3` 限幅。
数据不足时结果向 50 收缩或冻结上一有效展示值。登录用户完成 Room 写入后通过稳定队列调用
`POST /rehealth/mobile/rdi/daily-snapshot`，仅上传日级分数、状态、Mock 标记和结构化贡献；
服务端不接收原始遥测或本地化证据文本。它不覆盖 CVD-16 风险历史，也不从消费设备反推验证血压、LDL 或 HbA1c。Room v8
通过显式 7→8 迁移保存每日快照和逐因素证据；Room v9/v10 保存用户手填
RHI 指标和经核对的临床血压/血检值，所有空白字段仍为 `NULL`。
归因页“健康改善得分”显示最近有效 RHI 与 90 天窗口最早有效个人基准的
差值；覆盖不足 90 天时明确标为“最早有效基准”，不会伪装成 90 天数据。
同卡折线按 7/30/90 日选择展示真实 RHI 历史。右侧“风险指数”只读取已确认
RDI-16 返回的 `risk_score`，按 `risk_score × 100` 显示为 `x/100`，不读取
情景模拟返回作为当前风险。下方个人风险趋势以已落库 RDI-16 历史为深色
实线，维持现状/执行计划为珊瑚色/绿色虚线；接口返回有效上下界时再显示
淡灰色 95% 参考区间；不与 RHI 混算，并明确情景模拟不代表未来疾病发生概率。
个人风险趋势之后展示本地 Room RDI 快照生成的“近期风险影响分”和最多 3 项
可信贡献；该卡不替代上方 RDI-16 当前风险，也不改写情景模拟数据。
归因页下方 16 项贡献现使用独立的 `factor16-rule-v1.0.0` 服务端规则结果，
不是 RDI16，也不替代 CVD 风险概率或 PIAS 因果归因。风险模型原始
`feature_contributions` 仍保留用于模型审计；用户卡片读取
`factor_contributions`。血压与代谢卡执行 80% 经确认实测贡献 + 20%
控制支持趋势的展示拆分；尚无可验证纵向趋势时 20% 为 0，不补造血压或血检值。
每项展开区只显示基于同次送评估值的字段解释和保守固定建议；建议不参与贡献计算，
也不冒充服务端干预计划。展开区不展示来源、规则版本、规则贡献说明或 80/20 技术分量。
仅在 Debug 明确选择 Mock 设备、App 已尝试真实评估请求但服务端尚未返回完整
Factor16 字段或暂不可用时，App 使用同版透明规则补齐 16 项并标记
`factor16-rule-v1.0.0-debug-mock`；Release 实现固定禁用，完整服务端结果始终优先。
该 Debug 回放仍经本机加密档案、Room 临床输入与 Room 活动数据入口提取，
不会在贡献卡 UI 中直接硬编码字段。
已绑定当前账号的 Debug 全链路演练设备使用独立的 [模拟历史回放](Android-apk/README.md#全链路演练数据回放)。
该模式向服务端请求评估和归因，界面标明模拟数据，禁用上述本地贡献补齐。
数据页同样拆分为两条真实链路：风险卡以 RDI-16 名义展示既有 16 特征
评估接口的非 Mock 返回值（不另改特征提取规则），该值按风险百分比显示，
不得写成 0–100 的动态影响“分”，
健康指数圆环展示 RHI-100；“今日”读取当前自然日有效值，7/30/90 日分别读取所选自然日窗口的稳健中位数，最少需要 3/7/14 个有效日。

Debug 版仅在“我的 → 设备绑定”提供一次需二次确认的 50 岁男性全链路演练入口；
Release 对应工厂固定不可用。演练数据统一标记 `synthetic_qa`，先写 Room，再真实
执行设备绑定、`telemetry-v2` 持久化确认、RHI 本地/远程复算、30 日 RDI-16
评估和 PIAS 30 点情景预测。它不会在其他页面静默生成模拟数据。

未来若需要持续云端分析，应增加独立 Feature Pipeline 消费遥测持久化事件，
按事件中的批次/设备引用读取授权范围内的 TimescaleDB 数据，再生成版本化特征；
不要把原始健康值直接放入 Kafka 事件。

## 5. 数据存储边界

官网管理后台通过 JeecgBoot 只读聚合 API 接入现有 App 数据，不新增上传或存储链路：
`GET /rehealth/admin/v1/patients` 提供最大 100 条的租户内患者档案分页、关键词与
`high|medium|low` 风险筛选；`GET /rehealth/admin/v1/patients/{patientId}` 在再次确认
目标用户属于同一活动租户后，最多调用一次 Device Service 获取遥测摘要。由于档案和风险表
尚无租户列，具有其他活动租户成员关系的用户会被 fail-closed 排除；没有患者档案的机构员工
不会混入患者队列。两个端点均要求
标准 `X-Access-Token`、`X-Tenant-Id` 和 `rehealth:admin:patient:view` 权限，不返回手机号、
邮箱或账号名。遥测详情携带服务端生成的 `provenance` / `isSynthetic`；只有非空且全部命中
真实设备来源白名单的详情才标记 `verified_real`，空、混合未知或未识别来源保持 `unknown`。
`synthetic` 详情仅在风险、RHI/RDI 和最新干预计划也分别明确标记为 Mock 时返回对应测试预览、
结构化 Factor16 贡献和干预摘要，消费者必须显式标注“测试/合成”且不得计入临床风险统计或
作为医疗建议；来源与结果标记不匹配及
`unknown` 数据继续 fail-closed。生产/预发布需挂载 `REHEALTH_DEVICE_SERVICE_INTERNAL_TOKEN_FILE`，缺失
凭据或 Device Service 不可用时详情返回 503；Compose 实际运行的 Cloud JAR 内置并启用权限
Flyway 迁移，但不授予任何默认角色。
列表为避免逐用户调用 Device Service，逐条返回 `provenanceStatus=unknown`；官网统计不得将
unknown 记录计入临床风险。
旧 `/rehealth/admin/v1/users` 已禁用并返回 410 业务码。

保险风险分层使用独立的 `/rehealth/insurance/v1/insureds` 链路：所有查询先按当前保险租户和 `rehealth_insurance_subject_manager` 负责人关系收敛，再在数据库内应用风险等级、当前有效保单渠道和档案年龄条件。官网导出复用同一查询条件且最多 10000 条。风险分层页不提供批量激励的多选、按钮和弹窗；JeecgBoot 批量行动接口仍保留给受控业务流程，并继续以单事务处理最多 100 名负责用户及完整审计。

| 数据 | 权威存储 | 说明 |
| --- | --- | --- |
| Android 本地遥测和待上传任务 | Room | 本地优先、离线可用 |
| Android 每日 RDI 与贡献证据 | Room v8 + MySQL `rehealth_rdi_daily_snapshot` / `rehealth_rdi_contribution` | 本地计算后认证上传日级投影；不作为临床概率，机构读取仍经过服务关系、授权和负责人范围 |
| Android RHI 手填指标与已确认临床输入 | Room v9/v10 + MySQL `rehealth_rhi_manual_health_input` | 本地先写、按用户隔离、稳定队列重试；空白保存为 `NULL`，按客户端 `updatedAt` 防止旧副本覆盖新值 |
| Android RHI 每日聚合快照 | Room + MySQL `rehealth_rhi_daily_snapshot` | 本地计算和持久化后认证上传；按用户/日期幂等，不存原始遥测，供授权管理端趋势展示 |
| Android 手工饮食记录 | Room v11 | 先本地持久化，再通过 durable queue 以 `telemetry-v2 dietRecords` 上传；显式 10→11 迁移保留既有健康数据 |
| Android PIAS 展示缓存 | Room v17 | 按登录用户保存最新响应 JSON、模型版本与 `is_mock`；Mock 行只允许显式全量 Mock Debug 读取，不是云端权威归因结果 |
| Android 机构干预反馈队列 | Room v19 + MySQL `rehealth_insurance_intervention_feedback` / `rehealth_care_plan_execution` | 旧绑定反馈按登录用户、租户、绑定和计划项隔离；版本化机构计划另按稳定 `occurrence_id` 幂等上传，服务端以 28 日到期任务为分母计算权威依从性；不把通用反馈自动复制给所有机构 |
| 保险用户服务关系 | MySQL `rehealth_insurance_project` / `rehealth_insurance_enrollment` / `rehealth_insurance_user_assignment` / `rehealth_insurance_assignment_change_log` | 区间化负责人关系：换负责人=结束旧行+新建行+逐行日志，生成列唯一索引保证同一参与记录同一时刻至多一条活跃 PRIMARY；旧 `subject_manager` 幂等迁移为历史 |
| 保险计划目录 | MySQL `rehealth_insurance_plan_catalog` | 产品级计划名称目录（`tenant_id + plan_id` 唯一）；保单 `default_plan_id` 引用，App 绑定与官网计划目录展示 `planName` |
| 规范化硬件时序数据 | TimescaleDB | Device Service 独占写入和读取 |
| 用户、档案、绑定、风险、干预、反馈、健康问答历史 | MySQL `software_db` | JeecgBoot 业务权威；聊天按用户+租户隔离 |
| 遥测持久化/质量事件 | Kafka | 事件通知，不存原始健康值 |
| 模型制品 | 只读制品挂载 | model-service 校验签名/哈希后加载 |
| 原始 PPG/RRI | 当前禁止云端上传 | 未来必须经过同意、加密和保留策略评审 |

`software_db` 的核心可查询业务字段使用类型化列或明细表；完整 JSON 仅用于模型证据快照、版本化扩展和可重放队列载荷，不作为个人档案或访谈的唯一权威表示。

## 6. 主要开发与验证命令

### Android

```powershell
cd Android-apk
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
$env:REHEALTH_RELEASE_API_BASE_URL="https://api.example.com/jeecg-boot/"
.\gradlew.bat verifyReleaseConfiguration lintRelease assembleRelease
.\gradlew.bat verifyPublishConfiguration
```

Debug APK：`Android-apk/app/build/outputs/apk/debug/app-debug.apk`

Release 默认使用已批准的 `https://rehealth.youngjimmy.store/jeecg-boot/`，版本号可由本机或
CI 覆盖，签名材料必须从仓库外注入且不得进入 Git。Release 合并资源只包含
HBand 与 Viomi Cloud 两个正式 Provider，非生产遥测会被拒绝上传；
环境覆盖仍由 `verifyReleaseConfiguration` 校验。

### Device Service 与遥测契约

```powershell
mvn -f backend/contracts/telemetry/pom.xml test
mvn -f backend/device-service/pom.xml test
```

Device Service 的 TimescaleDB/Kafka 集成测试需要 Docker 和对应测试配置。

### JeecgBoot ReHealth 模块

```powershell
mvn -f backend/jeecg-boot/pom.xml -pl jeecg-boot-module/jeecg-module-rehealth -am -DskipTests=false test
```

### model-service

```powershell
cd model-service
python -m pip install -r requirements.txt
python -m pytest
```

### 契约与部署门禁

```powershell
python backend/contracts/scripts/validate_contracts.py
python backend/qa/rehealth_stack_gate.py topology `
  --compose backend/deploy/rehealth/docker-compose.yml `
  --profiles staging,production `
  --report topology.json
```

## 7. 安全与隐私原则

- 不在生产日志记录原始健康值、原始信号、token、手机号、BLE MAC 或直接标识符。
- Android 上传 SHA-256 地址摘要和稳定设备 ID，不上传原始 BLE MAC。
- 客户端不能通过请求体声明数据所有者；用户和租户来自可信认证上下文。
- 模型和健康助手凭据只存在于后端/model-service 运行时 secret 中。
- 医疗建议必须保守，不能声称诊断、处方或替代医生。
- Mock 输出必须显式携带 Mock 标记，生产和 staging 不允许静默回退。

## 8. 当前已知边界

- 真实 MRD 扫描、长时间重连、锁屏采集、功耗和测量准确性仍需要物理设备 QA。
- HBand 已开始真机联调；管理器和连接回调所需的 JieLi/Nordic 运行时依赖已补齐，
  心率、步数/活动、睡眠、血氧、HRV、血压、血糖、压力、MET、ECG、
  血液/身体成分及设备设置均受能力门控；
  ECG 波形只保存在本地；新 HBand 波形以校准 mV 和结构化导联/采样元数据保存，升级前旧记录保留为相对幅值，
  完整重装后的连接、认证、画像、能力、准确性与后台数据 QA 仍待完成。
- Android 已有 MRD/RWFit/HBand 单一有效 Provider 路由；RWFit 的具体型号、固件、HRV
  单位和长时间采集仍待真机确认；HBand 的扫描、认证、画像同步、数据准确性和后台
  稳定性仍待完整真机验证；不支持多设备同时连接或数据融合。
- 本地遥测、上传队列、RHI/RDI 与登录/个人/数据页面已按登录用户与设备隔离，`RingCloudRepository` 已实现 30 天增量分批上传与 `totalSleepMinutes` 回填保留；仍待完成物理设备长时间稳定性和端到端真机 QA。
- Kafka 当前主要承载持久化/质量事件和运营投影，云端连续 Feature Pipeline 尚未实现。
- 独立 IoT 设备直连所需的 MQTT、mTLS、设备证书、激活和吊销体系尚未实现。
- 生产容量、故障转移、备份恢复和长时间硬件压力测试仍需专项验收。

## 9. 文档索引

> **按主题分类导航（架构/接口/数据库/部署/测试）见 `docs/项目文档总览.md`**；
> 以下为完整平铺索引。

| 文档 | 用途 | 何时更新 |
| --- | --- | --- |
| `README.md` | 项目入口、结构、整体架构和开发命令 | 模块、主链路、基础设施、关键命令变化时 |
| `STATUS.md` | 当前实现、阻塞项和清理决策 | 验收结论、发布阻塞或关键清理决策变化时 |
| `docs/待办与问题清单_保险侧_App侧_后端_2026-08-27.md` | 保险侧/App 侧/后端待办、官网占位与已发现问题清单（跨两仓库） | 待办落地/关闭、新问题出现时 |
| `docs/本地凭据与密钥配置清单.md` | 本地密码/API Key 填写位置、现状与注意事项（跨两仓库） | 凭据位置、secret 文件清单或生产差异变化时 |
| `docs/Android_App微信登录设计方案.md` | App 微信登录技术方案与开放平台申请清单 | 微信授权、绑定手机流程或开放平台配置变化时 |
| `docs/项目文档总览.md` | 按架构/接口/数据库/部署/测试分类的文档导航 | 新增/移除规范文档或模块边界变化时 |
| `docs/跨机接力与山子看板协作指南.md` | 跨机交棒基线、4 份不入库本地资产核对、山子看板（`tools/shanzi-kanban/`）增量同步与 AI 接力口令 | 交棒基线、部署前置清单或看板同步脚本变化时 |
| `ENGINEERING.md` | MVP 原则、范围和工程路线 | 目标、边界、里程碑变化时 |
| `Android-apk/docs/REHEALTH_INTEGRATION_CONTRACT.md` | Android/Backend 正式接口契约 | 路径、认证、DTO、完成语义变化时 |
| `Android-apk/docs/D2_TELEMETRY_SYNC_PLAN.md` | 遥测同步状态和剩余 QA | 队列、重试、持久化确认、硬件 QA 变化时 |
| `Android-apk/docs/wearable/SDK_BASELINE.md` | 厂商 SDK、采购型号与能力证据基线 | SDK、型号、能力或厂商 Demo 证据变化时 |
| `Android-apk/docs/wearable/RWFIT_DEVICE_QA.md` | RWFit 真机安装、采集与证据清单 | RWFit 构建开关、指标映射或真机结果变化时 |
| `Android-apk/docs/wearable/HBAND_DEVICE_QA.md` | HBand 真机安装、认证、采集与证据清单 | HBand 构建开关、指标映射或真机结果变化时 |
| `backend/contracts/openapi/rehealth-mobile-v1.openapi.json` | 公共移动 API 机器可读契约 | 公共 API 字段或路径变化时 |
| `backend/contracts/openapi/rehealth-admin-v1.openapi.json` | 官网管理后台患者只读 API 契约 | 后台路径、权限、租户隔离、筛选或返回字段变化时 |
| `backend/docs/MOBILE_API.md` | 移动 API E1 行为、端点、软件库/遥测分离与 Android 客户端契约 | 移动端点、DTO、完成语义或 software_db 边界变化时 |
| `backend/docs/REHEALTH_BACKEND_API.md` | 后端模块边界、端点总览、官网/保险桥接与数据库拆分状态 | 模块边界、端点分组或数据源拆分变化时 |
| `backend/docs/CANONICAL_BACKEND_RISK_PATH.md` | 标准后端风险路径与退役旧路径 | 风险编排、ModelServiceClient 边界或退役路径变化时 |
| `backend/docs/HARDWARE_INGEST_ARCHITECTURE.md` | 硬件遥测接入、云米适配器与回调契约 | 遥测校验、TimescaleDB 写入、云米上报或原始信号策略变化时 |
| `backend/contracts/adrs/` | 跨服务架构决策 | 权威边界、消息系统、数据库或信任模型变化时 |
| `backend/contracts/INSURANCE_BUSINESS_API.md` | 保险数据导入、PSM、RWE、结算和 App 授权契约 | 保险 API、状态机、角色权限、隐私或幂等语义变化时 |
| `backend/contracts/INSURANCE_STAFF_APP_USER_MATCHING_ANALYSIS.md` | 保险员工、平台 APP 用户、多机构服务、后台角色、现有表复用和负责人匹配的持续分析 | 机构员工权限、APP 领域服务关系、后台角色、负责人范围、多机构服务或相关产品决策变化时 |
| `backend/docs/保险干预依从性完整链路.md` | 保险计划反馈从 APP 本地队列、服务端计分到工作台 28 天聚合的完整链路、当前口径和演进计划 | 反馈类型、依从性公式、统计窗口、任务分母、多源证据、多机构复用或展示语义变化时 |
| `backend/docs/REHEALTH_DB_SCHEMA.md` | Room、MySQL 与 TimescaleDB 数据库结构总览及逐表附录入口（2026-08-19 快照 228 张，运行库按迁移口径 235 张） | Room/MySQL/TimescaleDB Schema、索引、关系或字段语义变化时 |
| `sql/README.md` | 多数据库当前结构快照、中文注释、基础数据、测试数据与执行顺序 | 统一 SQL 资产、初始化边界或空库验证方式变化时 |
| `backend/deploy/rehealth/README.md` | 部署拓扑和运行方式 | 服务、端口、环境变量、secret、容器变化时 |
| `model-service/docs/API_CONTRACT.md` | 模型服务接口 | 模型请求/响应、版本或就绪语义变化时 |
| `model-service/docs/REAL_MODEL_INTEGRATION.md`、`MODEL_ARTIFACTS.md`、`MODEL_REGISTRY.md`、`REHEALTH_ALGORITHMS_MODEL_TRACE.md` | 真实模型集成门禁、制品、注册表与制品溯源 | 制品、校验门禁、模型版本或 Mock 策略变化时 |
| `rehealth-algorithms/README.md` | 算法研究仓库结构与工作流 | 算法目录、仿真/训练能力或 PIAS 实现变化时 |
| `rehealth-algorithms/docs/RHI_V2_ALGORITHM_PLAN.md` | RHI v2 双轨模型、32 维协议、迁移与验证门禁 | RHI 字段、评分、证据或上线阶段变化时 |
| `docs/ReHealth_APP_全景报告_2026-08-13.md` | 管理层全景报告（APP、后端、数据、风险与路线图） | 产品定位、页面能力、发布结论或路线图变化时 |
| `docs/保险侧服务关系与扫码关联.md` | **整合+内容优化版**：服务关系（认领/转移/结束/数据范围）与扫码关联（员工码/会话/换专员）当前实现、核心模型、状态机与历史决策 | 归属模型、数据范围、扫码/邀请码契约或保险流程变化时 |
| `docs/保险侧保单与计划管理.md` | **整合+内容优化版**：基础保单库、保单-用户关联（添加/取消）、计划目录、App 授权绑定（NONE 占位）当前实现与演进记录 | 保单/关联表结构、导入字段、绑定条件或计划目录变化时 |
| `docs/保险侧运营与开户.md` | **整合+内容优化版**：App 用户开通方案（讨论稿）、新保险公司两阶段开户、测试数据与验收基线约定 | 开通/免密登录决策、租户开户流程或测试数据口径变化时 |
| `docs/数据库迁移与种子脚本总览.md` | software-db 迁移清单与执行约定、种子/体检/清理脚本索引、QA 账号与回滚顺序 | 迁移、种子脚本或清理约定变化时 |
| `docs/云米接口/postman/README.md` | 云米 OpenAPI Postman 测试说明 | 云米接口、命令码或成功码口径变化时 |
| `tools/dev-tunnel/README.md` | 真机联调公网通道（SSH 反向隧道 + ECS nginx） | 隧道链路、域名、ECS 侧配置或自启方式变化时 |
| `QA_TEST_PLAN.md` | QA 范围 | 用户行为、硬件能力和发布门禁变化时 |
| `RELEASE_CHECKLIST.md` | 发布条件 | 新权限、新数据类型、新依赖或新运行时风险出现时 |
| `docs/archive/acceptance/` | 历史阶段验收快照 | 仅归档已失效快照；当前结论写入 `STATUS.md` |

## 10. 文档同步规则

任何实现变更在完成前必须执行一次文档影响检查：

| 变更类型 | 必须同步的文档 |
| --- | --- |
| 新增/删除/重命名模块或服务 | 根 `README.md`、部署 README、相关 ADR |
| 修改 API 路径、认证、DTO 或完成语义 | 集成契约、OpenAPI、模块 README、相关测试 |
| 修改 Room/MySQL/TimescaleDB Schema | 数据说明、迁移文件、相关 QA 文档 |
| 修改 BLE 协议、指标、设备能力或采集策略 | Android README、集成契约、遥测同步计划、QA 计划 |
| 修改 Kafka Topic、事件 Schema 或消费语义 | ADR-002、事件 Schema、部署 README |
| 修改模型输入、输出、版本或 Mock 策略 | model-service 契约、模型治理文档、集成契约 |
| 修改环境变量、端口、secret 或部署拓扑 | 部署 README、`.env.example`、根 README |
| 修改用户可见行为 | QA 测试计划、发布检查清单 |

如果一次变更不需要更新文档，任务或 PR 的验证说明中应明确写出“文档无影响”及
原因。禁止只修改实现而让根 README、接口契约和部署说明长期失真。

2026-11-28 后端与 Android 的 P1/P2 分支验证、基准及复测命令见[本地验收记录](docs/archive/acceptance/2026-11-28-p1-p2.md)。
