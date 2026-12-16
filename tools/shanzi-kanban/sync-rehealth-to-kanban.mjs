#!/usr/bin/env node
/**
 * 睿禾健康 ReHealth -> 山子看板 (Shanzi Kanban v4.5) 零依赖非破坏性同步脚本
 *
 * 默认以 --dry-run 运行，仅拉取远端 /api/state 并输出将要合并的项目与卡片摘要，不写入任何数据。
 * 显式传入 --apply 时，通过 /ws (hello -> project:create -> board:sync) 进行非破坏性增量合入：
 *   - 100% 保留现有项目（如 recruiting-workbench、haoshi-app）与所有非 RH-* 卡片；
 *   - 若卡片已存在，保留其 agentSession 与既有非脚本批注，仅增量更新 RH-1..RH-8 主体元数据与去重接力批注；
 *   - 若本机 http://127.0.0.1:56390 可达，自动镜像到 /api/save-board（同样保留全量既有卡片）。
 *
 * 零第三方依赖（仅使用 Node.js >= 20 内置模块）。
 */
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import https from 'node:https';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(__dirname, '..', '..');
const SPEC_PATH = path.join(__dirname, 'rehealth-ai.json');

const DEFAULT_PRIMARY_HUB = 'http://10.16.16.190:28590';
const DEFAULT_LOCAL_DAEMON = 'http://127.0.0.1:56390';

function detectDefaultActor() {
  const fromEnv = process.env.SHANZI_ACTOR ? process.env.SHANZI_ACTOR.trim() : '';
  if (fromEnv) return fromEnv;
  if (process.platform === 'darwin') return 'wjmlong_mac';
  return 'wjmlong_win';
}

function parseArgs(argv) {
  const defaultActor = detectDefaultActor();
  const opts = {
    apply: false,
    dryRun: true,
    hub: DEFAULT_PRIMARY_HUB,
    hubExplicit: false,
    localDaemon: DEFAULT_LOCAL_DAEMON,
    bindLocal: false,
    installConfigDir: null,
    actor: defaultActor
  };
  for (let i = 2; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === '--apply') {
      opts.apply = true;
      opts.dryRun = false;
    } else if (arg === '--dry-run') {
      opts.apply = false;
      opts.dryRun = true;
    } else if (arg === '--hub' && argv[i + 1]) {
      opts.hub = String(argv[++i]).trim().replace(/\/+$/, '');
      opts.hubExplicit = true;
    } else if (arg === '--local-daemon' && argv[i + 1]) {
      opts.localDaemon = String(argv[++i]).trim().replace(/\/+$/, '');
    } else if (arg === '--bind-local') {
      opts.bindLocal = true;
    } else if (arg === '--install-config' && argv[i + 1]) {
      opts.installConfigDir = path.resolve(argv[++i]);
    } else if (arg === '--actor' && argv[i + 1]) {
      opts.actor = String(argv[++i]).trim() || defaultActor;
    } else if (arg === '--help' || arg === '-h') {
      printHelp();
      process.exit(0);
    } else {
      throw new Error(`未知参数: ${arg}`);
    }
  }
  return opts;
}

function printHelp() {
  console.log(`用法: node tools/shanzi-kanban/sync-rehealth-to-kanban.mjs [选项]

选项:
  --dry-run                只读取目标看板并打印合并预览，不写入任何修改（默认）
  --apply                  通过 /ws 执行非破坏性同步（hello + project:create + board:sync）
  --hub <url>              指定团队中枢地址（默认 ${DEFAULT_PRIMARY_HUB}，不可达时回退 ${DEFAULT_LOCAL_DAEMON}）
  --bind-local             调用本地山子看板 POST /api/bind-repo 绑定当前仓库根目录
  --install-config <path>  将 rehealth-ai.json 复制到指定的 shanzi_kanban/configs 目录（或根目录下的 configs/）
  --actor <actorId>        WebSocket 操作者标识（默认按平台检测：Windows 为 wjmlong_win，macOS 为 wjmlong_mac）
  -h, --help               显示帮助`);
}

function loadProjectSpec() {
  const raw = JSON.parse(fs.readFileSync(SPEC_PATH, 'utf8'));
  return {
    raw,
    boardProject: {
      id: raw.projectId || 'rehealth-ai',
      icon: raw.icon || '🩺',
      issuePrefix: raw.issuePrefix || 'RH',
      project: raw.project || '睿禾健康 ReHealth · 全栈研发看板',
      repoPrefix: raw.repoPrefix ?? '',
      workflowStages: Array.isArray(raw.workflowStages)
        ? raw.workflowStages
        : ['待核实', '方案待审', '实施中', '待验收', '已完成'],
      modules: Array.isArray(raw.modules) ? raw.modules : []
    }
  };
}

