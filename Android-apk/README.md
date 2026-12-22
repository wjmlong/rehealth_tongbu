# ReHealth AI Android

## HBand 游客离线体验

进入游客模式后，从「我的 → 设备绑定」搜索并连接 MT116。无需后端或个人档案，可在数据页使用手表支持的前台测量、睡眠及活动同步和本机历史。重启后需重新连接同一块手表才能查看对应游客记录。游客不写入手表个人资料，不建立账号绑定，不启用后台采集。

游客记录仅保留最近 7 天，按记录时间筛选，启动和定期任务清理过期项。登录成功后清空本机游客手表记录，不转入账号。账号仍按原流程恢复已上传的近期数据。

## 云米云端手表

设备页以统一的“云米”入口支持 S8、S9、GS20、GS17、A67 和 K9L，选择后输入 IMEI，
由后端识别、验证并绑定。Debug 与 Release 的真实设备选择器行为一致。
绑定成功后会立即同步；首次请求后端回填最近 31 天的心率、血压和血氧，后续从该用户、
该设备的最新本地记录向前重叠 2 天增量拉取。后端持久化成功后，App 才将标准化记录
写入现有 Room `ring_measurements`。该数据使用 `viomi_cloud` 来源且不会
再次进入本地上传队列。APK 不包含云米 AppId、AppKey 或 AccessToken，IMEI 保存在
加密的设备绑定首选项中。Room v15 为测量记录增加可空的 `owner_user_id` 与 `device_id`，
数据页按登录用户、云米设备和来源隔离查询；14→15 为纯新增迁移，保留已有记录。
云端手表模式不申请蓝牙权限，也不启动 BLE 前台服务。

睿禾精灵 Android 客户端，正式提供 HBand MT116 蓝牙采集与云米手表云端同步、本地持久化、轻量健康
特征提取、离线上传和用户交互。CatBoost、SHAP、LLM 和生产归因均位于云端，
不进入 Android APK。

仓库级架构、数据边界和文档同步规则见根目录 `README.md`。

## 当前能力

- Compose 登录、注册、健康访谈、设备绑定、主页、数据、洞察、模型隐私、我的、风险、干预与健康助手页面；底部一级导航为 `首页 / 数据 / 洞察 / 我的`。
- 固定版本 HBand 官方 SDK Provider 与 Viomi Cloud Provider；MRD/RWFit 适配仅保留用于 Debug 工程测试。
- 基于 `productCode` 的单一有效设备路由；Release 只注册 HBand/Viomi Cloud，连接选择仅展示
  “HBand（MT116 蓝牙）”与“云米（IMEI 云端）”。Debug 另可注册 Mock 或生成旧厂商测试 APK。
- 心率、HRV、血氧、血压、血糖、压力、MET、ECG、睡眠、步数、活动、血液成分和身体成分等本地记录与数据卡片；能力门控的血糖校准与经期设置。
- HBand 首次离线连接后，在“我的 → 设备绑定”点“确认云端绑定”，使用当前登录账号与已连接的手表重试，再手动同步。手动测量成功时，本次已落库的 HBand 标量会独立入上传队列。归因页复用当前账号当日的请求结果。较慢的首次请求及手动刷新沿用周期选择器下方的加载栏，系统返回可回到进入前的标签。
- Room 本地优先持久化及显式数据库迁移。
- 本地 RDI 引擎（设计 6 章：总公式 50+ΣC、领域上限、平滑、个人基线、可信度收缩）。
  Room v8 每日快照/逐因素证据；v12 增加 `is_mock` 列；v13 新增 `rdi_baselines`（锚定基线）、
  `rdi_confirmed_labs`、`rdi_confirmed_meals` 三张表。
  已接入「健康归因」页（分数/状态/周期趋势/周期 Top 3/固定免责声明）；数据质量只展示
  “依据充分/一般/有限”，不把输入完整性系数表述为统计可信度百分比。
  状态枚举按有效日数判定：NO_DATA / BASELINE_BUILDING / PRELIMINARY / CONFIRMED / STALE / INVALID / DEBUG_MOCK。
  六大领域全部实现：C_activity / C_sleep / C_recovery / C_bp_weight（仅已确认上臂袖带血压计分，未验证手表血压不计分）
  / C_lab（±10，80%实测+20%控制支持）/ C_diet（±5，单餐 -2~+2）。
  个人基线锚定化：首个连续 14 有效日建立稳健中位数+MAD，冻结 90 天，重建保留旧版本（SUPERSEDED）。
  静息心率因子、睡眠相对基线改善项已补全；绝对状态修正改为累加而非取下界。
  C_diet 已改为**离线优先本地估算**：直接读取 Room v11 `diet_records` 当日餐食，按保守营养区间
  （热量 1600–2400kcal 中线、钠 ≤2300mg、蛋白 ≥50g、脂肪供能 ≤35%）分摊每餐影响（单餐 ±2，domain ±5），
  不依赖网络或 model-service 回填；若后端经 `rdi_confirmed_meals` 回填精确 `meal_impact` 则优先采用。
  后台 `rdi_confirmed_meals` 表保留为可选叠加通道，不作为归因前置条件。
