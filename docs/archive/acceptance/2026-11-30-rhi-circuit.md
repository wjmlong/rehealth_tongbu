# CVD 制品不可用期间的 RHI 业务 503

2026-11-30，上海时间。本机独立开发栈，合成账号通过 `/sys/mLogin` 登录。PR #5 的 origin 分支及本地基线均为 `bfd2059dc85181c26a27dcbc50fd6c8f70a43205`。改变行为的是 Jeecg 提交 `89fe4302`。模型服务使用实际 Python RHI 实现，CVD 缺少审核制品。这里验收的是服务端远端预览；手机复测单独记录。

## 同输入对照

全部 Jeecg POST 均经过同一受认证客户端链路。表内的两层响应依次表示 HTTP 状态及 Jeecg 业务码。出站数取自隔离模型实例 `/metrics` 的 `rehealth_model_requests_total` 差分；上游 HTTP 状态与错误码另由本地 ASGI 观察器读取。直连对照单独计数。未记录健康值、会话或用户标识。

| 请求或故障 | #5 | 修复版 |
|---|---|---|
| 相同 28 日预热 | 200/200，28 次 RHI 出站 | 200/200，28 次 RHI 出站 |
| 重放旧宿主探针，连续三次 CVD | Jeecg 均 200/500，模型均 422，随后 RHI 28/28 | 同基线 |
| 连续三次合法首页 CVD | Jeecg 均 200/500，模型三次 503，均为 `model_unavailable` | 同基线，并发三次同样触发保护 |
| 此时直接向模型提交同一批日输入，按 Jeecg 规则补第 7 日历史 | 28/28 成功 | 28/28 成功 |
| 冷却中经 Jeecg 重放相同 RHI 批次 | **200/503，无结果、0 次出站** | **200/200，28 次出站，28 组等级、显示分、置信度全部匹配** |
| 随即再试 CVD | 200/500，0 次 CVD 出站 | 200/500，0 次 CVD 出站；成功的 RHI 未清除 CVD 保护 |
| 等待 31 秒，再试 RHI 和 CVD | RHI 200/200、28 次出站；CVD 再次出站，模型 503 | 同基线 |

首页回放包含今日行为、最近对话、CVD、recent、CVD、档案、最近访谈、最近风险、今日干预、CVD 和远端 RHI。recent 走真实 Device Service 及 TimescaleDB，其他移动路由走同一 Jeecg。七个 GET 均为 200/200。并发变体同时提交三个 CVD 请求；Java 回归测试另用屏障确保三条 CVD 请求在途时也可完成 RHI。Jeecg 批量入口按日调用模型，观察到重复提交仍新增 28 次上游调用。首页的 Compose effect 依赖同步时间、指标计数、档案更新时间及刷新键；`RemotePhmService` 对超时最多尝试两次，业务 500 会返回失败。前次手机记录没有 effect 标记，无法从时间戳给每一条 CVD 请求指定具体触发键。

## 原因

基线每个 `ModelHttpTransport` 只有一个 `ModelServiceCircuitBreaker`。在 #5 临时构建中只在原来的同步计数、打开、拒绝和重置分支输出事件及对象实例标签。下面摘自独立服务的真实日志。首个拒绝对应 RHI，第二个对应 CVD 重试。同一时间模型侧仍可逐日处理完整 RHI 序列。

```text
15:52:59.274  key=shared instance=68f9c3bc failure 1
15:52:59.353  key=shared instance=68f9c3bc failure 2
15:52:59.421  key=shared instance=68f9c3bc failure 3 / opened
15:52:59.516  key=shared instance=68f9c3bc rejected (RHI)
15:52:59.527  key=shared instance=68f9c3bc rejected (CVD retry)
15:53:30.755  key=shared instance=68f9c3bc reset on RHI success
```

旧探针把空的 `featureQuality` 放在请求外层，模型校验要求 `featureVector.featureQuality` 覆盖全部 16 个字段。重放观察到三次 HTTP 422，Java 将其归为远端拒绝，计数没有增长。合法的无表请求允许 16 个字段缺失，但每项都要有质量来源与状态。它通过校验，到达 CVD 执行层并收到 HTTP 503。仅直调 Python 也不会改变 Java 客户端的状态。前次手机现场缺少 Java 实例日志，以上因果链由本次同基线重放验证。