function buildRehealthTasks(nowIso) {
  return [
    {
      id: 'RH-1',
      projectId: 'rehealth-ai',
      moduleId: 'RHS0',
      versionTag: '2026-11-27 · 全栈审计加固',
      archived: false,
      title: '2026-11-27 全栈静态审计与跨库契约/算法/鉴权加固（7+1 Commits）',
      body:
        '• 仓库基线：rehealth_tongbu 已推送至交棒分支 handoff/win-to-mac-20261128（含 53926a9, f8f550c, 3550a55, 4e36452, 35d93a0, 4fa67c3, 61134eb 及交棒文档/脚本，origin/main 992cafab 保持未动）；独立仓 RehealthCore_website 已推送至 handoff/win-to-mac-20261128（含 0a488a6 与 f1e4c7e，origin/main 1728bd0 保持未动）。\n' +
        '• 核心加固：BLE 前台恢复与 30 天增量分页；注册/绑定手机正则与 401 统一清会话；total_sleep_minutes 贯通 Room v20→TimescaleDB V5→MySQL V2→OpenAPI；V20260827_1 保险表主键/字符集加固；model-service 直连 CatBoost cat_cols 原生 SHAP 与 sync_local_artifacts.py；Android 全页面按账号隔离与 CVD-16 百分比规范；官网 predict_real/auth/RWE/PSM/BFF 校验修复。\n' +
        '• 静态/单测验证：validate_contracts.py 77 accepted；model-service pytest 78 passed/1 skipped；RehealthCore_website pytest 133 passed；contracts/telemetry 10 passed；device-service 18 passed；jeecg-module-rehealth 280+17+28 passed；Android 345 unit tests passed。',
      owner: 'wjmlong_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/win-to-mac-20261128',
      prUrl: '',
      comments: []
    },
    {
      id: 'RH-2',
      projectId: 'rehealth-ai',
      moduleId: 'RH1',
      versionTag: '2026-11-27 · 全栈审计加固',
      archived: false,
      title: 'OnePlus 10T (Android 15) 真机 Room 17→20 迁移修复与游客浏览去假数',
      body:
        '• 关联提交：4fa67c3（Room 17→19 迁移重建与 Android 15 浅色状态栏/错误中文映射/扫码返回键）与 61134eb（游客浏览全链路拦截与模型/我的页去假数）。\n' +
        '• 真机核验：OnePlus 10T（1334da01 / CPH2415 / Android 15）已装最新调试包 app-debug.apk（66,927,596 字节，SHA-256 7BE78D52...）；345 unit tests + 22 真机 instrumentation tests 全通过，游客浏览全路径零红字报错/假数据与零致命异常。',
      owner: 'wjmlong_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/win-to-mac-20261128',
      prUrl: '',
      comments: []
    },
    {
      id: 'RH-3',
      projectId: 'rehealth-ai',
      moduleId: 'RH5',
      versionTag: 'Win→Mac 接力 · 真机闭环',
      archived: false,
      title: 'Win→Mac 接力 · 在 Mac 常驻服务器部署后端全栈 + 初始化测试库 + 打通 18080 真机闭环',
      body:
        '• 架构决策与持久化定位：2C2G ECS（47.80.30.228）无法承载约 4–6 GB RAM 的全套后端栈，故由本机 Mac（wjmlong_mac）充当 ReHealth 常驻后端服务器（4 容器 + 4 原生服务 + 可选 BFF:8090），ECS 仅保留 Nginx 443 -> 127.0.0.1:18080 SSH 反向隧道转发至 Mac:8080；双仓固定存放于 ~/Projects/rehealth_tongbu 与 ~/Projects/RehealthCore_website（严禁放在 .gemini/antigravity/scratch 等临时目录）。\n' +
        '• 接力分支与克隆命令：双仓均已推送交棒分支 handoff/win-to-mac-20261128（origin/main 992cafab / 1728bd0 刻意保持未动以保护既有基线）。首次克隆请执行：\n' +
        '  cd ~/Projects && git clone -b handoff/win-to-mac-20261128 https://github.com/wjmlong/rehealth_tongbu.git && git clone -b handoff/win-to-mac-20261128 https://github.com/RehealthAI/RehealthCore_website.git\n' +
        '  （若 Mac 此前已克隆过 main，在双仓分别执行 git fetch origin && git checkout -B handoff/win-to-mac-20261128 origin/handoff/win-to-mac-20261128）。\n' +
        '• 接力背景：Windows 交棒机（wjmlong_win，2026-11-27）已完成 7+1+handoff commits 全栈审计加固与 OnePlus 10T Room 17→20 + 游客模式真机回归（详见 docs/跨机接力与山子看板协作指南.md）；Mac 接棒机使用原生 POSIX Bash (.sh) 拉起全栈并打通真机联网闭环。\n' +
        '• Mac 标准拉起顺序（全部使用 .sh，严禁使用 .ps1）：\n' +
        '  1) 初始化 .env 与 17 个 secrets 文件并检查工具链：bash backend/deploy/rehealth/bootstrap-mac-env.sh（如需 AI 健康问答，将 DeepSeek Key 单行写入 secrets/provider_credential）；\n' +
        '  2) 启动 Docker 4 个核心基础设施容器（含 kafka-init）：docker compose --env-file backend/deploy/rehealth/.env -f backend/deploy/rehealth/docker-compose.yml -f backend/deploy/rehealth/docker-compose.local-infra.yml --profile development up -d software-db hardware-db redis kafka kafka-init（按需追加 nacos prometheus grafana；Apple Silicon 保持 Docker Desktop Rosetta/x86_64 模拟开启，Intel Mac 原生运行）；\n' +
        '  3) 初始化全新空库 + QA 种子 + 全部 post-0819 迁移：bash backend/deploy/rehealth/init-mac-databases.sh（导入 01_schema → 03_init_data → 04_test_data + 05_testdata_qa，幂等补齐 V20260821_1..V20260827_1 与 hardware/mysql/V2；开箱即用 QA 账号：App 端 local_app_9101_02、保险端 local_insurance_manager_01，密码均为 123456）；\n' +
        '  4) 同步 CatBoost 模型制品：python3 model-service/scripts/sync_local_artifacts.py --source ~/Projects/RehealthCore_website/backend/models；\n' +
        '  5) Maven 打包最新 JAR 后启动本地 4 服务：bash backend/deploy/rehealth/start-local-apps.sh（拉起 model-service:8000 / pias:8010 / jeecg:8080 / device-service:8091；官网 BFF 可在 ~/Projects/RehealthCore_website 运行 bash scripts/start-local-api.sh --no-reload --background）；\n' +
        '  6) 启动公网 18080 反向隧道：bash tools/dev-tunnel/start_tunnel.sh ~/.ssh/rehealth.pem（配合 caffeinate -dims 防休眠；若遇 502 先 curl 127.0.0.1:8080 再重跑 start_tunnel.sh）。\n' +
        '• 验收标准：127.0.0.1:8000/8010/8080/8091 健康探活 200，https://rehealth.youngjimmy.store/jeecg-boot/ 返回 200，OnePlus 10T 登录 local_app_9101_02（123456）完成注册/登录、Room 上传、真实 rehealth_v2_final.pkl CVD-16 评估、PIAS 归因与干预反馈入库。',
      owner: 'wjmlong_mac',
      stage: '实施中',
      priority: 'Urgent',
      pipeline: 'handoff',
      agent: 'Antigravity',
      customPrompt:
        '请先完整阅读 docs/跨机接力与山子看板协作指南.md（继承 Windows 端全部查漏上下文、真机调试结论与架构决策）；确认双仓位于持久化服务器目录 ~/Projects/rehealth_tongbu 与 ~/Projects/RehealthCore_website（严禁放在 .gemini/antigravity/scratch 等临时目录）；本机 Mac 充当 ReHealth 常驻后端服务器，2C2G ECS（47.80.30.228）仅保留 Nginx 443 -> 18080 SSH 反向隧道转发至 Mac:8080。\n' +
        '注意：origin/main（992cafab / 1728bd0）刻意保持未动以保护既有基线，本次交棒统一使用分支 handoff/win-to-mac-20261128。\n\n' +
        '请严格按以下顺序只读检查并执行（严禁把任何密码/API Key/PEM 内容输出到日志或文档，严禁运行 .ps1）：\n' +
        '1. 在 ~/Projects/ 克隆或切换到交棒分支 handoff/win-to-mac-20261128：\n' +
        '   - 首次克隆：mkdir -p ~/Projects && cd ~/Projects && git clone -b handoff/win-to-mac-20261128 https://github.com/wjmlong/rehealth_tongbu.git && git clone -b handoff/win-to-mac-20261128 https://github.com/RehealthAI/RehealthCore_website.git\n' +
        '   - 若此前已克隆过 main，则在双仓分别执行：git fetch origin && git checkout -B handoff/win-to-mac-20261128 origin/handoff/win-to-mac-20261128\n' +
        '   - 确认 ~/Projects/rehealth_tongbu 已包含 53926a9..61134eb 及 a8f51d1/54e5686/f78784b 与交棒分支指南对齐提交（~/Projects/RehealthCore_website 已包含 0a488a6 与 f1e4c7e scripts/start-local-api.sh），随后运行 bash backend/deploy/rehealth/bootstrap-mac-env.sh 生成 .env 与 17 个 secrets/* 占位并核对 docker/java>=17/mvn/python3/lsof；\n' +
        '2. 运行 docker compose --env-file backend/deploy/rehealth/.env -f backend/deploy/rehealth/docker-compose.yml -f backend/deploy/rehealth/docker-compose.local-infra.yml --profile development up -d software-db hardware-db redis kafka kafka-init（Apple Silicon 确保 Rosetta/模拟开启）；\n' +
        '3. 运行 bash backend/deploy/rehealth/init-mac-databases.sh 初始化全新 MySQL 卷（01_schema → 03_init_data → QA 种子 local_app_9101_02 / local_insurance_manager_01 密码 123456 → V20260821_1..V20260827_1 + hardware V2），确认 TimescaleDB 随 device-service 自动跑完 Flyway V1..V5；\n' +
        '4. 运行 python3 model-service/scripts/sync_local_artifacts.py --source ~/Projects/RehealthCore_website/backend/models 校验并同步 4 个模型制品；\n' +
        '5. 用 mvn -DskipTests package 构建最新 jeecg-system-cloud-start-3.9.2.jar 与 device-service.jar 后执行 bash backend/deploy/rehealth/start-local-apps.sh，检查 .local-runtime/*.out.log 与端口 8000/8010/8080/8091；\n' +
        '6. 执行 bash tools/dev-tunnel/start_tunnel.sh ~/.ssh/rehealth.pem（配合 caffeinate -dims 防休眠），验证 https://rehealth.youngjimmy.store/jeecg-boot/ 返回 200，随后用真机登录 local_app_9101_02 / 123456 按指南 §1.5 清单复测上传、真实 CVD-16 评估、PIAS 归因与干预反馈。',
      branch: 'handoff/win-to-mac-20261128',
      prUrl: '',
      comments: [
        {
          id: 'c-rh3-handoff-20261127',
          actorId: 'wjmlong_win',
          color: '#8b5a3c',
          tag: '请求接力',
          text:
            '【Win→Mac 常驻后端交棒说明】Windows 端已完成 6 域全栈审计加固、OnePlus 10T（1334da01）Room 17→20 + 游客模式真机回归（APK SHA-256 7BE78D52...）与全部 Mac 原生 .sh 脚本，并已推送至双仓交棒分支 handoff/win-to-mac-20261128（origin/main 992cafab / 1728bd0 保持未动）。请在 Mac 持久化目录 ~/Projects/rehealth_tongbu 与 ~/Projects/RehealthCore_website（严禁放入 scratch 临时目录）克隆或切到 handoff/win-to-mac-20261128 并拉起全套常驻后端，ECS（47.80.30.228）仅保留 443->18080 SSH 反向隧道。请先完整阅读 docs/跨机接力与山子看板协作指南.md，再按 bootstrap-mac-env.sh -> Docker 4 容器 -> init-mac-databases.sh -> sync_local_artifacts.py --source ~/Projects/RehealthCore_website/backend/models -> Maven package -> start-local-apps.sh -> start_tunnel.sh 拉起全栈，用 QA 账号 local_app_9101_02 / 123456 走通 §1.5 真机闭环。',
          createdAt: nowIso
        }
      ]
    },
    {
      id: 'RH-4',
      projectId: 'rehealth-ai',
      moduleId: 'RH1',
      versionTag: 'P0 · 硬件真机 QA',
      archived: false,
      title: 'HBand MT116 戒指真机蓝牙连接、锁屏前台常驻采集与离线队列冲刷验收',
      body:
        '• 验收范围（依据 Android-apk/docs/wearable/HBAND_DEVICE_QA.md）：MT116 扫描/认证/画像同步/DeviceFunctionPackage2 ECG 门控、断线重连、锁屏前台服务（3–60 分钟默认 5 分钟）、Room v20→WorkManager 离线上传队列冲刷、ECG/血检/睡眠 allSleepTime 对齐。\n' +
        '• 顺手体验优化：DataScreen.kt（第 620 行、第 1157 行）在设备未连接或能力尚未报告时当前显示「未支持」，需结合连接状态优化为「连接后可用」（仅在已连接且设备明确不支持时才提示未支持）。\n' +
        '• 验收标准：补齐真机实测 logcat/截屏证据（严禁泄露 MAC 与原始健康值）并更新 STATUS.md / HBAND_DEVICE_QA.md。',
      owner: 'wjmlong_win',
      stage: '待验收',
      priority: 'High',
      pipeline: 'handoff',
      agent: 'Antigravity',
      customPrompt:
        '你正在接力执行 ReHealth 卡片 RH-4：HBand MT116 真机 QA 与 DataScreen 未连接文案优化（基于 ~/Projects/rehealth_tongbu 的 handoff/win-to-mac-20261128 分支）。\n' +
        '1. 先阅读 Android-apk/docs/wearable/HBAND_DEVICE_QA.md 与 Android-apk/app/src/main/java/com/rehealth/genie/ui/DataScreen.kt（约 L605-623、L1145-1167）；\n' +
        '2. 将 DataScreen 未连接状态下容易误导用户的「未支持」文案区分为「连接后可用」（已连接但设备未报告该能力时保持「未支持」），并补齐单测与 testDebugUnitTest；\n' +
        '3. 配合连接真机与物理 MT116，按 HBAND_DEVICE_QA.md 执行蓝牙扫描、绑定、锁屏前台常驻采集与离线队列冲刷验证，记录脱敏证据后更新 HBAND_DEVICE_QA.md 与 STATUS.md。',
      branch: 'handoff/win-to-mac-20261128',
      prUrl: '',
      comments: [
        {
          id: 'c-rh4-progress-20261216',
          actorId: 'CoderPKH_win',
          color: '#0e9e8c',
          tag: '进展同步',
          text:
            '【2026-12-14 ~ 12-16 真机与客户端进展（分支 handoff/sync-20261213）】1) OnePlus 10T（CPH2415）与物理 MT116（固件 00.39.01 / 设备号 5865）已打通游客离线扫描、握手、能力读取与 7 天本地数据隔离（6df053bf）；2) 已补齐 registerConnectStatusListener 异步断线感知、readBattery 电量读取、意外掉线退避自动重连、当日 OriginHistory 增量同步、Veepoo 原生查找手表与日常监测开关（自动心率/血压/夜间血氧/抬腕亮屏/久坐提醒）及 ColorOS 后台保活引导（019b24ee, 5186139b），并完成 DataScreen 估算项折叠收敛（45a0f768）；3) 待 Mac 常驻后端（RH-3）上线后补测长时间锁屏 FGS 采集与云端上传队列冲刷闭环。',
          createdAt: nowIso
        }
      ]
    },
    {
      id: 'RH-5',
      projectId: 'rehealth-ai',
      moduleId: 'RHS0',
      versionTag: '2026-12-16 · 合规与保险闭环',
      archived: false,
      title: '合规闭环 · 用户侧自主「撤回保险健康数据授权」接口与 App 入口',
      body:
        '• 代码分支：handoff/sync-20261213（提交 50226669）。\n' +
        '• 全栈落地（跨 RHS0 + RH1 + RH2）：\n' +
        '  1) 契约与门禁：rehealth-mobile-v1.openapi.json 升级至 v1.9.0，新增 POST /rehealth/mobile/insurance/plans/{bindingId}/revoke 及 InsurancePlanRevokeRequestDto / InsurancePlanRevokeResponseDto（零敏感禁用字段，validate_contracts.py 全部通过）；\n' +
        '  2) 后端：InsuranceMobilePlanController + InsuranceMobilePlanService 校验当前登录用户归属（越权返回 403、不存在 404），同一事务内原子更新 plan_binding=unbound + unbound_at、在无其他活跃绑定时写入 consent.status=revoked + revoked_at 并同步 subject/enrollment.consent_status=revoked + 脱敏审计日志，重复调用幂等返回且支持后续重新绑定；\n' +
        '  3) Android：个人页已加入机构计划卡新增「撤回健康数据授权」二次确认弹窗，撤回成功后调用 InterventionFeedbackRepository.cancelPendingForRevokedBinding 将待上传机构反馈置为 superseded 立即停报并刷新保单与有效计划。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: [
        {
          id: 'c-rh5-done-20261216',
          actorId: 'CoderPKH_win',
          color: '#0e9e8c',
          tag: '已完成',
          text: '已完成 OpenAPI v1.9.0 契约、JeecgBoot 原子撤回事务与 Android 二次确认撤回 + Room 待传反馈 superseded 停报闭环（提交 50226669），Maven 与 Android 单测全绿。',
          createdAt: nowIso
        }
      ]
    },
    {
      id: 'RH-6',
      projectId: 'rehealth-ai',
      moduleId: 'RH4',
      versionTag: '2026-12-16 · 官网安全与工作台',
      archived: false,
      title: '睿禾官网生产安全收敛（/api/predict* 鉴权、生产安全门禁、恢复 RWE 页面与非阻塞轻提示）',
      body:
        '• 独立仓库：RehealthCore_website，代码分支 handoff/sync-20261213（提交 86df96c）。\n' +
        '• 核心落地（对应待办清单 §1.4 / §4.3 / §4.7）：\n' +
        '  1) 公开预测接口收敛：/api/predict 与 /api/predict_batch 接入 require_predict_session（校验有效官网 Redis 会话 + POST X-CSRF-Token），消除未认证调用模型推理风险；\n' +
        '  2) 生产启动硬门禁：settings.validate_production_safety() 在 production / staging 强制拒绝开发绕过开关（REHEALTH_PREDICT_PUBLIC_COMPAT、DEV_SCOPE 等）、不安全 Cookie 及通配 CORS；\n' +
        '  3) 恢复「效果评估 / RWE」完整工作台（frontend/insurer_rwe.html + assets/insurer-rwe.js），直连 /api/insurer/workflow 实现研究创建、快照冻结、异步 PSM、结果审核、RWE 报告页内预览/Word 导出与结算包状态机（缺失指标严格显示“待生成 / —”，零伪造数字）；\n' +
        '  4) 全站 14 个 HTML 页面中的阻塞式 alert(...) 统一替换为非阻塞轻提示 window.rhToast / window.rhComingSoon（确认仓库内无残留 pages/ 重复目录），Node 4/4 + Python 156/156 测试全绿。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: [
        {
          id: 'c-rh6-done-20261216',
          actorId: 'CoderPKH_win',
          color: '#0e9e8c',
          tag: '已完成',
          text: '已在 RehealthCore_website 分支 handoff/sync-20261213 完成 /api/predict* 会话+CSRF 鉴权、production/staging 安全门禁、insurer_rwe.html 完整工作台恢复与全站非阻塞 Toast 改造（提交 86df96c）。',
          createdAt: nowIso
        }
      ]
    },
    {
      id: 'RH-7',
      projectId: 'rehealth-ai',
      moduleId: 'RH2',
      versionTag: '2026-12-16 · 保险二期收口',
      archived: false,
      title: '保险服务关系二期（邀请码核销 501 转正、员工离职批量迁移、临时代理到期任务、计划目录编辑停用）',
      body:
        '• 代码分支：handoff/sync-20261213（主仓提交 6dfab8be，官网仓提交 12cc878）。\n' +
        '• 全栈落地（对应待办清单 §1.1 / §1.2 / §3.1）：\n' +
        '  1) 一次性邀请码签发与核销：新增迁移 V20260828_1__insurance_assignment_invite_code.sql（code_hash / target_phone_hash 均为 SHA-256 ascii_bin，不落明文邀请码或手机号；已同步纳入 init-mac-databases.sh），将 POST /rehealth/insurance/v1/assignments/invite-codes 与 POST /rehealth/mobile/insurance/assignments/redeem 由 501 转为真实实现，支持已有 PRIMARY 专员二次确认换人（requiresConfirmation）；\n' +
        '  2) 员工离职批量交接：新增 POST /rehealth/insurance/v1/assignments/offboard，支持一键将离职员工名下全部 active 服务关系批量转移（TRANSFER，自动兼容目标员工已有关系防唯一键冲突）或结束（END）并写逐行 change_log；\n' +
        '  3) 临时代理到期自动失效：新增 InsuranceAssignmentExpiryScheduler 定时扫描 role_type=TEMPORARY 且已过 end_time 的活跃记录，幂等置为 ended 并记录 EXPIRE 变更日志；\n' +
        '  4) 计划目录编辑与停用：新增 GET /plans?includeInactive=true 与 PATCH/PUT /rehealth/insurance/v1/plans/{planId}（停用后阻止新绑定、不影响存量绑定），并在官网 insurer_assignments.html 接通邀请码签发弹窗、离职交接弹窗与计划目录编辑/停用交互。\n' +
        '• 验证基线：validate_contracts.py 80 accepted / 0 rejected；jeecg-module-rehealth 317 passed；官网 Node 4/4 + Python 156/156 passed。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: [
        {
          id: 'c-rh7-done-20261216',
          actorId: 'CoderPKH_win',
          color: '#0e9e8c',
          tag: '已完成',
          text: '已完成 V20260828_1 迁移、邀请码签发/核销 501 转正、离职批量交接、TEMPORARY 到期定时任务、计划目录编辑/停用及官网 BFF+前端工作台闭环（主仓 6dfab8be / 官网仓 12cc878；Mac 部署执行 init-mac-databases.sh 会自动包含 V20260828_1）。',
          createdAt: nowIso
        }
      ]
    },
    {
      id: 'RH-8',
      projectId: 'rehealth-ai',
      moduleId: 'RH5',
      versionTag: 'P0/P1 · 容器与凭据验收',
      archived: false,
      title: 'Device Service TimescaleDB 容器集成测试补跑与云米/阿里云短信真实凭据验收',
      body:
        '• 对应待办清单 §3.2 / §3.3：\n' +
        '  1) 在装有 Docker 引擎的 Mac 接棒机补跑 Device Service TimescaleDB/Testcontainers 集成测试（验证 V4 饮食 hypertable、V5 sleep_total_minutes、压缩/保留策略与混合批次事务回滚）；\n' +
        '  2) 注入真实 REHEALTH_VIOMI_APP_ID / APP_KEY / USER_ID 完成云米绑定与回填联调（不开启未经真机验证的命令码）；\n' +
        '  3) 在 JEECG_SMS_DEV_MODE=false + 真实 Dypnsapi RAM 凭据与签名下验收注册短信发送与 CheckSmsVerifyCode 闭环。',
      owner: 'Horse-Plus7_mac',
      stage: '待核实',
      priority: 'Medium',
      pipeline: 'spec-first',
      agent: 'Default (orchestrator decides)',
      customPrompt: '',
      branch: '',
      prUrl: '',
      comments: []
    },
    {
      id: 'RH-9',
      projectId: 'rehealth-ai',
      moduleId: 'RH1',
      versionTag: '2026-12-16 · 客户端重构 Wave 1',
      archived: false,
      title: 'Android 蓝牙连接持久性/电量/全指标增量同步与 4-Tab 产品主流程重构（WP-1 ～ WP-4）',
      body:
        '• 代码分支：handoff/sync-20261213（本机 D:\\rehealth\\rehealth_tongbu，含前序 6df053bf 游客离线连表及本轮 019b24ee、2b00de12、44bfc215、79b2e618 共 5 个提交）。\n' +
        '• 核心改造：\n' +
        '  1) WP-1（019b24ee）：RealHBandSdkGateway 注册 registerConnectStatusListener 消除蓝牙“假在线”，新增 readBattery 实时电量与充电态；RingViewModel 区分主动断开与意外掉线（2s→5s→12s 退避自动重连 + ON_START 回前台恢复 + 游客当次会话内存重连）；蓝牙连表自动触发全日常体征同步，修复当天二次同步跳过 OriginHistory 的漏数缺陷；\n' +
        '  2) WP-2（2b00de12）：DeviceBindingScreen 默认隐藏产线切换/模拟调试面板（5 连击标题解锁），移除假装饰按钮与常驻确认云端绑定干扰，扫描结果前置首屏，高频后台轮询参数默认折叠；\n' +
        '  3) WP-3（44bfc215）：一级导航从 5 Tab 收敛为「首页 / 数据 / 洞察 / 我的」4 Tab，模型页下沉至个人页二级入口并按实际登录态如实展示云端同步与沙盒/AES-256 凭证保护状态；首页与数据页顶部植入全局 WatchStatusPill 电量状态胶囊，首页新增「今日健康概览」四宫格；\n' +
        '  4) WP-4（79b2e618）：小禾灵问答、拍照识餐与健康洞察页实现游客态及无后端离线温和降级，RHI/RDI/CVD-16 等主标题全面通俗化并清理非 MRD 场景残留“戒指”文案。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: []
    },
    {
      id: 'RH-10',
      projectId: 'rehealth-ai',
      moduleId: 'RH1',
      versionTag: '2026-12-16 · ToC 精品化 Wave 2',
      archived: false,
      title: 'Android ToC 精品化升级：五大指标 24h 交互图表、手表原生控制、主动简报打卡与体检单智能快填（WP-5 ～ WP-8）',
      body:
        '• 代码分支：handoff/sync-20261213（提交 45a0f768、5186139b、d667d695、8274a70b，已覆盖安装至 OnePlus 10T CPH2415 真机实测零崩溃）。\n' +
        '• 核心改造：\n' +
        '  1) WP-5（45a0f768）：新增 MetricDetailScreen 二级详情页，支持心率/血氧/血压（00:00–24:00 手势滑动选点曲线与双值血压胶囊图 + 当日统计与明细 + 页内测量）、睡眠（分期色带 + 近 7 天柱状切换）与步数（8000 步目标环 + 近 7 天趋势）及按日翻页；DataScreen 前置睡眠与活动并将 20 项无创血糖/血液成分/身体成分折叠进「实验室估算指标」；\n' +
        '  2) WP-6（5186139b）：经 javap 字节码核实打通 Veepoo SDK 原生查找手表震动（startFindDeviceByPhone）与日常开关（手表端自动心率/自动血压/夜间自动血氧/抬腕亮屏/久坐提醒/24 小时制，保留原配置不重置）；新增一加 ColorOS / 小米澎湃 / 华为鸿蒙 / vivo 锁屏后台保活引导卡（零高危 Manifest 权限）；\n' +
        '  3) WP-7（d667d695）：首页上线 HomeDailyBriefing 每日主动状态简报与 3 项微行动打卡；Splash 缩短至 1.2s 可点击跳过，首次健康访谈增加「稍后填写」跳过入口；个人页对未绑保单/专员用户默认折叠保险大卡片，并将数据导出（JSON 系统分享）、数据删除（按账号清空本地 Room）、通知设置、关于与双协议弹窗 5 个菜单全量实现为真功能；\n' +
        '  4) WP-8（8274a70b）：新增纯端侧零依赖 LabReportQuickFillParser，支持一键粘贴剪贴板医院电子报告/体检文字自动跳过箭头与参考区间，提取袖带血压、空腹血糖、血脂四项、HbA1c、eGFR、腰围与报告日期回填表单。\n' +
        '• 验证基线：87 测试套件 439 unit tests 100% 通过；assembleDebug + compileReleaseKotlin + validate_contracts.py（77 accepted）全绿。（注：CoderPKH GitHub 账号若尚无 wjmlong/rehealth_tongbu 写权限，推送前需仓库管理员授权或导出 git bundle）。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: []
    },
    {
      id: 'RH-11',
      projectId: 'rehealth-ai',
      moduleId: 'RH1',
      versionTag: '2026-12-16 · 上架合规与交互 Wave 3',
      archived: false,
      title: 'Android 应用商店首次隐私合规门禁（SDK 延迟初始化）、三大主页下拉刷新与邀请码核销闭环',
      body:
        '• 代码分支：handoff/sync-20261213（提交 79ad9a58，已覆盖安装至 OnePlus 10T CPH2415 / Android 15 真机实测冷启动与一键游客入场零崩溃）。\n' +
        '• 核心改造：\n' +
        '  1) 国内应用商店首次隐私弹窗门禁：新增 PrivacyConsentStore + PrivacyConsentGateScreen + ReHealthApplication.onPrivacyConsentGranted()，全新安装未点击「同意并继续」前绝不初始化 Room、EncryptedSharedPreferences/Keystore、WorkManager 后台队列与 Veepoo 蓝牙 SDK（点击「不同意并退出」干净关闭 Activity；存量老版本用户通过纯文件存在性检测平滑升级免重复阻断；同意后登录/注册页默认勾选协议免二次点击）；\n' +
        '  2) 三大主页原生下拉刷新：封装 Material3 ReHealthPullToRefreshBox 并接入首页（连表同步或刷新云端指标/评估）、数据页（触发当日全量体征增量同步，未连表轻提示引导）与洞察页（刷新归因与近期变化）；\n' +
        '  3) 机构一次性邀请码核销 UI：打通 POST /rehealth/mobile/insurance/assignments/redeem（对齐 RH-7 后端契约），个人页「我的服务专员」与 ScanLinkDialog 新增「输入邀请码」分段页签及已有专员更换二次确认（CONFIRM_REPLACE）流程。\n' +
        '• 全栈联测基线：Android 91 测试套件 459 unit tests + assembleDebug 全绿；validate_contracts.py 80 accepted；model-service / device-service / jeecg-module-rehealth（317 passed）全绿。',
      owner: 'CoderPKH_win',
      stage: '已完成',
      priority: 'High',
      pipeline: 'submit-review',
      agent: 'Antigravity',
      customPrompt: '',
      branch: 'handoff/sync-20261213',
      prUrl: '',
      comments: []
    }
  ];
}