- Room v9/v10 通过显式迁移保存 RHI 手填健康指标、经确认上臂袖带 7 日血压和医院血检；Room v11 保存按用户隔离的手工餐食并接入 durable queue，不依赖破坏性迁移。
- Android RHI Lite 透明计算：使用 Room 可穿戴数据、经核对健康档案和当前用户资料生成 RHI-100；空白字段保持 `NULL`/中性并降低可信度，不补正常值。
- 数据页风险卡把既有 16 特征评估接口作为 RDI-16 数据源，只展示真实非 Mock 结果；健康指数圆环读取 RHI-100，不再使用硬编码分数。
- 数据页将设备估算与医疗安全说明统一放在指标卡片区前方；核心区突出「生命体征」（心率、血氧、血压、ECG 及有真实记录或支持的 HRV、压力、体温）与「睡眠与活动」（同步按钮为“同步全部穿戴健康数据”），并将无创血糖、血液成分和身体成分卡片收敛进默认收起的「实验室估算指标（设备估算 · 仅供参考）」面板（保留测量与校准能力）；点击心率、血氧、血压、睡眠、步数/活动或首页「今日健康概览」四宫格可直达对应指标二级详情页（按日翻页、24h 触摸选点曲线、睡眠分期色带、步数目标与近 7 天柱状图）。
- Foreground Service 后台低频采集与 WorkManager 恢复任务。
- BLE 设备支持 GATT 真实断线监听、意外断线退避自动重连与回前台恢复、电量读取及连表自动同步；断连时自动采集跳过。
  HBand 日常增量同步覆盖睡眠、步数/活动及心率、血氧、血压、体温、HRV、压力历史，近期及当日同步使用至少两天重叠窗口并持续拉取 `OriginHistory`；并接入 Veepoo 原生「查找手表」、自动心率/血压/夜间血氧监测、抬腕亮屏、久坐提醒与 24 小时制开关，设备绑定页同时提供按手机品牌与电池优化状态的锁屏后台保活指南。
- 首页默认使用开屏同款薄荷渐变和波纹背景，保留可互动的 3D 小禾灵。点击左上角「健康概览」，首页会向下滚动到「今日健康概览」卡片。右上角菜单的「今日简报」可直接定位到下方简报。左右拖动可以旋转精灵，松手后回正，点精灵查看今日状态及四项指标详情。下方的「装扮」「领元气」分别提供换装和当日微行动。「世界」可在「默认背景」「晴光小院」「花灯月夜」之间切换。首次使用三场景版本时从默认背景开始，之后按账号记住上次的选择。游客使用独立的本地偏好，旧版装扮和打卡进度不受影响。
- 「今日元气」只统计简报原有的三个微行动和新增的喝水、伸展两项。手动打卡可撤销，自动达成的任务不会重复计数。进度与上滑后的简报一致，打卡不会写入手表数据或生成健康评分。精灵的状态沿用简报提示，需要留意时优先显示休息提示。
- 庭院使用本地背景、Compose 控件和 OpenGL ES 2.0，直接加载内置的 [小禾灵 GLB](app/src/main/res/raw/xiaohelin.glb)。模型采用修整过的 Meshy 6 Lite 全身曲面、睿禾制作的五官和六根骨骼，自带颜色贴图以及供通用查看器使用的 Idle 和 Wave 动画。App 使用骨骼蒙皮和独立的眼睛、叶芽实时控制眨眼、浮动、转身和换装。详见[模型制作和校验](tools/spirit/README.md)。关闭系统动画后保留手动旋转和状态变化，渲染初始化失败时回退到静态小禾灵插画。
- 首页提供「今日身体状态简报 & 微行动打卡」（按账号+日期本机保存）及小禾灵一键解读；健康初识支持右上角「稍后填写」跳过；「我的」页按是否关联保单/服务专员动态折叠机构卡片，提供本机健康数据 JSON 导出分享（`FileProvider`）、二次确认清空本机数据、系统通知设置跳转与关于弹窗。
- 云米模式的数据页只展示云端已支持的心率、血氧和血压，使用真实历史趋势与周期日均值，
  血氧同时提示周期最低值；不展示睡眠、步数、ECG 等未接入能力，也不生成模拟曲线。
- 认证感知的 durable upload queue；401 时暂停，重新登录后恢复。
- 遥测批量上传、设备绑定、访谈、CVD 16 特征评估和 typed intervention feedback。
- 已实现保险计划零输入一键绑定：`bindable-policies` 候选保单展示脱敏保单号、产品名与计划目录 `planName`，
  服务端按当前用户自动选租户/保单、按保单 `default_plan_id` 自动选计划，用户只需勾选同意授权；“我的”页展示
  “已加入的机构计划”与计划名称，并新增只读服务专员卡片（`assignments/current`，不落 Room）。
  归因页“个性化干预计划”优先展示机构、版本、今日任务和滚动 28 日到期任务依从性，可选择完成、部分完成、稍后或不适用。
  反馈先写入带稳定 `occurrence_id` 的 Room v19 队列再幂等上传；界面监听该条队列记录，成功后明确显示“已同步”，
  暂时失败显示自动重试，永久失败或 10 次重试耗尽进入 `dead_letter` 并明确提示，不再一直显示“正在同步”。
  用户对同一任务重新提交时会将旧终止记录标为 `superseded`，避免旧错误横幅残留。服务端按 100%/50%/0%/排除计分，
  客户端不向机构传递原始健康测量。用户撤回授权入口尚未完成。
- 已加入隔离的 RHI v2 32 维 DTO 与 CVD-16 保守迁移映射，便于后续接入；
  当前未声明后端路由、未切换首页，研究预览不会替代生产风险结果。
- Debug 环境可连接本机 JeecgBoot，Release 环境强制 HTTPS 后端地址。

## 主要目录

