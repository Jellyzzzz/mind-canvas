# 交付说明（2026-12-10）

本文保留 OWL 首次交付的执行记录；后续跨平台配置与透明 PNG 修复的最新验证见末尾“修复补充”。权威需求见
`docs/SPEC/system-design.md` 与 `docs/SPEC/development.md`。

## 1. 完成结论

答辩基础链路已完成并在真实 MySQL 8、真实本地文件系统、独立 FastAPI 进程上通过端到端验收：

```text
Subject -> AnalysisCase -> Artwork + LocalFileStorage
                        -> FastAPI/OpenCV -> ArtworkAnalysis
                        -> DASS-21 Assessment -> GET /cases/{caseId}
```

- Spring Boot 必需接口 6 个，FastAPI 必需接口 2 个，均已实现。
- 数据真实写入 MySQL；图片落盘为 `data/artworks/{subjectId}/{caseId}/{artworkId}.jpg|png`。
- DASS-21 固定向量全部通过。
- FastAPI 停机、恢复、图片覆盖、非法替换保护均真实执行通过。
- Spring Boot 重启后仍可用同一 Case ID 查询先前保存的画作、分析和量表分数。
- 未使用 Mock 图像服务、内存 Map、预写死 JSON 或伪造数据库结果。

## 2. 实现范围

### Spring Boot

| 接口 | 行为 |
| --- | --- |
| `POST /subjects` | UUIDv4 + 服务端时间写入 `subject`，201 |
| `POST /subjects/{subjectId}/cases` | 校验 Subject 存在后创建 Case，201 |
| `GET /cases/{caseId}` | 聚合 Case/Artwork/Analysis/Assessment；缺失子对象为 `null`；动态 `readyForReport` |
| `PUT /cases/{caseId}/artwork` | 独立基础校验、原子落盘、Artwork 入库/覆盖、旧分析失效、真实调用 FastAPI；返回 `analysisReady` |
| `POST /artworks/{artworkId}/analysis` | 已有分析直接返回；缺失时读取已保存文件重算并入库 |
| `PUT /cases/{caseId}/assessment` | 严格校验 21 个 0–3 整数，服务端按固定题号计分并覆盖保存 |

其他实现要点：

- `db/schema.sql` 是唯一建表脚本，Spring 启动时以 `CREATE TABLE IF NOT EXISTS` 幂等执行。
- `FileStorage` 抽象 + `LocalFileStorage`；数据库只存相对 `storage_key`，路径穿越被拒绝。
- 覆盖画作保留原 `artworkId`，新旧文件扩展名可不同；成功后删除旧文件，数据库元数据与新文件一致。
- 文件替换与 `artwork_analysis` 删除在同一数据库事务中；文件与数据库之间使用临时文件、备份恢复和失败清理。
- 报告表存在记录时，画作上传与量表提交返回 409。
- 不存在资源 404；非法 UUID/答案/图片基础校验 400；FastAPI 前台检查失败 422（重试接口）；服务不可用 502。

### FastAPI / OpenCV

- `POST /analyze`：执行文档第 8 节的固定顺序（EXIF 方向、长边 1024 缩放、灰度、3×3 高斯、
  Otsu 反色、8 连通去噪、Canny(mask, 50, 150)），返回全部 15 个 camelCase 指标。
- `GET /health`。
- 独立重复基础校验：空文件、10 MiB、真实 JPEG/PNG、格式、宽高 ≥256、像素 ≤2000 万、非动图；
  空白图/前景不足返回 422。
- 不连接 MySQL、不保存图片、不调用 LLM。

## 3. 实际环境与命令

```text
WSL2 Ubuntu，项目路径 /mnt/d/mind-canvas
OpenJDK 21.0.13.1 LTS
Apache Maven 3.9.16
MySQL 8.0.44，项目库 mind_canvas，项目账号 mind_canvas_app@localhost
Python 3.12.3；image-service/.venv
FastAPI 0.115.12 / Uvicorn 0.34.2 / OpenCV 4.11.0 / NumPy 2.2.5 / Pillow 11.2.1
Spring Boot 3.5.16
```

每个终端先加载私有环境（内容不在仓库内）：

```bash
cd /mnt/d/mind-canvas
source "$HOME/.config/mind-canvas/env.sh"
```

实际执行并通过的命令：

```bash
# Spring Boot 单元测试
cd backend && mvn -B test
# Tests run: 16, Failures: 0, Errors: 0

# FastAPI 单元测试
cd image-service && .venv/bin/python -m pytest
# 13 passed

# 构建可运行 jar
cd backend && mvn -B -DskipTests package

# 启动 FastAPI（终端 1）
cd image-service && .venv/bin/uvicorn app.main:app --host 127.0.0.1 --port 8000

# 启动 Spring Boot（终端 2）
cd /mnt/d/mind-canvas && java -jar backend/target/mind-canvas-backend-0.1.0.jar

# 端到端验收（终端 3；脚本自行启动/停止/重启 FastAPI）
image-service/.venv/bin/python tests/e2e.py
# All 156 checks passed.
```

