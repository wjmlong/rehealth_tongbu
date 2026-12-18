# ReHealth 190 + 47.80.30.228 运维手册

## 架构拓扑
- **公网 TLS 边缘（阿里云轻量 `47.80.30.228`）**：宝塔 Nginx `:443`（Let's Encrypt 自动续期）→ `127.0.0.1:18080` → `frps (:7000, TLS + 127.0.0.1 绑定)`。
- **核心业务与数据节点（AI Lab `10.16.16.190`）**：
  - 应用目录：`/home/lab/apps/rehealth`
  - 持久化数据/凭据/模型/备份/归档：`/home/lab/data/rehealth`
  - 公网 API 入口（经 `frpc` `rehealth-api` 映射至 `47.80.30.228:18080`）：`127.0.0.1:18085` / `10.16.16.190:18085` (`rehealth-edge`)
  - 内网官网与保险工作台：`http://10.16.16.190:18086` (`rehealth-website-web`)
  - 内部容器网络：`rehealth-net`（由 Docker `172.29/172.30` 地址池自动分配，符合 `docker-network-guard` 策略）

## 日常运维命令
```bash
# 查看全栈健康状态与公网探活
bash /home/lab/apps/rehealth/ops/healthcheck.sh

# 查看日志
docker compose -f /home/lab/apps/rehealth/docker-compose.190.yml logs -f --tail=100 jeecg-boot
docker compose -f /home/lab/apps/rehealth/docker-compose.190.yml logs -f --tail=100 device-service model-service pias

# 重启全部服务
docker compose -f /home/lab/apps/rehealth/docker-compose.190.yml --env-file /home/lab/apps/rehealth/.env up -d

# 手动备份 MySQL + TimescaleDB（另已配每日 03:30 cron，保留 14 天）
bash /home/lab/apps/rehealth/ops/backup.sh
```

## 热导入原 Mac 外部凭据与数据库
待原 Mac 打包出 DeepSeek / 视觉 / 阿里云号码认证 Key 或历史库转储后，执行：
```bash
bash /home/lab/apps/rehealth/ops/import-mac-bundle.sh \
  --secrets-dir /tmp/mac-secrets \
  --enable-vision \
  --enable-real-sms --sms-sign "<阿里云赠送签名>"
```
（如同时迁移旧库，追加 `--mysql-dump /path/to/rehealth_software.sql.gz --pg-dump /path/to/rehealth_hardware.pgdump`）

## 账号与联调说明
- 初始开启 `JEECG_SMS_DEV_MODE=true`：App 注册页任意合规手机号输入验证码 `123456` 即可完成注册登录。
- 内置 QA 账号（密码 `123456`）：
  - App 端：`local_app_9101_02`
  - 保险工作台：`local_insurance_manager_01`