```text
app/src/main/java/com/rehealth/genie/
├─ ring/            可穿戴领域、Repository、BLE 守卫与 MRD/RWFit/HBand 适配
├─ ring/provider/   单一有效绑定、商品目录、Provider 懒加载与路由
├─ ring/data/       Room 遥测实体和 DAO
├─ service/         RingForegroundService
├─ work/            采集恢复和上传 WorkManager
├─ data/sync/       上传队列、云端映射和反馈同步
├─ features/        CVD 16 特征、质量信息与 RHI v2 草稿迁移
├─ rdi/             本地 RDI 透明规则、Room 快照与贡献证据
├─ rhi/             本地 RHI Lite 特征、透明曲线与周期聚合
├─ network/         会话、认证客户端、API、v1 DTO 与未接线的 v2 DTO
├─ phm/             风险/干预远程服务抽象与显式失败状态
└─ ui/              Compose UI
```

厂商 SDK 位于：

```text
app/libs/sdk_mrd2026_1.3.0.aar
app/libs/blesdk-rwfit-release_v2_260724.aar
app/libs/vpbluetooth-1.20.aar
app/libs/vpprotocol-2.3.73.15.aar
app/libs/jl_bt_ota_V1.10.0_10931-release.aar
app/libs/jl_rcsp_V0.7.2_527-release.aar
app/libs/JL_Watch_V1.13.1_11214-release.aar
app/libs/BmpConvert_V1.6.0_10604-release.aar
app/libs/abpartool-release.aar
app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86,x86_64}/libnative-lib.so
```

五个 JieLi/Bluechip 配套 AAR 满足 HBand 核心 SDK 的连接、认证、管理器初始化和断连释放依赖；
其中 `BmpConvert` 必须存在，否则 SDK 的 `releaseJLSDK()` 会在断连回调中崩溃。应用不提供 OTA、
表盘或消息控制入口。
HBand SDK 还会在 BLE 连接回调中初始化 Nordic OTA 适配器，因此固定引入官方要求的
`mcumgr-core:2.7.4`、`mcumgr-ble:2.7.4` 和 `scanner:1.4.2`；应用仍不提供 OTA 入口。
HBand ECG 算法还会通过 JNI 加载 `libnative-lib.so`；四个 ABI 的文件均来自与
`vpprotocol-2.3.73.15.aar` 相同的官方固定提交，不能与其他 SDK 版本混用。

## 核心数据流

```text
productCode -> ActiveRingRepository -> HBand SDK / Viomi Cloud
  -> RingRepository
  -> Room
  -> UploadQueue
  -> MeasurementSyncWorker
  -> JeecgBoot / Device Service
```

采集必须先写 Room，网络请求不得阻塞 BLE。遥测上传不直接触发模型评分；
CVD 评估通过独立的 feature-evaluate 路径完成。

正式 Android/Backend 契约：

- `docs/REHEALTH_INTEGRATION_CONTRACT.md`
- `docs/D2_TELEMETRY_SYNC_PLAN.md`
- `docs/FEATURE_EXTRACTOR.md`
- `docs/wearable/SDK_BASELINE.md`（厂商 SDK、采购型号与能力证据基线）
- `docs/wearable/RWFIT_DEVICE_QA.md`（RWFit 真机测试步骤与证据清单）
- `docs/wearable/HBAND_DEVICE_QA.md`（HBand 待设备真机测试步骤与证据清单）

## 配置

Debug 默认后端（已提交到 `gradle.properties`，仅用于真机联调）：

```text
https://rehealth.youngjimmy.store/jeecg-boot/
```

可在未跟踪的 `local.properties` 中覆盖（优先级高于 `gradle.properties` 与环境变量）：

```properties
# Android 模拟器访问宿主机
rehealth.api.base.url=http://10.0.2.2:8080/jeecg-boot/

# USB 真机：先执行 adb reverse tcp:8080 tcp:8080
rehealth.api.base.url=http://127.0.0.1:8080/jeecg-boot/

# 仅在明确切换到公网 Release 环境时配置；必须是 HTTPS
rehealth.release.api.base.url=https://rehealth.example.com/jeecg-boot/
```

也可分别使用 `REHEALTH_API_BASE_URL` 和 `REHEALTH_RELEASE_API_BASE_URL` 环境变量。
仓库当前批准的 Release 地址为 `https://rehealth.youngjimmy.store/jeecg-boot/`；
`verifyReleaseConfiguration` 会拒绝非 HTTPS、空主机或 `.invalid` 占位地址。切换环境时必须
由发布负责人明确覆盖，避免产物意外连接联调或占位环境。
当前默认发布版本为 `1.0.0 (versionCode 1)`；正式发布后的后续版本仍必须保证 versionCode 单调递增。

无蓝牙的真机 QA（模拟器 / MuMu）可用 fake-ring 通道替掉 BLE 采集：

```bash
./gradlew.bat assembleDebug -Prehealth.debug.use.fake.ring=true
```

该开关默认关闭，不影响真机 BLE 采集 QA；仅 `MockRingRepository` 合成数据走上传→
`rehealth/mobile/features/evaluate` 链路，后端与 model-service 仍是真实调用。

Release 的后端地址必须使用 HTTPS。模型 Provider 凭据、内部服务 token 和生产
secret 禁止进入 `local.properties`、BuildConfig 或 APK。

Debug 注册请求只有在 `local.properties` 的 `JEECG_SIGNATURE_SECRET` 或同名环境变量
明确提供时，才会为 `/sys/sms` 增加 `X-Sign` 和 `X-Timestamp`。仓库不再包含开发签名默认值。
仅当后端使用 `JEECG_SMS_DEV_MODE=true` 时，验证码接口保存固定测试码 `123456`，
Android 不会自动填入该值；本地联调时需手动输入。Release 的签名字段为空，生产环境
继续由后端随机生成验证码并调用真实短信 Provider。