`tests/e2e.py` 最终一次执行的完整输出保存于 `/tmp/e2e-final.log`（临时文件，不提交）。
脚本自行生成全部合成图片，不使用真实受测者素材。

## 4. 验收证据

### 4.1 数据库与文件

```sql
-- 执行 SELECT COUNT(*) 于各表：
subject 5, analysis_case 5, artwork 4, artwork_analysis 3, assessment 1
report 0, appointment 0（本次只建表）
```

文件实际存在（示例相对路径）：

```text
data/artworks/{subjectId}/{caseId}/{artworkId}.png   file_size=7435
```

磁盘文件 SHA-256 与上传字节一致；覆盖后用新文件哈希校验，旧文件被清理。

### 4.2 端到端脚本覆盖

`tests/e2e.py` 的 156 项检查全部通过，覆盖：

- 建 Subject/Case、空聚合字段、`readyForReport` 动态计算；
- 上传后磁盘文件、数据库 Artwork/Analysis、`GET /cases/{id}` 聚合一致；
- 文件名/Content-Type 伪装为文本但实际 PNG 时按真实字节接受；
- DASS-21：全 0、全 3、仅第 3 题=2、仅第 2 题=1、仅第 1 题=3、任务书样例答案；
- 20 题、-1、4、字符串、小数答案均 400，且不覆盖已保存的有效答卷；
- OpenCV 重复调用完全一致、三区比例和为 1、比例范围、左半边 `centerX<0.5`；
- 纯白、损坏、128×128、超过 2000 万像素、超过 10 MiB 被拒绝；
- FastAPI 停止时上传：文件与 Artwork 保留、无伪分析、`analysisReady=false`、重试 502；
- FastAPI 重启后重试成功且只保存一条分析；
- 有旧分析时停机覆盖：Artwork ID 不变、旧分析失效、新文件扩展名/内容/元数据一致、旧文件清理；
- 恢复后新分析逐字段等于直接调用 `/analyze` 的结果；
- 基础校验失败（小图/超像素/损坏/超大）在 FastAPI 停止时也不破坏旧文件、元数据和分析；
- 未知 Subject/Case/Artwork 404、非法 UUID 400、报告存在时修改 409。

### 4.3 重启持久化

重启 Spring Boot 后使用验收产生的 Case ID 查询：

```bash
curl --noproxy '*' -sS "http://127.0.0.1:8080/cases/<caseId>"
```

返回仍包含 `artwork`、`artworkAnalysis`、`assessment`（20/16/18）且
`readyForReport=true`、`completedAt=null`；启动日志无数据库连接/建表错误。
本次持久化检查使用的 Case 是合成测试数据。

## 5. 开发过程中修复的问题

1. JDK HttpClient 默认尝试 h2c 升级，Uvicorn 将其视为无效请求，导致 multipart 中缺少 `file`。
   已强制 `HttpClient.Version.HTTP_1_1`，真实上传恢复。
2. Java ImageIO 以 `seekForwardOnly=true` 打开后再调用 `getNumImages(true)` 会抛
   `IllegalStateException`。改为允许 seek 的输入流。
3. 验收脚本中“仅第 3 题”向量误写到了第 1 题索引，已按 1 起始题号修正。
4. 初版 `storage_key` 缺少 `artworks/` 前缀。已修正为
   `artworks/{subjectId}/{caseId}/{artworkId}.ext`，并清理测试数据后完整重跑。
5. 为 ImageIO 不总暴露 APNG 帧数的情况补充 `acTL` 块检测；增加动图拒绝测试。

## 6. 未实现 / 范围外

- RAG、知识库、LLM 报告生成与查询；`report` 仅建表；`AnalysisCase.completed_at` 本阶段保持 `null`。
- 微信小程序、Appointment Controller/Service（表已建）。
- `GET /subjects/{subjectId}/cases`、`GET /artworks/{artworkId}/content`、Swagger UI（可选接口）。
- 登录、JWT、RBAC、并发上传互斥、消息队列、分布式事务、对象存储、向量数据库。
- 自动找纸、透视矫正、复杂阴影校正、房/树/人目标检测或任何心理预测模型。

## 7. 使用限制

- 仅面向本地开发与受控科研答辩演示；UUID 是“持有即访问”的能力凭据，不是正式鉴权。
- DASS-21 仅用于受控研究与后端计算验证，不面向公众自动反馈分数或解释。
- 所有已保存样例均为合成图片与虚构答案；不得上传真实受测者的敏感数据。

## 8. 修复补充（2026-12-10）

### 8.1 本地配置与跨平台启动

