# Windows 备用后端部署指南（一键接管 `rehealth.youngjimmy.store`）

当 Mac 常驻后端离线或公网 `https://rehealth.youngjimmy.store/jeecg-boot/` 出现 `502 Bad Gateway` 时，可在任意一台 **Windows 10/11（建议 16 GB 内存，可用内存 ≥ 6 GB）** 上部署完整的备用后端，并通过 SSH 反向隧道无缝接管 ECS（`47.80.30.228:18080`）。

---

## 一、备用 Windows 机器前置依赖

1. **Docker Desktop for Windows**（开启 WSL2 后端并保持运行，用于跑 MySQL 8.4 + TimescaleDB + Redis + Kafka 4 个基础设施容器）。
2. **JDK 17**（Temurin 17）与 **Apache Maven 3.9+**（如果直接把当前机器的 `d:\rehealth\.local\` 一起拷过去，脚本会自动识别内置便携版 JDK 17、Maven 和 Python，免重新安装）。
3. **Python 3.11+**（并在 `model-service\.venv` 安装好依赖，或直接拷贝 `.local\model`）。
4. **ECS SSH 私钥 `rehealth.pem`**（仅在需要打通公网 `https://rehealth.youngjimmy.store/jeecg-boot/` 时需要；纯局域网/本机调试不需要）。

---

## 二、准备代码与 Python 环境

### 方式 A（推荐，最快）：直接拷贝当前开发机目录
将当前机器的 `d:\rehealth\rehealth_tongbu`、`d:\rehealth\RehealthCore_website`（含真实 CatBoost 模型文件）和 `d:\rehealth\.local`（含便携版 JDK 17 / Maven / Python 虚拟环境 / m2 依赖缓存）拷贝到备用 Windows 机的同一目录（如 `D:\rehealth\`），**无需重新下载依赖**。

### 方式 B：在备用机全新克隆
```powershell
mkdir D:\rehealth
cd D:\rehealth
git clone -b handoff/sync-20261213 https://github.com/wjmlong/rehealth_tongbu.git
git clone -b handoff/sync-20261213 https://github.com/RehealthAI/RehealthCore_website.git
```
若未拷贝 `.local\model`，需创建一次 Python 虚拟环境：
```powershell
cd D:\rehealth\rehealth_tongbu\model-service
python -m venv .venv
.\.venv\Scripts\pip install -r requirements.txt
.\.venv\Scripts\pip install -r ..\rehealth-algorithms\requirements.txt
```

---

## 三、一条命令启动完整备用后端

在备用 Windows 机打开 **PowerShell**（确保 Docker Desktop 已启动）：

```powershell
cd D:\rehealth\rehealth_tongbu

# 仅拉起本机全栈后端（端口 8000 / 8010 / 8080 / 8091）
powershell -NoProfile -ExecutionPolicy Bypass -File .\backend\deploy\rehealth\deploy-win-backup-backend.ps1

# 如需同时打通公网 https://rehealth.youngjimmy.store/jeecg-boot/（传入 rehealth.pem 路径）
powershell -NoProfile -ExecutionPolicy Bypass -File .\backend\deploy\rehealth\deploy-win-backup-backend.ps1 -TunnelKeyPath "C:\keys\rehealth.pem"
```

该一键脚本会自动完成以下 6 步（全部幂等，可重复执行）：
1. 调用 `bootstrap-win-env.ps1` 生成 `.env` 和 17 个 `secrets/*`（如需要 AI 问答，把 DeepSeek API Key 单行写入 `backend\deploy\rehealth\secrets\provider_credential`）；
2. 拉起 Docker 4 个核心基础设施容器（`software-db` / `hardware-db` / `redis` / `kafka` / `kafka-init`）；
3. 调用 `init-win-databases.ps1` 等待数据库就绪，自动导入基础表、QA 种子账号，并幂等补齐全部迁移脚本（含 `V20260821_1` ～ `V20260828_1` 与 `hardware/mysql/V2`）；
4. 自动从兄弟目录 `RehealthCore_website\backend\models` 同步 4 个 CatBoost 模型制品到 `model-service\models`；
5. 自动用 Maven 打包 `device-service.jar` 与 `jeecg-system-cloud-start-3.9.2.jar`（后续重启可加 `-SkipBuild` 秒级启动）；
6. 调用 `start-local-apps.ps1` 启动 4 个后端服务并自动轮询探活；若传入 `-TunnelKeyPath`，同步建立 `18080 -> 8080` 公网反向隧道。

---

## 四、注册、登录与联调验证

- **免阿里云短信注册**：`start-local-apps.ps1` 默认开启 **`JEECG_SMS_DEV_MODE=true`**。手机端注册页填入任意 11 位合规手机号 → 点击「获取验证码」→ 输入固定验证码 **`123456`** → 设置密码，即可无阿里云短信正常注册并自动登录。
- **开箱即用 QA 测试账号**（密码均为 **`123456`**）：
  - App 端：`local_app_9101_02`
  - 保险端：`local_insurance_manager_01`
- **常用运维命令**：
  ```powershell
  # 停止 4 个本地后端进程
  powershell -NoProfile -ExecutionPolicy Bypass -File .\backend\deploy\rehealth\stop-local-apps.ps1

  # 单独重连公网 18080 反向隧道（设置开机自启可运行 tools\dev-tunnel\install_startup.ps1）
  powershell -NoProfile -ExecutionPolicy Bypass -File .\tools\dev-tunnel\start_tunnel.ps1 -KeyPath "C:\keys\rehealth.pem"

  # 探活公网地址（返回 200 即接管成功）
  Invoke-WebRequest -Uri "https://rehealth.youngjimmy.store/jeecg-boot/rehealth/mobile/health" -UseBasicParsing
  ```
- **日志排查**：所有服务日志与 PID 位于 `backend\deploy\rehealth\.local-runtime\*.log`。
- **注意防冲突**：同一时间只能有一台机器（Mac 或 Windows 备用机）占用 ECS 的 `18080` 反向隧道端口；若 Mac 恢复上线，先在备用 Windows 机停止 `ssh` 隧道即可切回。
