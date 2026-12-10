# Mind Canvas 开发与验收任务书

> 项目：AI 辅助绘画心理分析科研训练\
> 日期：2026-12-10\
> 目标：在周日中期答辩前实现可独立启动、真实持久化、能够现场演示的基础业务闭环。\
> 依据：`docs/SPEC/system-design.md`。本文只定义**当前编码交付范围与验收条件**；完整业务语义、数据库字段、OpenCV 公式和 DASS-21 规则以系统设计文档为准。

## 1. 任务目标与边界

实现下列真实调用链：

```text
HTTP 客户端 / Swagger / curl
  |
  v
Spring Boot
  ├─ POST /subjects ────────────────────────────> MySQL: subject
  ├─ POST /subjects/{subjectId}/cases ─────────> MySQL: analysis_case
  ├─ PUT /cases/{caseId}/artwork
  |     ├─ 校验并保存图片 ───────────────────────> 本地文件
  |     ├─ 写入 Artwork ────────────────────────> MySQL: artwork
  |     └─ 调用 FastAPI POST /analyze ──────────> OpenCV
  |             └─ 写入 ArtworkAnalysis ────────> MySQL: artwork_analysis
  ├─ PUT /cases/{caseId}/assessment ───────────> DASS-21 规则 → MySQL: assessment
  └─ GET /cases/{caseId} ──────────────────────> 查询并聚合已有结果
```

**完成标准不是“代码文件已经创建”，而是在真实 MySQL、真实文件系统和独立启动的 FastAPI 进程上完成上述闭环。** 禁止通过预写死的 JSON、Mock 图像服务、内存 Map 或伪造测试结果替代真实集成。

本次**不实现**：RAG、LLM 调用、Report 生成与查询、微信小程序、Appointment 业务接口、公众心理测评页面、对象检测或模型训练。`report` 与 `appointment` 的表结构可以随数据库脚本创建，但无须实现 Controller/Service。

## 2. 文档与设计优先级

1. `docs/SPEC/system-design.md` 是领域关系、DDL、HTTP 语义、OpenCV 指标、DASS-21 题号映射的唯一事实来源。
2. 本文是本次开发的交付范围和验收标准。设计文档包含的**未来接口不等于本次必做功能**。
3. 遇到真正矛盾时，不得暗中改变题目分组、数据库关系或上传语义；在交付说明中记录冲突和处理依据。可自行决定类名、包结构、实现顺序及合理的局部工程细节。
4. 先检查仓库已有代码及文档，再决定新增文件；不覆盖现有的人工成果、研究资料或未提交更改。

## 3. 技术约束与推荐环境

| 组成 | 要求 |
| --- | --- |
| 核心服务 | Java 21 + Spring Boot，使用 Maven 管理依赖；以工程能够实际构建运行为准 |
| 业务存储 | MySQL 8，持久化必须真实发生；禁止以 H2/内存容器冒充最终验收 |
| 图像服务 | Python 3.11+、FastAPI、Uvicorn、OpenCV、NumPy；如需 EXIF 处理可使用 Pillow |
| 文件存储 | 本地磁盘，路径由服务端生成，数据库只保存相对 `storage_key` |
| 交互方式 | HTTP 接口；可使用 curl、HTTP 客户端或 Swagger 演示，不要求图形前端 |
| 运行方式 | 两个独立服务进程 + MySQL；不要求 Docker、容器编排或云部署 |

### 3.1 运行环境前置条件与职责