- 增加 Windows / WSL 两份原生 Spring `.properties` 配置示例与对应启动脚本。本机私有副本已填写项目专用数据库账号，私有文件不进入 Git 或后端 JAR。
- 启动脚本显式设置 `SPRING_CONFIG_ADDITIONAL_LOCATION`，避免误以为 Spring Boot 会自动读取 `.env`；`.env.example` 仅作环境变量参考。
- 提供 IDEA 普通 Java Application 共享配置 `Mind Canvas Backend (Windows)`。导入 `backend/pom.xml` 并选用 Windows JDK 21 后可使用；本次没有操作 IDEA 界面验证。
- 文件存储根目录必须为绝对路径。Windows 配置为 `D:/mind-canvas/data`，WSL 配置为 `/mnt/d/mind-canvas/data`，两者指向同一份画作。缺失或相对路径在启动时明确报错，避免因工作目录变化找不到历史图片。
- `.gitignore` 补充 `.env.*`、本地 YAML / properties 配置和 `.venv-win/`；配置示例与共享运行配置仍可提交。移除全局 `*.jar` 忽略，Maven 构建产物仍由 `target/` 规则排除。

从仓库根目录启动后端（图像服务仍须按 README 单独启动）：

```powershell
# Windows；JAR 已由本次构建生成
.\scripts\start-backend.ps1 -UseJar
```

```bash
# Ubuntu / WSL
bash scripts/start-backend.sh --jar
```

### 8.2 透明 PNG 业务修复

EXIF 方向校正后，先将带 Alpha 通道或调色板透明信息的图片合成到白色画纸，再转换 RGB。透明像素隐藏的 RGB 不再被识别为墨迹；相同可见笔迹的透明 PNG 与白底 PNG 得到相同指标，完全透明的空白图片返回 `NO_FOREGROUND`。

新增 RGBA、调色板透明 PNG、完全透明空白图及存储路径约束测试，并将透明图上传、查询和空白替换后的状态纳入端到端验收。

### 8.3 本次验证结果

| 验证 | 结果 |
| --- | --- |
| Maven `package`（含 Java 单元测试） | 构建成功，17 项通过 |
| 图像服务 pytest | 16 项通过 |
| Windows 原生 Java 后端 + WSL 图像服务 + Windows MySQL | 171 项端到端检查全部通过 |
| WSL Java 后端加载 WSL 本地配置 | 启动并连接 MySQL 成功；复核使用端口 18080 |
| 切换到 WSL 后查询 Windows 后端创建的案例 | 分析与量表仍可查询，分数 20 / 16 / 18，画作文件仍存在于同一存储目录 |
| Git 忽略与凭据检查 | 16 个规则样例符合预期；实际密码不在可提交文件中，私有配置不在 JAR 中 |

两种后端脚本均从 `backend/` 子目录调用 JAR 模式验证，存储路径不随调用目录变化。以上为混合环境验证，后续全 Windows 验证见 8.4；IDEA 图形界面未实际操作。临时验收服务在验证后已停止，现有 MySQL 与 Owl 进程保留。

### 8.4 Windows 原生图像服务与 IDEA 启动补充（2026-12-11）

- 已创建独立的 `image-service/.venv-win`，使用 Windows Python 3.12.4 安装项目固定版本依赖，`pip check` 通过；不复用 WSL 虚拟环境。
- 新增 `scripts/start-image-service.ps1`，固定解释器与工作目录，默认监听 `127.0.0.1:8000`，可从 IDEA 的 PowerShell Terminal 调用，无需 Python 插件。
- 该脚本已从 `backend/` 子目录调用验证，`/health` 返回成功，进程使用 Windows Python。Windows Maven 的 `package` 与后端默认 `spring-boot:run` 启动方式也已验证通过。
- README 增补 IDEA 打开仓库根目录、导入 Maven、选择 Windows JDK 21、先启动图像服务再运行 Java 的具体步骤，以及共享运行配置未显示时的手动配置字段。当前没有 Web 首页，访问后端根路径 404 属于预期。
- 端到端验收脚本增加 Windows 解释器选择和进程停止支持；本次使用其真实服务启动、停止与业务请求辅助函数完成下列全 Windows 联调。

| 本轮验证 | 结果 |
| --- | --- |
| Windows JDK 21 / Maven 构建及 Java 单元测试 | 构建成功，17 项通过 |
| Windows Python 图像服务单元测试 | 16 项通过 |
| Windows Java + Windows FastAPI / OpenCV + Windows MySQL | 20 项业务联调检查通过 |
| 原生业务覆盖 | 透明图与白底图指标一致、上传分析、原始文件落盘、量表 20 / 16 / 18、聚合查询、停机覆盖、Windows 图像进程停止与重启、重试恢复、透明空白图拒绝 |

本轮 20 项联调与上一轮 171 项完整端到端验收分别记录，未声称在 Windows 重跑完整 171 项。全部运行服务可直接使用 Windows 环境；Owl 本身仍可留在 Ubuntu 中开发同一仓库。临时测试后端和图像服务均已停止，便于用户从 IDEA 自行启动。
