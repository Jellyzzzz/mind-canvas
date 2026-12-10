# Mind Canvas

AI 辅助绘画心理分析科研训练原型。当前实现的是答辩基础业务闭环：

```text
HTTP 客户端
  -> Spring Boot（业务、DASS-21 计分、MySQL、本地文件存储）
  -> FastAPI + OpenCV（图像预处理与视觉统计指标）
  -> MySQL（subject / analysis_case / artwork / artwork_analysis / assessment）
  -> 本地磁盘（data/artworks/{subjectId}/{caseId}/{artworkId}.jpg|png）
```

本次**未实现** RAG、LLM 报告生成与查询、微信小程序、Appointment 业务接口、公众心理测评页面。
`report`、`appointment` 只创建表，供后续里程碑使用。

> 本项目只用于本地开发与受控科研演示，不是诊断工具，也不能公开提供心理测评服务。
> 详见 [研究使用限制](#9-研究使用限制)。

## 目录结构

```text
mind-canvas/
├── backend/                 Spring Boot 3.5 / Java 21 / Maven
├── image-service/           FastAPI + OpenCV 图像服务及 pytest
├── db/schema.sql            MySQL 建表脚本（Spring 启动时也会幂等执行）
├── tests/e2e.py             可重复执行的三服务端到端验收脚本
├── config/                  Windows / WSL 本地配置示例（私有副本忽略提交）
├── scripts/                 显式加载本地配置的后端启动脚本
├── .run/                    IDEA 共享运行配置（不包含凭据）
├── docs/SPEC/               系统设计与开发任务书
├── .env.example             环境变量示例（无真实凭据）
└── README.md
```

## 1. 环境要求

| 组件 | 要求 |
| --- | --- |
| JDK | 21（`java -version`、`javac -version`） |
| Maven | 3.9+（`mvn -v`） |
| MySQL | 8.x，使用项目专用账号 |
| Python | 3.11+（本项目在 3.12 验证） |
| 端口 | Spring Boot `8080`、FastAPI `8000`、MySQL `3306`（均可配置） |

本机（WSL2 Ubuntu）的已准备环境：

```bash
cd /mnt/d/mind-canvas
source "$HOME/.config/mind-canvas/env.sh"   # JDK、Maven 与本项目数据库等私有变量

java -version
javac -version
mvn -v
mysql --defaults-extra-file="$HOME/.config/mind-canvas/mysql.cnf" \
  --execute="SELECT VERSION(), DATABASE(), CURRENT_USER();"
```

`$HOME/.config/mind-canvas/` 下的配置文件和数据库密码**不在仓库内，也不要提交**。
其他机器按第 3 节准备本地配置；`.env.example` 仅列出可覆盖配置的环境变量，不会被 Spring Boot 自动读取。

## 2. 数据库初始化

创建数据库与专用账号（示例，请替换密码）：

```sql
CREATE DATABASE IF NOT EXISTS mind_canvas CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'mind_canvas_app'@'localhost' IDENTIFIED BY '<your-password>';
GRANT ALL PRIVILEGES ON mind_canvas.* TO 'mind_canvas_app'@'localhost';
```

业务表有两种等价方式：

1. Spring Boot 启动时自动执行 `db/schema.sql`（打包为 `classpath:db/schema.sql`，全部为 `CREATE TABLE IF NOT EXISTS`）。
2. 手动执行：

```bash
mysql --defaults-extra-file=... mind_canvas < db/schema.sql
```

`subject`、`analysis_case`、`artwork`、`artwork_analysis`、`assessment` 参与真实业务读写；
`report`、`appointment` 本次只建表。

## 3. 配置

推荐使用 Spring Boot 原生的本地 `.properties` 文件。仓库只提交不含密码的示例：

- Windows：`config/application-windows-local.properties.example`
- WSL：`config/application-wsl-local.properties.example`

首次配置时，复制对应文件并填写项目账号密码。本机这两份私有文件已经准备好，重复操作不要覆盖已有密码：

```powershell
# Windows PowerShell
if (-not (Test-Path -LiteralPath config/application-windows-local.properties)) {
    Copy-Item config/application-windows-local.properties.example config/application-windows-local.properties
}
```

```bash
# Ubuntu / WSL
test -e config/application-wsl-local.properties || \
  cp config/application-wsl-local.properties.example config/application-wsl-local.properties
```

私有副本由 Git 忽略。启动脚本通过 `SPRING_CONFIG_ADDITIONAL_LOCATION` 显式加载它；不依赖系统全局环境变量，也不需要把密码写进 IDEA 运行配置。

两份配置必须使用各自系统中的**绝对存储路径**，但指向同一目录：

| 运行 Java 的系统 | `app.file-storage.root` |
| --- | --- |
| Windows | `D:/mind-canvas/data` |
| Ubuntu / WSL | `/mnt/d/mind-canvas/data` |

缺失或相对存储路径会在启动时明确报错，不再随启动目录创建不同的 `data`。更换电脑或移动仓库后应更新这些路径。

也可显式设置以下环境变量覆盖配置：

| 变量 | 示例 |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://127.0.0.1:3306/mind_canvas` |
| `SPRING_DATASOURCE_USERNAME` | `mind_canvas_app` |
| `SPRING_DATASOURCE_PASSWORD` | `<password>` |
| `APP_IMAGE_SERVICE_BASE_URL` | `http://127.0.0.1:8000` |
| `APP_FILE_STORAGE_ROOT` | Windows `D:/mind-canvas/data`；WSL `/mnt/d/mind-canvas/data` |
| `SERVER_PORT` | `8080`（可选） |

`APP_FILE_STORAGE_ROOT` 必须为绝对路径；数据库仍只保存相对 `storage_key`。单独创建 `.env` 不会加载它，须选择上述原生配置方式或将变量真正导出到启动进程。

## 4. 安装 Python 依赖

```bash
cd image-service
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt -r requirements-dev.txt
```

若也在 Windows 原生运行图像服务，应创建独立虚拟环境，不能复用 WSL 的 `.venv`：

```powershell
py -3.12 -m venv image-service/.venv-win
& .\image-service\.venv-win\Scripts\python.exe -m pip install -r image-service/requirements.txt -r image-service/requirements-dev.txt
```

本机已准备好该 Windows 虚拟环境并完成图像服务验证；正常启动可直接使用第 5 节的脚本，无须重复安装。

如果发行版 Python 缺少 `pip`/`ensurepip`，可先安装 `python3-venv`，或在本机采用的做法：

```bash
python3 -m venv --without-pip .venv
curl -fsSL https://bootstrap.pypa.io/get-pip.py -o /tmp/get-pip.py
.venv/bin/python /tmp/get-pip.py
.venv/bin/python -m pip install -r requirements.txt -r requirements-dev.txt
```

## 5. 启动服务

**终端 1：FastAPI / OpenCV**

```bash
cd /mnt/d/mind-canvas/image-service
.venv/bin/uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Windows 原生图像服务的等价命令为：

```powershell
cd D:\mind-canvas
.\scripts\start-image-service.ps1
```

脚本固定使用 Windows 的 `.venv-win`，无需手动激活虚拟环境；可用 `-Port 8001` 更改监听端口，并同步修改后端的图像服务地址。Windows 与 WSL 的虚拟环境需要分别安装依赖，因为其中包含系统专用的 Python 可执行文件和 OpenCV 扩展。

也可以让 Windows 运行 Java、WSL 运行图像服务；本机已启用 WSL 镜像网络，均使用 `127.0.0.1:8000`。

健康检查：

```bash
curl --noproxy '*' http://127.0.0.1:8000/health
# {"status":"ok","service":"image-service"}
```

**终端 2：Spring Boot**

Windows PowerShell，在仓库根目录执行：

```powershell
.\scripts\start-backend.ps1
```

Ubuntu / WSL，在仓库根目录执行：

```bash
bash scripts/start-backend.sh
```

两个脚本都会显式加载本机配置并使用固定的绝对存储目录，可从其他工作目录通过脚本绝对路径调用。配置文件不存在时会立即给出提示。

或先构建，再通过同样的配置入口运行 JAR：

```bash
mvn -f backend/pom.xml package
bash scripts/start-backend.sh --jar
```

```powershell
.\scripts\start-backend.ps1 -UseJar
```

**IDEA 原生 Windows 启动（Java、图像服务、MySQL 都在 Windows）：**

1. 用 IDEA 打开仓库根目录 `D:\mind-canvas`，保留 `.run/` 和 `config/` 在项目根目录下。右键 `backend/pom.xml`，选择 **Add as Maven Project（添加为 Maven 项目）**，等待依赖同步完成。
2. 打开 **File → Project Structure → Project SDK**，选择 Windows JDK 21。本机路径为 `C:\Program Files\Eclipse Adoptium\jdk-21.0.8.9-hotspot`；Maven 的 Importer / Runner JRE 也选项目 JDK。
3. 确认 Windows 的 `MySQL80` 服务处于运行状态。本机 `config/application-windows-local.properties` 已配置项目账号，后端启动会读取它。
4. 在 IDEA 的 **Terminal** 中使用 PowerShell，在仓库根目录执行 `.\scripts\start-image-service.ps1`。看到 `Uvicorn running on http://127.0.0.1:8000` 后保留此终端运行，无需 Python 插件。
5. 在右上角运行配置选择 **Mind Canvas Backend (Windows)**，点击运行或调试。后端监听 `8080`；该配置采用普通 Java Application 类型，无需 Spring Boot 专用运行插件。
6. 用浏览器访问 `http://127.0.0.1:8000/health` 检查图像服务；后端控制台出现 `Started MindCanvasApplication` 表示启动完成。当前只实现后端接口，没有首页，直接打开 `http://127.0.0.1:8080/` 返回 404 属于预期。

如果运行配置没有自动出现，在 **Run → Edit Configurations → + → Application** 新建，填写：

| 字段 | 值 |
| --- | --- |
| Main class | `com.mindcanvas.MindCanvasApplication` |
| Use classpath of module | `mind-canvas-backend` |
| JRE | Windows JDK 21 |
| Working directory | `D:\mind-canvas` |
| Environment variables | `SPRING_CONFIG_ADDITIONAL_LOCATION=file:D:/mind-canvas/config/application-windows-local.properties` |

共享配置位于 `.run/`，只引用私有配置路径，不包含密码。停止时先停止 IDEA 后端，再在图像服务终端按 `Ctrl+C`。同一端口只启动一个实例，切换到全 Windows 运行时应先停止已有 WSL 图像服务。

启动日志应出现 `Started MindCanvasApplication`，且没有数据库连接或建表错误。
Spring Boot 启动时会幂等执行 `db/schema.sql`。

## 6. HTTP 演示顺序

以下变量在 Bash 中依次执行：

```bash
BASE=http://127.0.0.1:8080

# 1. 创建匿名 Subject
SUBJECT=$(curl --noproxy '*' -sS -X POST "$BASE/subjects" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
echo "$SUBJECT"

# 2. 创建 Case
CASE=$(curl --noproxy '*' -sS -X POST "$BASE/subjects/$SUBJECT/cases" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
echo "$CASE"

# 3. 查看空 Case：artwork/artworkAnalysis/assessment 均为 null，readyForReport=false
curl --noproxy '*' -sS "$BASE/cases/$CASE" | python3 -m json.tool

# 4. 上传完整画布图片（仅 JPEG/PNG，<=10 MiB，宽高 >=256px，<=2000 万像素）
#    图片四周留白必须保留，不要裁到笔画 bbox
curl --noproxy '*' -sS -X PUT \
  -F "file=@/path/to/your-drawing.png;type=image/png" \
  "$BASE/cases/$CASE/artwork" | python3 -m json.tool

# 响应中的 artworkId 可用于分析失败后的重试
# ARTWORK=<artworkId>
# curl --noproxy '*' -sS -X POST "$BASE/artworks/$ARTWORK/analysis"

# 5. 提交 DASS-21（恰好 21 个 0-3 整数，按原题序）
curl --noproxy '*' -sS -X PUT \
  -H 'Content-Type: application/json' \
  -d '{"answers":[0,1,2,3,0,1,2,0,1,2,3,0,1,2,0,1,2,3,0,1,2]}' \
  "$BASE/cases/$CASE/assessment" | python3 -m json.tool

# 6. 聚合查询：包含 artwork、artworkAnalysis、assessment，readyForReport=true
curl --noproxy '*' -sS "$BASE/cases/$CASE" | python3 -m json.tool
```

`PUT /cases/{caseId}/artwork` 的逻辑资源是同一 Case 的同一张画作：覆盖时保留原 `artworkId`，
清除旧分析并重新计算；旧文件在成功替换后删除。FastAPI 不可用时，图片与 Artwork 仍会保留，
响应 `analysisReady=false`，恢复 FastAPI 后通过 `POST /artworks/{artworkId}/analysis` 重试。

### 测试图片

`tests/e2e.py` 会现场生成白底黑色几何图、左半边构图、2048×1536 替换图、空白图、
128×128 小图、超过 2000 万像素图、损坏文件和超过 10 MiB 文件，不需要外部素材，
也不使用真实受测者数据。若需手工生成一张：

```bash
image-service/.venv/bin/python - <<'PY'
from PIL import Image, ImageDraw
im = Image.new("RGB", (1024, 768), "white")
d = ImageDraw.Draw(im)
d.rectangle((320, 300, 620, 560), outline="black", width=8)
d.polygon([(290, 300), (470, 180), (650, 300)], outline="black", width=8)
d.ellipse((70, 180, 230, 360), outline="black", width=8)
d.line((815, 310, 815, 480), fill="black", width=8)
im.save("/tmp/drawing.png")
PY
```

## 7. 测试与验收

### 7.1 FastAPI 单元测试

```bash
cd /mnt/d/mind-canvas/image-service
.venv/bin/python -m pytest
# 16 passed
```

Windows PowerShell 的对应测试命令为：

```powershell
cd D:\mind-canvas\image-service
& .\.venv-win\Scripts\python.exe -m pytest -q
```

覆盖：合法指标、重复分析一致性、三区之和、比例范围、左半边 `centerX<0.5`、
纯白图、过小图、超过 2000 万像素、损坏/非图片、超过 10 MiB、GIF/动图拒绝。

### 7.2 Spring Boot 单元测试

```bash
cd /mnt/d/mind-canvas/backend
mvn -B test
# Tests run: 17, Failures: 0, Errors: 0
```

覆盖：DASS-21 全部固定向量与非法答案、上传基础校验（真实格式嗅探、尺寸/像素/体积、
动图检测）、文件存储路径与目录逃逸防护。

### 7.3 三服务端到端验收

前置条件：

1. MySQL 可登录；
2. Spring Boot 已启动；
3. **8000 端口空闲**（脚本会自行启动、停止和重启 FastAPI）；
4. MySQL 客户端默认配置文件路径可用，或设置 `MYSQL_DEFAULTS_FILE`。

```bash
cd /mnt/d/mind-canvas
image-service/.venv/bin/python tests/e2e.py
# ... All 171 checks passed.
```

Windows 也可执行同一脚本：确保 `mysql.exe` 已加入 `PATH`，设置 `MYSQL_DEFAULTS_FILE` 指向本机私有 MySQL 客户端配置后，在仓库根目录执行 `& .\image-service\.venv-win\Scripts\python.exe tests/e2e.py`。脚本会选择 Windows 虚拟环境，并管理自己启动的图像服务进程。

脚本覆盖：

- Subject/Case 创建、空聚合、UUID 与时间字段；
- 图片真实落盘、字节哈希一致、Artwork/Analysis 入库、`GET /cases/{id}` 聚合；
- DASS-21 全部固定向量、非法答卷 400、非法答卷不覆盖已存结果；
- OpenCV 确定性与边界（空白、损坏、小图、超像素、超大文件、左半边）；
- FastAPI 停机上传保留图片、`analysisReady=false`、重启后重试成功；
- 有旧分析时停机覆盖图片：Artwork ID 不变、旧分析失效、恢复后只保存新图结果；
- 基础校验失败（小图/超像素/损坏/超大）不改变旧文件、旧元数据和旧分析；
- 不存在的 Subject/Case/Artwork 返回 404，非法 UUID 返回 400；
- 报告记录存在时上传/改量表返回 409。

FastAPI 失败恢复、覆盖失效等场景均在脚本中真实停止/重启进程，不使用 Mock。

### 7.4 重启持久化检查

```bash
# 重启 Spring Boot 后，用先前得到的 CASE 查询
curl --noproxy '*' -sS "$BASE/cases/$CASE" | python3 -m json.tool
```

数据库数据与 `data/` 下文件均在进程重启后保留。

### 7.5 直接检查数据库与文件

```bash
mysql --defaults-extra-file="$HOME/.config/mind-canvas/mysql.cnf" mind_canvas -e "
  SELECT COUNT(*) AS subjects FROM subject;
  SELECT COUNT(*) AS cases FROM analysis_case;
  SELECT COUNT(*) AS artworks FROM artwork;
  SELECT COUNT(*) AS analyses FROM artwork_analysis;
  SELECT COUNT(*) AS assessments FROM assessment;"

find data/artworks -type f | head
```

## 8. 错误语义

| 情况 | HTTP |
| --- | --- |
| 不存在的 Subject / Case / Artwork | `404` |
| 非法 UUID、非 21 题、答案非 0-3 整数、基础图片校验失败 | `400` |
| 报告已存在后修改画作/量表 | `409` |
| 图片通过基础校验但 FastAPI 判定为空图/前景不足 | 上传响应 `analysisReady=false`；重试接口 `422` |
| FastAPI 不可用或返回 5xx | 上传响应 `analysisReady=false`；重试接口 `502` |
| 其他未预期服务端错误 | `500`（日志记录，不泄露内部路径/凭据） |

## 9. 研究使用限制

- 本系统是科研训练原型，**不是诊断工具**，不能依据单次绘画判断抑郁、焦虑、压力或心理疾病。
- DASS-21 仅用于受控研究演示和后端计算验证。UNSW DASS 官方 FAQ 不建议面向公众的网站/应用
  直接施测并自动反馈得分。正式上线微信小程序前必须重新审查量表使用方式、受众、反馈和专业支持流程。
- 当前 `subjectId`、`caseId` 等 UUID 实际是“持有即访问”的能力凭据，没有登录、JWT 或 RBAC；
  不得声称具备正式隐私安全保障，也不要将真实 UUID、画作或分数写入公开日志/截图。
- 测试只使用自制图像和虚构答案。不要上传真实受测者的敏感数据。
- 当前只支持单实例、单操作者、串行提交；未实现同一 Case 的并发互斥、任务队列或分布式事务。
- 图像输入必须是已裁切好的完整纸张/画布，保留四周留白；不做自动找纸、透视矫正、
  复杂阴影校正或房/树/人目标检测。
- 未实现：RAG、LLM 报告、报告查询、微信小程序、Appointment 业务接口、
  `GET /subjects/{subjectId}/cases`、`GET /artworks/{artworkId}/content`、Swagger UI。