function httpRequestJson(urlStr, method = 'GET', bodyObj = null, timeoutMs = 4500) {
  return new Promise((resolve, reject) => {
    const u = new URL(urlStr);
    const mod = u.protocol === 'https:' ? https : http;
    const payload = bodyObj !== null ? Buffer.from(JSON.stringify(bodyObj), 'utf8') : null;
    const req = mod.request(
      {
        protocol: u.protocol,
        hostname: u.hostname,
        port: u.port || (u.protocol === 'https:' ? 443 : 80),
        path: u.pathname + u.search,
        method,
        timeout: timeoutMs,
        headers: payload
          ? {
              'Content-Type': 'application/json; charset=utf-8',
              'Content-Length': payload.length
            }
          : {}
      },
      (res) => {
        const chunks = [];
        res.on('data', (c) => chunks.push(c));
        res.on('end', () => {
          const text = Buffer.concat(chunks).toString('utf8');
          if (res.statusCode < 200 || res.statusCode >= 300) {
            reject(new Error(`HTTP ${res.statusCode} ${urlStr}: ${text.slice(0, 200)}`));
            return;
          }
          try {
            resolve(JSON.parse(text));
          } catch (err) {
            reject(new Error(`Invalid JSON from ${urlStr}: ${err.message}`));
          }
        });
      }
    );
    req.on('timeout', () => {
      req.destroy(new Error(`Request timeout (${timeoutMs}ms): ${urlStr}`));
    });
    req.on('error', reject);
    if (payload) req.write(payload);
    req.end();
  });
}