- 支持 Windows 原生运行 Java 后端和图像服务，或使用 Ubuntu WSL2；Ubuntu 中的 `/mnt/d/mind-canvas` 与 Windows IDEA 打开的 `D:\mind-canvas` 是同一份文件。端到端验收脚本同时支持 Windows 与 WSL，分别使用 `.venv-win` 和 `.venv`；MySQL 客户端须可用，并通过 `MYSQL_DEFAULTS_FILE` 指定本机私有连接文件。
- 在将编码任务交给 OWL 前，由环境准备方提供 Ubuntu 中可用的 Linux JDK 21、可运行的 Maven，以及已验证能从 Ubuntu 登录的 MySQL 8 数据库和项目专用账号。现有 Windows MySQL 可以复用，不要求在 Ubuntu 再安装一套数据库服务。
- 开始编码前确认 `java -version`、`javac -version`、`mvn -v`，并用实际项目账号执行 `SELECT VERSION(), DATABASE(), CURRENT_USER()`。仅端口可达不算数据库登录成功；此环境检查也不代替后续业务集成验收。
- WSL2 使用 NAT 网络时，Ubuntu 的 `127.0.0.1` 指向 Ubuntu 自身。复用 Windows MySQL 时，应使用经过验证的宿主机地址；地址可能随 WSL 重启变化，不在代码中写死。仅当数据库与 Java 同在 Ubuntu，或已实际验证镜像网络的 localhost 连接时，才使用 `127.0.0.1:3306`。
- OWL 负责项目实现、Maven 依赖及项目内 Python 虚拟环境/依赖、启动和验收；无需重复安装已准备好的系统服务。若前置检查失败，明确报告环境问题和未验证内容，不以 Mock 替代集成验证。

### 3.2 项目结构与配置

建议仓库结构（不是强制逐文件模板）：

```text
mind-canvas/
├── docs/
│   └── SPEC/
│       ├── system-design.md
│       └── development.md
├── backend/                  # Spring Boot / Maven
├── image-service/            # FastAPI / OpenCV
├── db/                       # 建表 SQL 或等价可重复初始化手段
├── tests/                    # 测试或验收脚本（按需）
└── README.md
```

建议默认端口：Spring Boot `8080`、FastAPI `8000`、MySQL `3306`；应能通过配置覆盖。下例适用于第 3.3 节已验证的本机镜像网络环境；其他机器须按实际数据库位置调整地址：

```text
SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3306/mind_canvas
SPRING_DATASOURCE_USERNAME=mind_canvas_app
SPRING_DATASOURCE_PASSWORD=...
APP_IMAGE_SERVICE_BASE_URL=http://127.0.0.1:8000
APP_FILE_STORAGE_ROOT=/mnt/d/mind-canvas/data
```

提供不含真实凭据的配置示例；不要把密码、API 密钥或个人数据提交到 Git。禁止在默认工程启动时依赖尚未实现的 LLM、RAG 或微信小程序。

数据库建表可使用一份明确的 SQL 初始化脚本，或与当前项目技术选型一致的简单建表方式；**不为此引入新的迁移框架或复杂部署系统**。创建的业务数据在 Spring Boot 进程重启后应仍然存在。

### 3.3 本机已准备的环境（2026-12-10）

- Ubuntu 已安装 Linux OpenJDK `21.0.13.1`，`JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`。用户的 Bash 登录与交互终端会加载相应 Java 环境。
- Maven 复用现有发行包 `/mnt/d/maven/apache-maven-3.9.16` 的 Linux `bin/mvn` 脚本；已确认它使用 Ubuntu JDK 运行，无须再下载一份 Maven。
- WSL 已启用镜像网络（Windows 用户目录的 `.wslconfig` 中为 `networkingMode=mirrored`），Ubuntu 可通过 `127.0.0.1:3306` 访问现有 Windows `MySQL80` 服务（MySQL `8.0.44`）。未在 Ubuntu 新建 MySQL 服务端。
- 已创建项目库 `mind_canvas` 和专用账号 `mind_canvas_app@localhost`；账号只具有项目库权限。业务表仍由 OWL 根据设计文档建立。
- 私有连接配置为 `$HOME/.config/mind-canvas/env.sh`，原生 MySQL 客户端配置为同目录的 `mysql.cnf`；目录权限 `700`、配置文件权限 `600`，均在仓库外。不要输出、复制到提交内容或覆盖这些凭据。

在 Ubuntu 中启动开发终端或 OWL 前执行：

```bash
cd /mnt/d/mind-canvas
source "$HOME/.config/mind-canvas/env.sh"
```

上述配置导出 Java/Maven 环境及第 3.2 节中的应用环境变量；项目密码由私有配置提供。可用以下命令检查，不输出密码：