修复将熔断状态按 `HttpModelServiceClient` 中固定的上游 URI 分开。CVD 的键是模型地址加 `/v1/cvd/risk/evaluate`，RHI 的键是同一地址加 `/v2/rhi/evaluate`。在另一份只增加日志的修复构建中，实际 CVD 实例标签为 `77203dd5`，第三次失败打开，第四次在本地拒绝。其间 RHI 的 28 次调用全部由另一个实例 `1e2c3a5` 放行。交付 JAR 的串行、并发两种回放均独立通过。请求 ID 和用户都不进入键。客户端继续复用连接；超时、状态分类、阈值和冷却均沿用原实现。没有新增配置或依赖。

## 反向用例和恢复

- 无登录凭据调用移动 RHI 返回 HTTP 401、业务 401，结果为空。
- RHI 的单个空对象触发模型校验 422，Jeecg 返回 200/503、空结果。随后有效输入 28/28 成功。
- 实际停止隔离的 model-service 进程。CVD 返回 200/500，连续四次 RHI 均为 200/503，均无结果。重启同一端口后，直连模型 RHI 立即 200，经 Jeecg 在 RHI 冷却期内仍为 200/503；31 秒后同一批 28 个结果全部匹配。CVD 缺制品继续 200/500。
- 新增的两条 Java 回归在基线分别捕获 RHI 被其他路由拦截、服务整体断连时第二个端点被误报为既有熔断。修复版 SpringCloud 构建的 293 个测试全部通过。
- 重新从 Android JVM 生成的 28 组夹具与此前手机试验使用的导出文件逐字节一致。导出文件 SHA-256 为 `03862ce9dd372997ffbdabe675e721238c18f1d1b1cfd33977673e7158b7883b`。独立端云比较还覆盖原始分、五个域、置信等级、缺失/低置信字段及 18 个边界。契约门禁 77/77。

## 复核

在仓库根目录执行。Maven 使用 JDK 17，Android 使用本机 SDK，Python 使用安装了 model-service 依赖的环境。先导出 JVM 夹具，再以同一文件验证两版服务。

```sh
mvn -f backend/jeecg-boot/pom.xml -PSpringCloud -pl jeecg-server-cloud/jeecg-system-cloud-start -am package
export REHEALTH_RHI_FIXTURE_OUTPUT=/tmp/rhi-qa-days.json
(cd Android-apk && bash gradlew :app:testDebugUnitTest --tests '*RhiParityFixtureTest' --rerun-tasks)
PYTHONPATH=model-service python backend/qa/compare_rhi_fixture.py "$REHEALTH_RHI_FIXTURE_OUTPUT"
python backend/contracts/scripts/validate_contracts.py
```

在专用目录启动[本地后端](../../../backend/deploy/rehealth/README.md)，MySQL 使用[QA 种子](../../../sql/README.md)，Redis 和 TimescaleDB 均独立。Device Service 使用同一 Jeecg 的内部身份 API 及配对凭据，readiness 应为 UP。模型使用 development，`REHEALTH_CVD_ARTIFACT_ROOT` 指向空目录，保持 Demo 禁用。启动 Jeecg 时将 `REHEALTH_MODEL_SERVICE_BASE_URL` 指向此模型；使用上面生成的 `jeecg-system-cloud-start-3.9.2.jar`。本次分别使用回环 Jeecg 39712、设备 39713、模型 39717。真机现有 #5 QA 包只需在其独立测试栈替换 Jeecg。

向环境注入种子账号的 `RHI_QA_USER` 和 `RHI_QA_PASSWORD`。在独占的 model-service 上运行脚本，避免其他探针污染计数。每次从新启动的 Jeecg 开始，脚本会自行登录、请求 28 日预热、重放旧探针、验证阈值及 31 秒恢复。

```sh
python backend/qa/replay_rhi_circuit.py "$REHEALTH_RHI_FIXTURE_OUTPUT" \
  --jeecg-port 39712 --device-port 39713 --model-port 39717 --expect shared
# 换入修复版 Jeecg，沿用上述依赖及同一个夹具文件。
python backend/qa/replay_rhi_circuit.py "$REHEALTH_RHI_FIXTURE_OUTPUT" \
  --jeecg-port 39712 --device-port 39713 --model-port 39717 --expect isolated
# 重新启动修复版 Jeecg 后测试并发。
python backend/qa/replay_rhi_circuit.py "$REHEALTH_RHI_FIXTURE_OUTPUT" \
  --jeecg-port 39712 --device-port 39713 --model-port 39717 --expect isolated --concurrent
```

此验证覆盖开发预览模式。staging 和 production 的 RHI 预览发布限制仍由模型端执行。未加载审核 CVD 制品，未验收临床评分、生产路由或真实用户数据。