function encodeWsFrame(opcode, payloadBuf, maskClient = true) {
  const len = payloadBuf.length;
  const maskBit = maskClient ? 0x80 : 0x00;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  if (!maskClient) return Buffer.concat([header, payloadBuf]);
  const maskKey = crypto.randomBytes(4);
  const masked = Buffer.allocUnsafe(len);
  for (let i = 0; i < len; i += 1) {
    masked[i] = payloadBuf[i] ^ maskKey[i & 3];
  }
  return Buffer.concat([header, maskKey, masked]);
}

function tryReadWsFrame(buf) {
  if (buf.length < 2) return null;
  const opcode = buf[0] & 0x0f;
  const masked = (buf[1] & 0x80) !== 0;
  let payloadLen = buf[1] & 0x7f;
  let offset = 2;
  if (payloadLen === 126) {
    if (buf.length < 4) return null;
    payloadLen = buf.readUInt16BE(2);
    offset = 4;
  } else if (payloadLen === 127) {
    if (buf.length < 10) return null;
    const big = buf.readBigUInt64BE(2);
    if (big > 16n * 1024n * 1024n) throw new Error('WebSocket frame too large');
    payloadLen = Number(big);
    offset = 10;
  }
  const maskLen = masked ? 4 : 0;
  const totalLen = offset + maskLen + payloadLen;
  if (buf.length < totalLen) return null;
  let payload = buf.subarray(offset + maskLen, totalLen);
  if (masked) {
    const mask = buf.subarray(offset, offset + 4);
    const unmasked = Buffer.allocUnsafe(payloadLen);
    for (let i = 0; i < payloadLen; i += 1) unmasked[i] = payload[i] ^ mask[i & 3];
    payload = unmasked;
  }
  return { opcode, payload, rest: buf.subarray(totalLen) };
}