```bash
java -version
javac -version
mvn -v
mysql --defaults-extra-file="$HOME/.config/mind-canvas/mysql.cnf" \
  --execute="SELECT VERSION(), DATABASE(), CURRENT_USER();"
```

系统依赖安装时，原 Ubuntu HTTP 软件源连接失败，已切换为清华 Ubuntu HTTPS 镜像并保留发行版签名验证；原软件源备份在 `/etc/apt/ubuntu.sources.before-mind-canvas`。

环境准备已实际通过 Maven 依赖下载、Java 21 编译、Java JDBC 登录，以及项目库内临时表的建表、增删改查和删除检查；临时文件与探针表均已清理，检查摘要在 `$HOME/.config/mind-canvas/environment-check.json`。本节记录本机环境基线，不代表 Spring Boot、FastAPI 或业务主链路已经实现或验收通过。

### 3.4 本地配置与跨平台启动

- 运行后端时显式加载 Spring Boot 原生本地配置。Windows 使用 `config/application-windows-local.properties`，WSL 使用 `config/application-wsl-local.properties`；两者均由 Git 忽略，示例文件以 `.properties.example` 结尾并提交。
- 本机私有副本已配置项目账号。Windows 执行 `scripts/start-backend.ps1`，WSL 执行 `bash scripts/start-backend.sh`；脚本通过 `SPRING_CONFIG_ADDITIONAL_LOCATION` 加载本地文件。使用已构建 JAR 时分别添加 `-UseJar` 或 `--jar`。
- IDEA 可选择共享的 `Mind Canvas Backend (Windows)` 运行配置（`.run/`），使用 Windows JDK 21。配置只引用本地文件路径，不存密码。
- Windows 图像服务使用独立的 `image-service/.venv-win`，由 `scripts/start-image-service.ps1` 启动；可直接在 IDEA 的 PowerShell Terminal 中运行，无需 Python 插件，也无需 WSL 图像服务。
- `app.file-storage.root` / `APP_FILE_STORAGE_ROOT` 必须为绝对路径。Windows 使用 `D:/mind-canvas/data`，WSL 使用 `/mnt/d/mind-canvas/data`，指向同一份数据；缺失或相对路径须在启动时明确报错，不能默默随工作目录变化。
- `.env.example` 只是可覆盖变量的清单，Spring Boot 不自动读取 `.env`；需要显式导出变量，或采用上述原生配置方式。完整启动步骤见仓库 `README.md`。

## 4. 当前必须交付的接口

仅以下 Spring Boot 接口属于本次任务的必需范围；名称、路径、核心字段遵循 `system-design.md`。

| 方法 | 路径 | 必须行为 |
| --- | --- | --- |
| `POST` | `/subjects` | 服务端生成 UUIDv4，写入 `subject`，返回 ID 与时间；`201` |
| `POST` | `/subjects/{subjectId}/cases` | 校验 Subject 存在，创建并关联 Case；`201` |
| `GET` | `/cases/{caseId}` | 按已知 ID 聚合 Case、Artwork、ArtworkAnalysis、Assessment；不存在的子对象返回 `null`，动态计算 `readyForReport` |
| `PUT` | `/cases/{caseId}/artwork` | 收 `multipart/form-data` 的 `file`，校验、文件落盘、Artwork 入库，并实际调用 FastAPI 分析；返回明确的 `analysisReady` |
| `POST` | `/artworks/{artworkId}/analysis` | 已存在分析结果可直接返回；缺失时读取已保存文件调用 FastAPI 并持久化；失败不删除已保存图片 |
| `PUT` | `/cases/{caseId}/assessment` | 接收 21 个整数答案，按固定规则服务端计分，保存/覆盖唯一 Assessment，返回三个维度的换算分 |

FastAPI 必需接口：

| 方法 | 路径 | 必须行为 |
| --- | --- | --- |
| `POST` | `/analyze` | 接收 multipart 图片，执行系统设计第 8 节的真实 OpenCV 预处理及全部指标计算，返回 camelCase JSON |
| `GET` | `/health` | 返回简单健康响应，便于区分服务未启动与业务输入错误 |