进入主界面和打开“我的”页时，客户端会按当前登录用户重新读取
`GET /rehealth/mobile/profile` 与 `GET /rehealth/mobile/interviews/latest`。个人资料、
最近健康问答画像和关注方向的读取不依赖风险模型或干预接口可用；退出登录会立即清除
内存中的上一位用户资料。健康问答点击完成后，必须先成功写入 Room durable queue 才能离开页面，
随后直接进入首页（也可在右上角点击「稍后填写」跳过初识直接进入首页），再由 WorkManager 写入 `software_db` 的类型化访谈表；设备绑定不再阻塞
首次使用流程，可从“我的 > 设备绑定”按需进入。不再另存一份无人读取的偏好摘要。

健康问答语音入口声明并按需申请 `RECORD_AUDIO`。点击麦克风时先解释用途和“不保存录音”，
用户确认后才显示系统授权；拒绝后可转到应用设置，也可继续使用文字回答。

首页健康助手与健康问答页复用同一个 `HealthChatViewModel` 和按用户隔离的 Room 会话流，
不再维护临时单轮回复。首页麦克风调用系统语音识别服务并只把识别结果回填输入框，用户确认后
才发送，不再跳转健康初识。服务端 AI 回复使用受限 Markdown 子集渲染；原始 HTML 不执行，
远程图片不加载，链接目标不自动打开。

每次发送健康问题时，Android 只额外携带当前 IANA 时区，不上传或声明健康数据所有者。JeecgBoot
可让模型调用无参数的当前用户健康上下文工具；租户和用户均来自认证请求。工具按需返回有界的
个人档案、健康初识、经确认临床手填项、风险及近期趋势、RHI/RDI、设备当日行为和近期变化、
饮食/拍照行为、干预及反馈。原始 PPG/RRI、设备标识和无限历史不会进入模型上下文；缺失、不可用、
数据日期与 `isMock` 状态会显式保留，不能把测试数据或缺失值表述为真实结论。

Room v7 新增 `health_chat_conversations`，从 v6 消息无损生成会话标题、更新时间和当前会话。
睡眠会话的可空 `total_sleep_minutes` 自 Room v10 schema 起由 `9→10` 迁移显式添加（`13→14` 另设
带列存在性守卫的补列迁移，兼容 v11–v13 时代新建的库），迁移链完整保留既有健康数据。
首页右上角的更多菜单可直达今日简报、新建对话或查看本机会话，支持切换和经确认的删除/清空；删除使用本地墓碑阻止“最新会话”刷新
立即恢复，但只影响本机缓存。当前后端只提供最新会话读取，没有列表/删除契约，因此云端
`software_db` 完整历史不会随本机删除而删除。
每次登录或注册成功后都会为当前账号创建新的活动对话；首页展示活动对话的完整消息，整个消息区支持
连续上下滑动，发送问题、收到回复或切换会话后自动定位到最新消息。首次恢复本地消息时保留庭院首屏，庭院随列表自然
滚出和回看，不在拖动手势中动态改变高度；用户与 AI 的长消息都不截断。新注册账号按用户记录
待完成的健康初始问答，既有账号默认直接进入首页，
不会因另一账号的完成状态被重复引导。AI 授权上下文包含后端个人档案中的姓名/昵称。

首页“拍照记录”使用系统相机和应用私有 `FileProvider` 临时文件。客户端校正照片方向、限制长边并
重新编码后，通过认证 multipart 接口上传给 JeecgBoot；模型密钥不进入 APK。服务端只保存验证后的
FOOD/OCR 结构化结果，首页与数据页的“今日行为记录”按当前账号显示，原始照片在请求结束后删除。
相机返回后客户端会等待私有文件大小稳定，再通过文件路径解码；这兼容返回结果早于文件刷盘完成的
MIUI 相机，并避免重复打开 `content://` URI。读取失败日志只记录异常类型和文件大小，不记录图片内容。
照片识别使用独立于普通 API 的长请求超时，以覆盖视觉模型处理时间；服务端单次最多等待 75 秒且不做
自动重复推理。超过该时限时界面明确提示“图片识别超时”，不会误报为普通网络断开。
营养值为图片估算，不能替代专业营养或医疗评估。