function sendWsSequence(hubBaseUrl, messages, timeoutMs = 8000) {
  return new Promise((resolve, reject) => {
    const u = new URL(hubBaseUrl);
    const isSecure = u.protocol === 'https:';
    const mod = isSecure ? https : http;
    const key = crypto.randomBytes(16).toString('base64');
    let settled = false;
    let sock = null;
    let recvBuf = Buffer.alloc(0);
    const receivedTypes = [];

    const timer = setTimeout(() => {
      if (!settled) {
        settled = true;
        try { sock?.destroy(); } catch {}
        reject(new Error(`WebSocket sequence timeout after ${timeoutMs}ms`));
      }
    }, timeoutMs);

    const finish = (err = null) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      try {
        if (sock && !sock.destroyed) {
          sock.write(encodeWsFrame(0x08, Buffer.alloc(0), true));
          sock.end();
        }
      } catch {}
      if (err) reject(err);
      else resolve(receivedTypes);
    };

    const req = mod.request({
      protocol: u.protocol,
      hostname: u.hostname,
      port: u.port || (isSecure ? 443 : 80),
      path: '/ws?actor=' + encodeURIComponent(messages[0]?.actorId || 'wjmlong_win') + '&v=4.5.1',
      method: 'GET',
      timeout: timeoutMs,
      headers: {
        Connection: 'Upgrade',
        Upgrade: 'websocket',
        'Sec-WebSocket-Version': '13',
        'Sec-WebSocket-Key': key
      }
    });

    req.on('upgrade', (_res, socket, head) => {
      sock = socket;
      socket.setNoDelay(true);
      if (head && head.length) recvBuf = Buffer.from(head);

      const pump = () => {
        while (recvBuf.length > 0) {
          let frame;
          try {
            frame = tryReadWsFrame(recvBuf);
          } catch (err) {
            finish(err);
            return;
          }
          if (!frame) break;
          recvBuf = frame.rest;
          if (frame.opcode === 0x08) {
            finish();
            return;
          }
          if (frame.opcode === 0x09) {
            try { socket.write(encodeWsFrame(0x0a, frame.payload, true)); } catch {}
            continue;
          }
          if (frame.opcode === 0x01) {
            try {
              const msg = JSON.parse(frame.payload.toString('utf8'));
              if (msg?.type) receivedTypes.push(msg.type);
            } catch {}
          }
        }
      };

      pump();
      socket.on('data', (chunk) => {
        recvBuf = Buffer.concat([recvBuf, chunk]);
        pump();
      });
      socket.on('error', (err) => finish(err));

      for (const m of messages) {
        socket.write(encodeWsFrame(0x01, Buffer.from(JSON.stringify(m), 'utf8'), true));
      }
      // 给 hub 处理并落盘的短暂缓冲窗口
      setTimeout(() => finish(), 450);
    });

    req.on('response', (res) => finish(new Error(`WS handshake rejected with HTTP ${res.statusCode}`)));
    req.on('error', (err) => finish(err));
    req.end();
  });
}