可做但**不作为完成条件**：`GET /subjects/{subjectId}/cases`、`GET /artworks/{artworkId}/content`、Swagger UI。不得因这些接口耽误必做闭环。

### 4.1 上传与重试语义

- 仅接收实际可解码的 JPG/PNG，大小最多 `10 MiB`；图像宽高各不小于 `256 px`、解码像素不超过 `2000 万`。服务器不得仅凭文件名后缀判定类型。
- 受控 Demo 的图像必须是**完整纸张/画布**，四周自然留白保留；不实现自动找纸、透视矫正、复杂阴影校正。
- Spring Boot 在保存或替换前独立完成文件体积、实际格式、可解码性、最小宽高、像素总数及非动图等全部基础校验，不依赖 FastAPI 可用。任一基础校验失败或新文件保存失败时，原文件、Artwork 元数据及原分析结果均保留。新图像通过这些校验并成功保存后，数据库应有 Artwork 记录。本地使用 `data/artworks/{subjectId}/{caseId}/{artworkId}.jpg|.png` 或同等相对目录结构。
- 如 FastAPI 不可用或分析失败，图片与 Artwork 仍保留、ArtworkAnalysis 不存在，接口如实返回 `analysisReady: false`（或可明确识别的失败响应），后续通过重试接口修复。不得把分析失败伪装成完整成功。
- 覆盖同一 Case 的画作时**保留原 `artwork.id`**；合法新图先安全落盘，再更新存储记录，旧分析必须失效，分析结果必须对应新图片。旧文件在更新成功后清理，避免积累孤儿文件。报告存在时禁止修改（尽管本次不实现报告生成）。
- 若重试时已有 ArtworkAnalysis，直接返回结果即可，不应每次无条件重复图像计算。
- 当前只考虑**单实例、单操作者、串行操作**；不要求并发上传锁、消息队列、乐观锁或分布式事务。

### 4.2 图像计算的唯一依据

完全执行 `system-design.md` 第 8 节的固定规则：EXIF 方向纠正、透明通道合成白色画布、长边大于 1024 时等比例缩小、灰度、3×3 GaussianBlur、Otsu 反色二值化、8 连通域去噪、Canny(mask, 50, 150)。透明 PNG 与相同可见笔画的白底 PNG 应得到相同指标；全透明空白图不得生成正常分析结果。

至少返回全部指标：

```text
width, height,
foregroundRatio,
bboxWidthRatio, bboxHeightRatio,
centerX, centerY,
leftRatio, centerRatio, rightRatio,
upperRatio, middleRatio, lowerRatio,
edgeDensity, connectedComponentCount
```

所有位置统计基于**保留留白的完整画布**，不允许在笔画 bounding box 裁切后再计算 `centerX`/`centerY`。三区比例以**前景像素总数**为分母，各方向三区之和约等于 1。不得对图像指标生成心理诊断、抑郁/焦虑预测或虚构识别到的房树人部件。

### 4.3 DASS-21 的唯一依据

- 输入是按原始题序排列的恰好 21 个整数，单项只能为 0、1、2、3；不接受缺题、非整数或客户端提供的“已计算分数”。
- 维度题号：Depression `3,5,10,13,16,17,21`；Anxiety `2,4,7,9,15,19,20`；Stress `1,6,8,11,12,14,18`，均为**1 起始题号**。
- 持久化三个维度的 `2 × 原始维度求和`，取值范围均为 0–42。
- 本次不输出面向公众的心理疾病结论，也不需要实现等级解释、心理咨询建议或大模型分析。

## 5. 必须遵守的工程约束

- 领域关系和唯一约束遵循设计文档；可使用简单 Controller → Service → Repository 组织代码，不要求固定类层级或复杂模式。
- 不增加账号注册、登录、JWT、RBAC、Redis、RabbitMQ、MinIO、向量数据库、通用表单引擎、事件总线、任务调度或“预留扩展框架”。
- 不允许擅自将 Spring Boot 改为其他后端语言，或将 FastAPI 图像服务与 Java 服务合并。
- 对外输入必须校验；不存在的资源应返回 `404`，明显非法参数返回一致的 `400/422`，不能以 `500` 代替业务输入错误。
- FastAPI 是独立计算服务，不写 MySQL、不保存用户身份，不调用 LLM。
- 可编写必要的异常处理、日志和测试，但不为答辩原型建立大而全的通用错误框架。
- 不必做同一 Case 的并发正确性保证，演示操作串行执行；但不得以此为由忽略上传/替换的单线程数据一致性。
- 仅使用自制测试图片、虚构问卷答案或授权测试样本；不上传真实用户的敏感心理信息。