Room v8 新增 `rdi_daily_snapshots` 与 `rdi_contribution_records`。`7→8`
显式迁移只建表和索引，不删除既有健康、设备、队列、风险或健康问答数据。
`rdi-rule-1.0.1` 以 50 为中性值，从近 7/28 日活动、睡眠和满足同设备门槛的
HRV 生成本地近期可干预负荷；每项贡献乘数据可信度，展示值按 `0.30/0.70`
平滑并限制普通单日最多变化 3 分。数据不足时向中性收缩或保持上一展示值，
不会把缺失当正常，也不会纳入消费级无袖带血压或伪造血检值。登录用户完成
RDI 本地写入后会生成稳定的 `rdi_daily_snapshot` 队列项，由 WorkManager 调用
`POST /rehealth/mobile/rdi/daily-snapshot`；访客仍只保存在 `__local_device__`，
网络不可用或 401 不会阻断本地 RDI 计算与持久化。
其中 6000 步/150 分钟和成人 7–9 小时睡眠只作为产品目标锚点，分别参考
[《中国居民膳食指南（2022）》公开解读](https://www.sport.gov.cn/n20001280/n20001265/n20066978/c24291669/content.html)
与 [AHA Life's Essential 8](https://www.heart.org/en/healthy-living/healthy-lifestyle/lifes-essential-8)；
`0.35 分/1000 步` 等仍是待纵向验证的 V1 产品参数，不是临床效应量。

Room v9 新增按用户隔离的 `rhi_manual_health_inputs`，保存日均久坐、腰围、
正式 VO₂max、HbA1c 和 eGFR；Room v10 增加经用户确认的上臂袖带 7 日血压、
医院血检及报告日期。`8→9` 和 `9→10` 都是显式迁移，空字段保存为 `NULL`，
不会写入正常默认值。登录用户每次保存后使用固定的 `rhi-manual:<userId>` 队列 ID
异步 PUT 到 JeecgBoot/MySQL；断网不影响本地保存，打开健康档案时按 `updatedAt`
恢复云端较新值。医院血检按报告日期衰减可信度；当前真实录入口统一要求
使用 `mmol/L`，不对未知单位做静默换算。

Room v11 新增按用户隔离的 `diet_records`。归因页可录入餐次、餐食内容、热量和
可选三大营养素；记录先落 Room，再以稳定批次 ID 加入 `telemetry-v2 dietRecords`
上传队列。离线或尚未取得真实设备绑定时保留本地记录，绑定恢复后补排队。

归因页与模型页保持 `fc1f6d5` 的既有样式和主要交互。归因页“健康改善得分”
使用本地 RHI Lite `rhi-deterministic-preview-2.2.0-android-lite`，按当前选择的
7/30/90 日窗口显示最近有效 RHI 与该窗口最早有效个人基准的带符号差值；
同卡片折线展示相同窗口的真实 RHI 历史。2.2.0 按
LITE/STANDARD/CLINICAL 分级判定可信度分母，
仅按用户实际具备的证据计分，不再让纯可穿戴用户被化验项拉低可信度，
`total_cholesterol` 也不再被重复计数；MVPA 个人基线改用 7 日滚动总量以对齐量纲；
`steps_7d_mean` 恒除以 7，未佩戴日按零暴露计入；新增
`activity_duration_missing`（有步数但运动时长为 0）、`wear_time_incomplete`、
`blood_pressure_unavailable`、`steps_all_zero` 四类质量提醒，仅解释可信度、不改分数。
Room v14 将 RHI 日度持久化拆为
`rhi_daily_health_index` / `rhi_daily_domain_score` / `rhi_daily_feature_snapshot` /
`rhi_data_quality_snapshot` 四张表，13→14 为纯新增迁移，不改动或删除既有表；
按 `(user_id, scored_on)` 主键重算即覆盖，未参与计分的域存 `NULL` 而非中性 50；
`delta_7d` / `delta_28d` 按固定回看窗计算，7 日与 90 日视图给出一致的 7 日变化。
“我的 > 健康档案”可录入日均久坐、腰围、正式
VO₂max、HbA1c、eGFR、经确认的上臂袖带血压和医院血检，并支持端侧零依赖「智能识别快填（免手敲）」（`rhi/LabReportQuickFillParser.kt`）：
通过「快速录入血压 / 体检单」入口与系统剪贴板一键识别或粘贴文本，纯离线提取血压、血糖血脂、HbA1c、eGFR、腰围、VO₂max、久坐与标准化报告日期，自动跳过 `↑/↓/H/L/*` 异常标记与参考区间，仅更新命中字段且不静默勾选确认框。RHI 越高越健康；
空白值不填正常值，戒指无袖带血压只展示而不进入 RHI。保存成功表示 Room 已落库；
MySQL 同步由 WorkManager 重试，401 时暂停并等待重新登录。
归因页“健康改善得分”来自 RHI-100，按所选 7/30/90 日窗口计算最后一个有效日
与第一个有效日的差值，因此表示该窗口内的累计改善，不再用同一个 90 日基线减去
不同周期的中位数。
归因页右侧“RDI-16 风险指数”读取 Android 本地透明规则引擎的原生 0–100 分值，
按 7/30/90 日窗口聚合并显示为 `x/100`，不会把 CVD 风险概率乘 100，也不会读取
PIAS 当前值或预测值。下方个人风险趋势以相同窗口的已落库 RDI-16 历史绘制蓝色实线。
当至少有 7 个活动、睡眠和 HRV 有效日且存在可识别的活动或睡眠计划时，Android
以所选 7/30/90 日个人模式分别构造“维持现状”和“执行计划”的 30 日瞬时输入，并逐日调用同一
RDI-16 引擎；所选周期 RDI 分作为水平的维持现状参考线，两臂逐日原生 RDI 差值叠加到
该参考线形成计划轨迹，第 30 日差值作为预计降低。95% 情景区间使用近期个人波动的确定性
正态敏感性扰动生成，表示输入情景范围而非疾病概率置信区间。所有未来输入和分值仅用于
页面模拟，不写入 Room 观测历史；条件不足时对应字段仍明确显示暂不可用，且绝不以 PIAS
填充。所选窗口内的因素变化贡献统一按“周期末原生 RDI 因素贡献 − 周期起点贡献”计算；
页面随 7/30/90 日切换展示本周/本月/本季度风险变化贡献 Top 3，而不是把周期平均风险负担
误写成改善贡献。负值明确标为“降低风险”，正值明确标为“增加风险”，避免加减分歧义。
该模块使用浅色内层卡片、分隔线和简短因素名称，并以定性数据依据等级替代“可信度 100%”。
趋势图将蓝色实际 RDI、维持现状、执行计划和灰色 95% 情景区间统一锚定到所选
周期最左端的第一个真实 RDI 点，并在同一整段横轴上绘制；情景线与实际线允许重合。
该对齐只影响图表表达，不改变底部原生 RDI 数值。
干预计划仍走原有 CVD-16/PIAS 链路。贡献因素卡片改读服务端独立的
`factor16-rule-v1.0.0` 结果，不再把模型 SHAP 或 RDI16 当作这 16 项的展示贡献。
卡片同时显示送入评估的真实 16 项值和来源入口。血压只接受已确认的上臂袖带
7 日均值，代谢项只接受
带报告日期的医院血检；两类项目按 80% 测量贡献 + 20% 已验证控制支持展示，
尚无纵向证据时支持项明确为 0，不补造数值。模型页不新增 RHI 或展开的
CVD 16 项卡片。
数据页使用相同的双轨语义：风险卡通过 RDI-16 接口展示既有 CVD-16 已确认风险百分比，不能把
`risk_score × 100` 标成动态影响“分”；Mock、网络失败或
未返回有效分数时显示不可用；健康指数来自 RHI-100，今日/7 日显示当前 RHI，
30/90 日显示有效日稳健中位数，数据不足时显示积累状态。
模型页仍不显示接口路径、请求 ID、内部贡献值或体温输入，也不再声称云端模型在端侧运行。“我的”中的每日步数优先使用
Room `ring_activities` 按设备当地自然日聚合的真实活动记录，活动缺失时才兼容旧 `STEPS` 测量。

“我的”头像使用 Android 系统照片选择器。所选图片在本机缩放并重新编码为 JPEG（同时去除原图
元数据），按登录用户 SHA-256 摘要隔离保存到应用私有目录；仅本机预览和持久化，不新增媒体权限，
也不调用后端上传接口；每次进入“我的”都会从当前账号的私有文件重新加载。

模拟戒指只存在于 `app/src/debug`，由 Debug 专用工厂和
`USE_FAKE_RING`/`SEED_FAKE_HEALTH_DATA` 控制。`app/src/release` 的工厂只构造
真实 HBand/Viomi Cloud Provider；远程风险评估失败时显示不可用，不生成本地模拟风险。
启用两个 Debug 开关时，模拟历史会按当前登录账号幂等写入，不再只落到启动阶段的
`local-device` 作用域；当前日同时补齐血糖、MET、ECG、血液成分和身体成分指标。
数据页仅在该显式 Mock 构建中展示 `ring_sim` 高级指标。Room v17 的
`pias_attribution_cache` 按登录用户保存 PIAS 完整 JSON、模型版本、`is_mock` 和更新时间；
归因页的“Debug 模拟”PIAS 必须先写入该表再读取展示。普通 Debug 和 Release 不读取
Mock 缓存，仍拒绝把模拟来源当作真实健康数据。
Mock 与旧 MRD/RWFit 商品目录、设备绑定演练 UI 只存在于 Debug source set；Release 合并资源中只包含
HBand 与 Viomi Cloud 真实商品。Release 如果遇到覆盖安装遗留的非生产遥测会拒绝上传，
不会把其改写为真实 Provider 数据。

Debug 版“我的 → 设备绑定”另提供唯一的全链路演练入口，且必须在警告对话框中
再次确认。它为当前测试账号写入 90 天展示期和 28 天预热期、来源为 `synthetic_qa` 的 50 岁男性正常
纵向数据，然后依次真实执行 Room 入库、设备绑定、遥测上传及持久化确认、本地和
JeecgBoot 远程 RHI、30 日 RDI-16 与 PIAS；Release source set 的实现固定
`available=false`。遥测中的 `rawSignalExcluded=true` 是“未上传原始信号”的
控制元数据，不得被服务端误判为 PPG/RRI 波形内容。

### 全链路演练数据回放

只有 Debug 中与当前账号匹配、设备地址非空的全链路模拟绑定才会回放已写入的历史。
重连、冷启动及同步沿用原记录，跳过通用 Mock 补数、重复上传和登录回拉。
首页、数据、洞察均标注模拟来源，餐食和本地 ECG 示例单独标记。
回放已有定制数据时不要再次运行标准 50 岁演练，该操作会重新写入演练档案与数据。

风险评估仅从该账号、该设备的 `synthetic_qa` 穿戴数据提取对应指标并调用云端，
不使用本地模拟贡献结果。洞察页按 7、30、90 天展示 RHI/RDI，另取最多 90 条历史
请求 PIAS，服务端决定是否采用客户端历史。真实服务计算出的演练结果仍仅供产品测试。
个性化计划生成和健康对话使用相同的模型等待时间，读取超时 90 秒，整个请求上限 100 秒。

RHI 默认在 Android 本地计算；数据页和归因页不展示计算源切换或“本地即时”来源
标签。开发验收使用的远程复算能力仍调用认证路由
`POST /rehealth/mobile/rhi/evaluate-series`，JeecgBoot 再调用
`model-service /v2/rhi/evaluate`；APK 不保存 model-service 地址，也不直接访问它。

当前有效设备绑定保存在 `EncryptedSharedPreferences`，不进入 Room。设备首次
扫描连接成功后才保存绑定地址；没有绑定地址时，后台采集不会使用固定地址或
自动扫描连接。
HBand 恢复连接所需的真实性别、年龄、身高和体重也只保存在该加密存储中，键按
登录 `userId` 的 SHA-256 前缀隔离；不保存到 Room、不记录日志、不上传给新增后端。

## 构建与测试

需要 JDK 17、Android SDK 36、Build Tools 36.0.0、Gradle 8.11.1、AGP 8.10.1
和 Kotlin 2.2.20。Kotlin/KSP/R8 版本与 HBand 固定的 Nordic MCU Manager 2.7.4
元数据保持兼容。

Gradle 会优先从 Maven 本地仓库解析插件和项目依赖，再回退到 Google Maven、
Maven Central 和 Gradle Plugin Portal。未覆盖 Maven 配置时，本地仓库路径为
`%USERPROFILE%\.m2\repository`；未设置 `GRADLE_USER_HOME` 时，Gradle 用户目录为
`%USERPROFILE%\.gradle`，下载的依赖缓存位于其 `caches\modules-2\files-2.1` 子目录。
本地仓库中与远程仓库同坐标的制品会被优先使用，发布或排查依赖问题时应确认其来源和版本。

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
$env:REHEALTH_RELEASE_API_BASE_URL="https://api.example.com/jeecg-boot/"
.\gradlew.bat verifyReleaseConfiguration lintRelease assembleRelease
```

Release 版本号可通过 `REHEALTH_VERSION_CODE` / `REHEALTH_VERSION_NAME` 或对应 Gradle
属性覆盖。发布签名必须通过本机/CI 的以下四项同时提供，禁止写入仓库：

```text
REHEALTH_RELEASE_STORE_FILE
REHEALTH_RELEASE_STORE_PASSWORD
REHEALTH_RELEASE_KEY_ALIAS
REHEALTH_RELEASE_KEY_PASSWORD
```

正式发布前运行 `.\gradlew.bat verifyPublishConfiguration`；未提供完整签名材料时该门禁
会失败，`assembleRelease` 仅生成不可发布的 `app-release-unsigned.apk`。

当前 Android 上传证书别名为 `rehealth-upload`，证书 SHA-256 指纹为
`84:56:D2:47:A4:9E:A4:71:9B:95:A0:9D:AD:AB:7C:83:0F:1E:1C:74:D8:E3:22:A0:6D:BB:53:D6:A2:BA:C9:75`。
keystore 和密码只保存在仓库外的受控本机/CI secret 中；Google Play 应将该证书作为
Upload Key 并启用 Play App Signing。指纹用于发布核对，不是 secret。

生成强制选择 RWFit、并保留重启后绑定重连能力的真机测试 APK：

```powershell
.\gradlew.bat "-Prehealth.debug.wearable.product.code=RH-RW-P01" testDebugUnitTest assembleDebug
```

使用 Android Studio 的 Run 按钮进行 RWFit 真机调试时，在不提交版本库的
`local.properties` 中加入：

```properties
rehealth.debug.wearable.product.code=RH-RW-P01
```

命令行 `-Prehealth.debug.wearable.product.code=...` 会覆盖本地配置；两者都未设置时
Debug 默认使用 `RH-HB-E01`（HBand）。切换配置后需重新构建并安装应用。

Debug 与 Release 的“设备绑定”页可在确认对话框后切换 HBand 与云米连接方式。
切换会暂停采集、断开旧 Provider、清空旧绑定并保留全部 Room 历史，再恢复原先
启用的采集任务。Release 首次安装默认 HBand；覆盖安装时旧 MRD/RWFit 保存选择迁移到 HBand，
已有云米绑定保持不变。Mock、旧 MRD/RWFit 工程入口和全链路演练仍只存在于 Debug。

HBand 真机联调可生成强制选择 `RH-HB-E01` 的专用 APK：

```powershell
.\gradlew.bat "-Prehealth.debug.wearable.product.code=RH-HB-E01" testDebugUnitTest assembleDebug
```

连接前必须从真实用户档案取得性别、年龄、身高和体重。当前 HBand 商品能力开放
心率、步数/活动、睡眠、血氧、HRV、血压、血糖、压力、MET、ECG、血液成分和身体成分；运行时仍与设备的
SDK 能力报告取交集。新版 `DeviceFunctionPackage1..5` 对相应字段优先，旧版
`FunctionDeviceSupportData` 仅作为兼容回退；应用等待能力回调稳定后再判定，避免 MT116
因旧回调首次返回的字段尚未初始化而误报不支持 ECG。血糖校准和经期设置也只在设备报告相应能力时启用。
HBand 将独立测量能力与历史协议能力分开处理。底层仍识别 HRV 直测所需的
`isSupportHRV && isSupportHrvAppDetect` 和 MET 直测所需的
`isSupportMet && isSupportMetAppDetect`，并保留 SDK 的 `startDetectHrv`、`startDetectMet`
接口供后续兼容与诊断。当前固定的
`vpprotocol-2.3.73.15.aar` 已包含 2026-04-23 HRV 与 2026-07-02 MET API，因此本次不引入
仅包含后续 JH58 变更的 SDK 升级。2026-07-30 的 MT116 真机证据表明固件虽然声明
HRV、压力、MET 专用能力，三项专用命令仍返回全零 `unknown action`。因此
`RH-HB-E01` 产品流程将 HRV、压力优先路由到 package-4 一键体检或真实历史，MET 只读取
设备真实历史；失败或无有效值时不写入占位数据，也不显示伪结果。
`ECG` 是 `RH-HB-E01` 的必需能力；设备未上报 ECG 时连接会明确失败，避免把不兼容型号当作已支持商品。
HRV、压力、MET 卡片不由能力位直接决定，而由已落库的真实有效值决定：HRV/MET 必须大于 0，
压力必须在 `1..100`，且来源不能是 Mock/模拟数据。HRV、压力通过一键体检可测时才显示测量按钮，
只有历史值时显示卡片但不显示按钮；MET 永不显示实时测量按钮。无有效值或来源未验证时直接隐藏卡片。
不支持的其他能力保留禁用入口或静态空卡片，但不会触发测量、写入 0 或生成模拟数据。
计步、睡眠、活动属于同步数据，不提供即时测量按钮；数据页“睡眠与活动”区域提供手动同步按钮，
点击后执行完整设备历史同步，同步期间按钮禁用并显示进度。生命体征和高级指标无记录时显示 `--`。
血液成分拆分为尿酸、总胆固醇、甘油三酯、HDL、LDL 独立记录，单位读取设备个性化设置；
身体成分拆分为 14 项独立记录。ECG 和身体成分在下发测量命令前会显示操作说明并等待用户确认，
明确要求另一只手持续接触金属电极片、保持姿势稳定；取消说明不会启动 SDK 测量。
血糖校准与女性功能是设备设置，不写入测量表；当前女性功能
只接入经期模式，备孕、孕期和妈妈模式尚未开放。
同步按 SDK 的串行限制先用 `readSleepData` 完整读取睡眠，再用 `readOriginData` 读取五分钟原始数据；
这样兼容合并读取只返回原始数据、不返回睡眠的设备固件。原始步数、距离和热量按天聚合，
并用实时计步补齐当天结果；同时读取设备声明支持的手动测量、ECG 和身体成分历史。ECG 测量同时处理
正常结束状态和异常诊断结果，即使设备不返回曲线但返回平均心率也会保存摘要。血糖保留设备单位，
压力只保存正数 `1..100 score`，代谢当量保存为 `MET`；一键体检历史中的 HRV/压力也会按相同
规则规范化。ECG 波形只写入本地 Room，
不会进入遥测上传批次；实时回调的 ADC 采样按对应增益通过官方 `EcgUtil` 换算为 mV，
Room v5 同时保存采样率、绘制频率、时长、导联、ECG 类型、校准方式、平均心率和接触质量。
旧版 `INT32_LE` 记录通过 v4→v5 非破坏迁移保留，在详情页只按相对幅值展示；新记录使用
`FLOAT32_LE` 保存校准后的 mV。数据页可进入单导联 ECG 详情查看实时和最近 10 条本机历史波形；
导联仅在 SDK 明确返回 `leadOffType` 时标记为 I 或 V1，否则显示待设备确认。
血压与 ECG 结果仅用于健康记录，SDK 疾病风险不作为诊断展示，页面固定提示
“仅供健康参考，不能替代医疗诊断”。
HBand 体温在当前采购设备上验证不通过，已从 `RH-HB-E01` 商品能力和数据页移除。
HBand 睡眠把 SDK `allSleepTime` 原值保存到 Room v8 的 `total_sleep_minutes` 并优先用于展示；
`sleepDown/sleepUp` 只保留实际入睡/起床时刻，不再用二者跨度替代睡眠总时长。SDK 未提供清醒
分钟数时不会用总时长与深睡/浅睡之差伪造清醒阶段。其他 Provider 没有设备总时长时按
深睡+浅睡+REM 计算，阶段也缺失才回退会话跨度；“今日”查询按结束时间包含昨夜跨午夜、今日醒来的会话。
HBand 同一晚可能回调多条递增的累积睡眠快照，今日及周期统计先按本地结束日选择当天最大（最终）
总时长，再对每天的最终值取平均，不会把一次睡眠的中间快照当成多晚数据。

数据页默认打开“今日”。每个自然日最多保存一条已确认、非 Mock 风险结果；健康指数圆环
读取本地 RHI Lite 计算的 RHI-100（今日取当日有效值，周期取有效日稳健中位数）；风险卡以
RDI-16 名义只展示已确认 RDI-16 返回的当前风险百分比，7 天/30 天等周期只对已落库的
RDI-16 真实风险日聚合，并展示有效日数。PIAS 不作为该卡片的风险来源。

Debug APK：

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Debug RHI/RDI attribution fixture (2026-08-01)

The Debug mock ring seeds 118 Room days: 90 visible days plus 28 warm-up
days. Selecting 7/30/90 days therefore uses 7/30/90 real local RDI daily
calculations instead of reusing a 30-day flat series. The attribution risk
number is the native Android RDI-16 index on a 0-100 scale; CVD probability and
PIAS output are never substituted. RDI `rdi-rule-1.0.1` aligns the activity
baseline with the current seven-day-minute unit and removes the invalid
clock-minute-as-sleep-variability baseline. The RHI improvement number is the
governed RHI-100 difference between the last and first valid day inside the
selected 7/30/90-day window. Guest RHI daily calculations are persisted under
the local-device Room key but are never queued for authenticated upload. These
synthetic records are Debug-only and marked as mock in Room.

## 当前限制

- 已有 MRD/RWFit/HBand 单一有效设备路由；RWFit 真机型号/固件、HRV 单位、数据准确性
  和后台稳定性仍待验证；HBand 已开始真机联调，连接及 ECG 所需的 JieLi/Nordic/JNI 运行时依赖已补齐，
  已实现能力门控的心率、步数/活动、睡眠、血氧、HRV、血压、血糖、压力、MET、ECG、血液/身体成分、
  血糖校准和经期设置，仍需使用完整重装 APK
  验证采购设备实际能力、测量准确性、扫描、认证、画像同步、历史读取与后台稳定性；
  不支持多设备同时连接或数据融合。
- 上传队列 Room v20 起按登录用户隔离（`owner_user_id` + in-flight `claim_time` 抢占），设备绑定与后台
  采集设置同样按账号哈希隔离，切换账号不会继承他人绑定、队列或采集开关。
- 遥测上传仍需从“最新快照”演进到按本地游标处理全部未上传记录。
- MRD 扫描、重连、锁屏长时间采集、功耗和测量准确性仍需物理设备 QA。
- 原始信号云端上传默认关闭；后续启用必须增加用户同意、加密和保留策略。

## 文档同步

以下变化必须同步本 README 及对应专项文档：

- 新设备、厂商 SDK、BLE 协议、指标或采集行为；
- Room Schema、上传队列、重试和持久化完成语义；
- API、认证、DTO、BuildConfig、权限或 Release 地址；
- 用户可见流程、硬件 QA 步骤或隐私规则。