function mergeBoardNonDestructively(existingBoard, boardProject, incomingTasks, actorId) {
  const existingProjects = Array.isArray(existingBoard?.projects) ? structuredClone(existingBoard.projects) : [];
  const existingTasks = Array.isArray(existingBoard?.tasks) ? structuredClone(existingBoard.tasks) : [];
  const existingMembers = Array.isArray(existingBoard?.members) ? [...existingBoard.members] : [];
  const existingChecks = existingBoard?.checks && typeof existingBoard.checks === 'object'
    ? structuredClone(existingBoard.checks)
    : {};

  if (actorId && !existingMembers.includes(actorId)) {
    existingMembers.push(actorId);
  }
  for (const t of incomingTasks) {
    if (t.owner && !existingMembers.includes(t.owner)) existingMembers.push(t.owner);
  }

  let projectAction = 'create';
  const projIdx = existingProjects.findIndex((p) => p.id === boardProject.id);
  if (projIdx >= 0) {
    existingProjects[projIdx] = structuredClone(boardProject);
    projectAction = 'update';
  } else {
    existingProjects.push(structuredClone(boardProject));
  }

  const existingById = new Map(existingTasks.map((t) => [t.id, t]));
  const taskOps = [];
  const mergedRhTasks = [];

  for (const nextTask of incomingTasks) {
    const prev = existingById.get(nextTask.id);
    if (!prev) {
      mergedRhTasks.push(structuredClone(nextTask));
      taskOps.push({ id: nextTask.id, action: 'insert', stage: nextTask.stage, moduleId: nextTask.moduleId });
      continue;
    }

    const prevComments = Array.isArray(prev.comments) ? structuredClone(prev.comments) : [];
    const indexById = new Map(prevComments.map((c, idx) => [c.id, idx]));
    for (const c of (nextTask.comments || [])) {
      const existingIdx = indexById.get(c.id);
      if (existingIdx !== undefined) {
        if (String(c.id || '').startsWith('c-rh')) {
          prevComments[existingIdx] = {
            ...prevComments[existingIdx],
            ...structuredClone(c)
          };
        }
      } else {
        indexById.set(c.id, prevComments.length);
        prevComments.push(structuredClone(c));
      }
    }

    const merged = {
      ...prev,
      ...structuredClone(nextTask),
      comments: prevComments,
      agentSession: prev.agentSession || nextTask.agentSession || undefined
    };
    if (!merged.agentSession) delete merged.agentSession;
    mergedRhTasks.push(merged);
    taskOps.push({ id: nextTask.id, action: 'update', stage: merged.stage, moduleId: merged.moduleId });
  }

  const incomingIdSet = new Set(incomingTasks.map((t) => t.id));
  const preservedOtherTasks = existingTasks.filter((t) => !incomingIdSet.has(t.id));

  // 将非 RH-* 既有任务放在原位之后或保留全部顺序，新/更新 RH-* 任务并入
  const finalTasks = [...preservedOtherTasks, ...mergedRhTasks];

  return {
    projectAction,
    taskOps,
    existingProjectsCount: Array.isArray(existingBoard?.projects) ? existingBoard.projects.length : 0,
    existingTasksCount: existingTasks.length,
    preservedOtherTasksCount: preservedOtherTasks.length,
    board: {
      schemaVersion: existingBoard?.schemaVersion || 5,
      updatedAt: Date.now(),
      shadowIntervalMinutes: existingBoard?.shadowIntervalMinutes ?? 10,
      shadowPushRemote: Boolean(existingBoard?.shadowPushRemote),
      members: existingMembers,
      projects: existingProjects,
      tasks: finalTasks,
      checks: existingChecks
    }
  };
}