## 6. 验收用例（必须真实执行）

### A. 服务与数据库

1. 能独立启动 MySQL、FastAPI、Spring Boot；FastAPI `GET /health` 成功，Spring Boot 启动日志无连接/建表错误。
2. 数据库按设计建立表及关键约束；至少 `subject`、`analysis_case`、`artwork`、`artwork_analysis`、`assessment` 五张核心表参与真实增删改查。`report`、`appointment` 可只建表。
3. 数据不是内存假数据；重启 Spring Boot 后仍能按相同 Case ID 查询先前保存的内容。

### B. 业务主链路

1. `POST /subjects` → 获得有效 UUID；`POST /subjects/{id}/cases` → 获得关联该 Subject 的 Case ID。
2. 在新 Case 上执行 `GET /cases/{id}` → `artwork`、`artworkAnalysis`、`assessment` 均为 `null`，`readyForReport=false`。
3. 上传有效白底深色几何图或自制 HTP 图 → 本地磁盘实际有图片，MySQL 有 Artwork，FastAPI 收到真正图片并返回指标，MySQL 有 ArtworkAnalysis。
4. 再次 `GET /cases/{id}` → 有 artwork 与 artworkAnalysis；未提交问卷前 `assessment=null`、`readyForReport=false`。
5. 提交有效 DASS-21 答卷 → 数据库保存答案和三个分数；再查询 Case → 包含对应 Assessment 且 `readyForReport=true`。

### C. DASS-21 确定性测试

| 测试输入 | 预期 Depression | 预期 Anxiety | 预期 Stress |
| --- | ---: | ---: | ---: |
| 全部 21 题为 `0` | 0 | 0 | 0 |
| 全部 21 题为 `3` | 42 | 42 | 42 |
| 仅第 3 题为 `2` | 4 | 0 | 0 |
| 仅第 2 题为 `1` | 0 | 2 | 0 |
| 仅第 1 题为 `3` | 0 | 0 | 6 |
| `[0,1,2,3,0,1,2,0,1,2,3,0,1,2,0,1,2,3,0,1,2]` | 20 | 16 | 18 |

另测：只有 20 道题、答案包含 `-1` 或 `4`、答案含字符串/小数，必须返回客户端错误；不写入无效 Assessment。

### D. OpenCV 确定性与边界

1. 同一张有效图片两次调用 `/analyze`，各数值一致（可按浮点容差比较），没有随机性。
2. 全部输出比例均在 `[0,1]`；`leftRatio + centerRatio + rightRatio ≈ 1`，`upperRatio + middleRatio + lowerRatio ≈ 1`；bbox 比例大于 0。
3. 纯白图片、损坏文件、非图片文件、超过上限文件必须得到明确拒绝或失败状态；不得伪造正常统计值。
4. 至少用一张画在左半边的合成图验证 `centerX < 0.5`，确保坐标系未被错误裁切。

### E. 故障恢复与替换