async function resolveTargetHub(opts) {
  const candidates = opts.hubExplicit
    ? [opts.hub]
    : [opts.hub, opts.localDaemon];

  const errors = [];
  for (const baseUrl of candidates) {
    try {
      const state = await httpRequestJson(`${baseUrl}/api/state`, 'GET');
      if (state && state.board) {
        return { baseUrl, state };
      }
      errors.push(`${baseUrl}: /api/state missing board`);
    } catch (err) {
      errors.push(`${baseUrl}: ${err.message}`);
    }
  }
  throw new Error(`无法连接山子看板节点:\n  - ${errors.join('\n  - ')}`);
}

function installConfigFile(targetDir) {
  if (!fs.existsSync(targetDir)) {
    throw new Error(`--install-config 目标路径不存在: ${targetDir}`);
  }
  const configsCandidate = path.join(targetDir, 'configs');
  const destDir = path.basename(targetDir).toLowerCase() === 'configs'
    ? targetDir
    : (fs.existsSync(configsCandidate) && fs.statSync(configsCandidate).isDirectory() ? configsCandidate : targetDir);
  const destFile = path.join(destDir, 'rehealth-ai.json');
  fs.copyFileSync(SPEC_PATH, destFile);
  return destFile;
}

function printSummary(hubUrl, state, mergePlan, modeLabel) {
  console.log(`\n=== ReHealth -> 山子看板同步 (${modeLabel}) ===`);
  console.log(`目标看板节点: ${hubUrl} (uiVersion: ${state.uiVersion || 'unknown'})`);
  console.log(`既有项目 (${mergePlan.existingProjectsCount}): ${(state.board?.projects || []).map((p) => p.id).join(', ')}`);
  console.log(`既有卡片总数: ${mergePlan.existingTasksCount}（非 RH-* 卡片 100% 保留: ${mergePlan.preservedOtherTasksCount}）`);
  console.log(`合并后项目数: ${mergePlan.board.projects.length}（rehealth-ai: ${mergePlan.projectAction}）`);
  console.log(`合并后卡片总数: ${mergePlan.board.tasks.length}`);
  console.log(`\nRH-1 .. RH-${mergePlan.taskOps.length} 处理明细:`);
  for (const op of mergePlan.taskOps) {
    console.log(`  - ${op.id.padEnd(5)} [${op.action}] ${op.moduleId.padEnd(4)} -> ${op.stage}`);
  }
}