1. FastAPI 停止时上传合法图片：文件及 Artwork 仍保留，ArtworkAnalysis 缺失；重启 FastAPI 后执行 `/artworks/{id}/analysis`，结果成功入库。
2. 在尚无 Report 的 Case 上传另一张合法图片：仍为同一个 Artwork ID，相关元数据变为新图片，旧 ArtworkAnalysis 不再被当作新图片结果；完成后只有与新图片匹配的一条分析记录。
3. 不存在的 Subject / Case / Artwork ID 返回 `404`；格式、解码、体积或尺寸等**基础校验失败**的上传不得破坏原有合法画作及其分析结果。已通过基础校验但在 FastAPI 前景检查中被拒绝的图片，应明确返回 `analysisReady=false`，不产生伪造的 ArtworkAnalysis。
4. 已有合法旧图和旧分析时停止 FastAPI，再上传另一张通过基础校验的新图：Artwork ID 不变，文件与元数据对应新图，旧 ArtworkAnalysis 必须失效，返回 `analysisReady=false`；恢复 FastAPI 并重试后，只能持久化新图的分析结果。此用例必须真实执行，不能只分别测试首次上传失败和成功覆盖。
5. 已有合法旧图和旧分析时，分别用 `128×128` 的可解码 PNG、超过像素上限的图像头、损坏文件尝试覆盖：在替换前拒绝，旧文件内容、Artwork 元数据、原分析结果均保持不变；FastAPI 停止时仍应满足此要求。

验收不可仅用单元测试替代：**必须至少运行一次三服务真实集成的业务主链路，以及一次图像服务故障后恢复的演示。**

## 7. 交付物与验收证据

提交以下交付内容：

- 可构建的 Spring Boot 工程、可启动的 FastAPI 工程，及明确的 MySQL 建表方式。
- `README.md`：依赖准备、数据库创建、配置说明、分别启动 FastAPI 和 Spring Boot 的**实际可运行命令**，以及完整 HTTP 演示顺序。
- 环境变量示例文件（无密码），`.gitignore` 覆盖 `data/`、Python 虚拟环境、构建目录、日志和私密配置。
- 与上述 C/D/E 验收点对应的测试代码或可重复执行脚本；必要时提供自制测试图生成方法。
- 最终交付说明：实际执行过哪些启动/测试命令、各项是否通过、数据库和文件落盘证据、剩余问题及不能完成的原因。

**禁止仅声称“已测试”“已跑通”却不执行命令。** 若环境缺少 MySQL、依赖无法下载或服务无法启动，须准确说明未验证部分；不能用 Mock 的通过情况冒充真实集成通过。

## 8. Agent 执行规则（OWL 与 Codex 共用）

1. 先阅读 `docs/SPEC/system-design.md` 与本文件，确认第 3.1 节的环境前置条件并检查仓库现状，形成简短可执行计划。
2. 自主决定具体实现顺序、代码分层、测试工具和排错方式；不要请求逐个文件的人工指令。
3. 优先实现最短完整纵向链路，再完善必要错误处理与测试；不得提前实现未来模块。
4. 每实现一个连贯的子功能即可运行可用测试，出现错误应阅读实际报错、定位原因、修复后复测；不要无根据地反复重试或扩大重构范围。
5. 复用第 3.1 节已准备并验证的 JDK、Maven 和 MySQL 连接；可安装项目级依赖、创建项目内 Python 虚拟环境，不擅自安装系统级服务或改变机器全局配置。在交付说明中记下实际环境、所用命令及缺失依赖。
6. 不修改与本项目无关的文件；不得删除已有代码或研究资料以规避失败。不要为了使测试通过而削弱断言或写死输出。
7. 输出可供人工复核的最终报告：完成项、未完成项、实际运行命令、测试结果、错误修复概况。最终状态以执行记录为准，不以生成代码行数为准。
8. 若 OWL 与 Codex 分别执行此任务，应使用相互独立的工作区和相同的初始仓库状态；不得将一方已生成的代码或测试结论直接视为另一方的成果。

## 9. 完成判定

只有同时满足以下条件，才可宣称“答辩基础链路完成”：

- 6 个 Spring Boot 必需接口和 2 个 FastAPI 接口行为符合设计；
- 数据确实写入 MySQL，图片确实落本地磁盘；
- Spring Boot 实际请求 FastAPI，OpenCV 返回并持久化全部规定指标；
- DASS-21 固定计分测试通过；
- `GET /cases/{caseId}` 能聚合已保存的业务结果；
- 图像服务失败后可恢复，图片覆盖不会保留不匹配的旧分析；
- 有可复现的启动和验收命令，以及明确、真实的执行结果。

若存在未通过项，按实际情况报告“部分完成”，不要为了赶答辩将未实现功能写成已完成。