async function main() {
  const opts = parseArgs(process.argv);
  const { boardProject } = loadProjectSpec();
  const nowIso = new Date().toISOString();
  const rhTasks = buildRehealthTasks(nowIso);

  if (opts.installConfigDir) {
    if (opts.dryRun) {
      console.log(`[dry-run] 跳过 --install-config 复制（如需写入请加 --apply）`);
    } else {
      const copied = installConfigFile(opts.installConfigDir);
      console.log(`已复制项目配置到: ${copied}`);
    }
  }

  const { baseUrl: activeHubUrl, state } = await resolveTargetHub(opts);
  const mergePlan = mergeBoardNonDestructively(state.board, boardProject, rhTasks, opts.actor);

  printSummary(activeHubUrl, state, mergePlan, opts.dryRun ? 'DRY-RUN 预览（未写入）' : 'APPLY 实写同步');

  if (opts.dryRun) {
    console.log('\n[dry-run] 未对任何远端或本地看板写入变更。确认无误后可加 --apply 执行同步。');
    return;
  }

  const wsMessages = [
    { type: 'hello', actorId: opts.actor, activeProjectId: boardProject.id }
  ];
  if (mergePlan.projectAction === 'create') {
    wsMessages.push({
      type: 'project:create',
      project: boardProject
    });
  }
  wsMessages.push({
    type: 'board:sync',
    projects: mergePlan.board.projects,
    tasks: mergePlan.board.tasks,
    members: mergePlan.board.members,
    checks: mergePlan.board.checks,
    toast: `🩺 已非破坏性同步 ReHealth 项目看板（${rhTasks.length} 张卡片）`
  });

  const ackTypes = await sendWsSequence(activeHubUrl, wsMessages);
  const afterState = await httpRequestJson(`${activeHubUrl}/api/state`, 'GET');
  const afterProjects = (afterState.board?.projects || []).map((p) => p.id);
  const afterTasks = afterState.board?.tasks || [];
  const afterRhCount = afterTasks.filter((t) => t.projectId === boardProject.id).length;

  console.log(`\nWebSocket 同步完成（收到帧: ${ackTypes.join(', ') || 'none'}）`);
  console.log(`校验 ${activeHubUrl}/api/state -> 项目: [${afterProjects.join(', ')}], 总卡片: ${afterTasks.length}, rehealth-ai 卡片: ${afterRhCount}`);

  if (afterTasks.length < mergePlan.preservedOtherTasksCount + rhTasks.length) {
    throw new Error(`同步后卡片数异常减少（期望 >= ${mergePlan.preservedOtherTasksCount + rhTasks.length}，实际 ${afterTasks.length}）`);
  }

  // 若本地 daemon 可达且不同于当前 activeHubUrl，非破坏性镜像到 /api/save-board
  if (opts.localDaemon && opts.localDaemon !== activeHubUrl) {
    try {
      const localState = await httpRequestJson(`${opts.localDaemon}/api/state`, 'GET', null, 1500);
      if (localState?.board) {
        await httpRequestJson(`${opts.localDaemon}/api/save-board`, 'POST', {
          projects: afterState.board.projects,
          tasks: afterState.board.tasks,
          members: afterState.board.members,
          checks: afterState.board.checks
        }, 2500);
        console.log(`已非破坏性镜像到本机看板: ${opts.localDaemon}/api/save-board`);
      }
    } catch {
      console.log(`本机看板 ${opts.localDaemon} 当前未启动或不可达，已跳过本地镜像。`);
    }
  }

  if (opts.bindLocal) {
    const bindPayload = {
      targetRepoPath: REPO_ROOT,
      configName: 'rehealth-ai.json',
      teamHubUrl: activeHubUrl
    };
    const bindRes = await httpRequestJson(`${opts.localDaemon}/api/bind-repo`, 'POST', bindPayload, 3000);
    console.log(`已绑定本机山子看板仓库到 ${REPO_ROOT}（当前项目报告: ${bindRes?.live?.project || 'ok'}）`);
  }
}

main().catch((err) => {
  console.error(`\n[ERROR] ${err.message}`);
  process.exit(1);
});
