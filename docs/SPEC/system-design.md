# Mind Canvas 系统设计

> 项目：AI 辅助绘画心理分析科研训练\
> 文档日期：2026-12-10\
> 用途：明确完整目标系统的业务语义、数据关系、接口和不可违反的约束。当前答辩交付范围由单独的 `docs/SPEC/development.md` 指定。

## 1. 项目定位与边界

Mind Canvas 是科研训练原型，参考房—树—人（HTP / S-HTP）绘画范式，结合结构化视觉分析、DASS-21 量表和文献知识辅助生成非诊断性说明。

- 用户上传一张含房、树、人的绘画图像，系统提取**可重复计算的视觉统计特征**。
- DASS-21 通过独立问卷采集与固定规则计分，不由画作推导量表分数。
- 检索模块提供与观察标签对应的研究证据；LLM 仅在报告生成时组织说明，不充当诊断模型。
- 最终交互目标为微信小程序；当前科研答辩可以通过 HTTP 接口完成演示。
- 不训练“绘画图像 → 抑郁/焦虑/压力得分”的模型，不将单个绘画特征解释为确定的心理状态。

**适用限制：**当前系统只面向本地开发及受控科研演示，不面向公众正式提供心理测评服务。DASS 官方 FAQ 对面向公众的网页/应用直接施测、自动向受测者反馈结果持明确反对意见。未来若开展公开的小程序服务，须重新审查量表使用方式、受众、结果反馈与专业支持流程，不能直接把当前原型公开上线。参见第 12 节。

## 2. 架构与职责

```text
微信小程序 / HTTP 演示客户端
              |
              v
        Spring Boot
          |   |   | \
          |   |   |  +--> LLM API（仅报告生成）
          |   |   +-----> knowledge/*.md（本地证据库）
          |   +---------> MySQL
          +-------------> LocalFileStorage
          |
          +-- ImageAnalysisClient --> FastAPI --> OpenCV
```

**Spring Boot**：业务编排、领域约束、DASS-21 计分、持久化、文件服务、证据检索、LLM 调用和报告保存。\
**FastAPI**：仅接收图像、做预处理和特征计算、返回 JSON；不连接业务数据库，不保存受测者信息，不直接调用 LLM。\
**MySQL**：结构化业务数据。\
**本地文件系统**：原始画作文件，以相对 `storage_key` 定位。

不引入 Redis、消息队列、向量数据库、通用问卷引擎、复杂状态机或训练型心理预测模型。技术组件只在出现真实需求后增加。

## 3. 核心业务链路

```text
首次进入：POST /subjects → subjectId（客户端本地保存）
             |
开始分析：POST /subjects/{subjectId}/cases → caseId
             |
             +--> PUT /cases/{caseId}/artwork
             |      → 文件校验与保存 → Artwork
             |      → FastAPI /analyze → ArtworkAnalysis
             |      → 失败时保留 Artwork，允许重试
             |
             +--> PUT /cases/{caseId}/assessment
                    → 21 个答案校验 → DASS-21 计分 → Assessment
             |
可生成报告：ArtworkAnalysis 与 Assessment 均存在
             |
POST /cases/{caseId}/report
  → 视觉观察标签 → RAG 检索证据 → 一次 LLM 生成
  → Report → AnalysisCase.completed_at
```

画作与量表没有强制前后顺序。`AnalysisCase` 是一次测评的历史快照：报告生成前允许修改画作和答卷；报告生成后对应输入和报告不可再改；再次测评创建新 Case。

## 4. 领域关系与不变量

```text
Subject (1) ── (N) AnalysisCase
                      ├── (0..1) Artwork ── (0..1) ArtworkAnalysis
                      ├── (0..1) Assessment
                      └── (0..1) Report
Subject (1) ── (N) Appointment（外围功能）
```

这里的 `(0..1)` 表示数据库允许尚未提交/尚未分析的中间状态；业务上的目标是一张画、一份分析、一份量表和至多一份最终报告。

核心不变量：

1. `Artwork.case_id` 唯一；每个 Case 最多一个当前 Artwork。
2. `ArtworkAnalysis.artwork_id` 是主键；一张 Artwork 最多一个当前分析结果。
3. `Assessment.case_id`、`Report.case_id` 均是主键；一个 Case 各最多一份。
4. `Report` 仅在 `ArtworkAnalysis` 与 `Assessment` 同时存在时生成。
5. Report 存在时禁止覆盖画作、量表和已完成的分析数据。
6. 不保存 `has_artwork`、`has_assessment`、`progress`、`status` 等可由关联记录推导的 Case 状态。
7. 服务端计算量表分数；客户端不得直接写入分数。

## 5. 数据库设计（MySQL）

主键统一使用服务端生成的随机 UUID（以 `CHAR(36)` 存储）。时间字段由服务端写入。以下为表结构定义，索引可随实际查询需求补充。

```sql
CREATE TABLE subject (
    id CHAR(36) PRIMARY KEY,
    created_at DATETIME NOT NULL
);

CREATE TABLE analysis_case (
    id CHAR(36) PRIMARY KEY,
    subject_id CHAR(36) NOT NULL,
    created_at DATETIME NOT NULL,
    completed_at DATETIME NULL,
    FOREIGN KEY (subject_id) REFERENCES subject(id),
    INDEX idx_case_subject_created (subject_id, created_at)
);

CREATE TABLE artwork (
    id CHAR(36) PRIMARY KEY,
    case_id CHAR(36) NOT NULL UNIQUE,
    storage_key VARCHAR(512) NOT NULL,
    original_filename VARCHAR(255) NULL,
    content_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case(id)
);

CREATE TABLE artwork_analysis (
    artwork_id CHAR(36) PRIMARY KEY,
    width INT NOT NULL,
    height INT NOT NULL,
    foreground_ratio DOUBLE NOT NULL,
    bbox_width_ratio DOUBLE NOT NULL,
    bbox_height_ratio DOUBLE NOT NULL,
    center_x DOUBLE NOT NULL,
    center_y DOUBLE NOT NULL,
    left_ratio DOUBLE NOT NULL,
    center_ratio DOUBLE NOT NULL,
    right_ratio DOUBLE NOT NULL,
    upper_ratio DOUBLE NOT NULL,
    middle_ratio DOUBLE NOT NULL,
    lower_ratio DOUBLE NOT NULL,
    edge_density DOUBLE NOT NULL,
    connected_component_count INT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (artwork_id) REFERENCES artwork(id)
);

CREATE TABLE assessment (
    case_id CHAR(36) PRIMARY KEY,
    answers JSON NOT NULL,
    depression_score INT NOT NULL,
    anxiety_score INT NOT NULL,
    stress_score INT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case(id)
);

CREATE TABLE report (
    case_id CHAR(36) PRIMARY KEY,
    content TEXT NOT NULL,
    provider VARCHAR(100) NOT NULL,
    model_id VARCHAR(255) NOT NULL,
    retrieved_chunk_ids JSON NULL,
    input_tokens INT NULL,
    output_tokens INT NULL,
    latency_ms INT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case(id)
);

CREATE TABLE appointment (
    id CHAR(36) PRIMARY KEY,
    subject_id CHAR(36) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    FOREIGN KEY (subject_id) REFERENCES subject(id)
);
```

`assessment` 的三个分数字段固定存储**乘以 2 的 DASS-42 等效分**，范围均为 0–42；不在同一字段中混用原始分与换算分。`report` 保存真实调用的 `provider` 和 `model_id`，以便以后更换服务端模型配置时仍能追溯历史报告。

## 6. REST API（Spring Boot）

无 API 版本号前缀。JSON 字段采用 camelCase。时间和 UUID 应一致序列化。下表是**完整目标系统接口集合**，不表示答辩前必须全部实现。

| 方法 | 路径 | 职责 |
| --- | --- | --- |
| `POST` | `/subjects` | 创建匿名 Subject |
| `POST` | `/subjects/{subjectId}/cases` | 创建 Case |
| `GET` | `/subjects/{subjectId}/cases` | 查询历史 Case 列表 |
| `GET` | `/cases/{caseId}` | 查询 Case 聚合视图 |
| `PUT` | `/cases/{caseId}/artwork` | 上传或覆盖当前画作，立即尝试分析 |
| `POST` | `/artworks/{artworkId}/analysis` | 重试缺失的 ArtworkAnalysis |
| `GET` | `/artworks/{artworkId}/content` | 读取原始画作 |
| `PUT` | `/cases/{caseId}/assessment` | 提交或覆盖 DASS-21 答卷，服务端计分 |
| `POST` | `/cases/{caseId}/report` | 有条件生成报告；已有报告直接返回 |
| `GET` | `/cases/{caseId}/report` | 查询报告 |
| `POST` | `/subjects/{subjectId}/appointments` | 创建预约记录 |
| `PATCH` | `/appointments/{appointmentId}` | 更新预约记录状态（受控演示） |

### 6.1 主要请求与响应

`POST /subjects` → `201 Created`：

```json
{"id":"<uuid>","createdAt":"<ISO-8601>"}
```

`POST /subjects/{subjectId}/cases` → `201 Created`：

```json
{"id":"<uuid>","subjectId":"<uuid>","createdAt":"<ISO-8601>"}
```

`PUT /cases/{caseId}/artwork`：`multipart/form-data`，字段名 `file`，仅接受可解码的 JPG/PNG。成功保存后响应包含 `artworkId`、`storageKey` 不必公开、`analysisReady`、以及分析成功时的 `analysis`；即便分析服务失败，也明确 `analysisReady: false`，不会丢失已保存图片。上传创建可用 201、覆盖可用 200；若分析尚未成功但图片已被接收，仍需返回可判断后续重试的响应。不得把“文件已成功保存”误报为“整个图像分析已完成”。

`PUT /cases/{caseId}/assessment`：

```json
{"answers":[0,1,2,3,0,1,2,0,1,2,3,0,1,2,0,1,2,3,0,1,2]}
```

响应示意（仅受控研究或开发调试用途，不作为公开面向受测者的自动解释页面）：

```json
{"caseId":"<uuid>","depressionScore":20,"anxietyScore":16,"stressScore":18}
```

`GET /cases/{caseId}` 的作用是**按已知 Case ID 恢复当前进度及查看该次分析的全部已有结果**。例如：小程序重新打开、用户返回历史测评、答辩现场完成上传后查看结果。路径中的 `{caseId}` 即需要查询的 Case ID，响应也明确返回 `caseId`。不存在另外的 `reportId`：`report` 表以 `case_id` 为主键，报告仍通过 `/cases/{caseId}/report` 查询。

聚合查询响应示意（尚未生成报告）：

```json
{
  "caseId": "<uuid>",
  "subjectId": "<uuid>",
  "createdAt": "<ISO-8601>",
  "completedAt": null,
  "artwork": {
    "id": "<artworkUuid>",
    "originalFilename": "drawing.png",
    "contentType": "image/png",
    "fileSize": 58342
  },
  "artworkAnalysis": {
    "width": 1024,
    "height": 768,
    "foregroundRatio": 0.12,
    "bboxWidthRatio": 0.65,
    "bboxHeightRatio": 0.60,
    "centerX": 0.48,
    "centerY": 0.53,
    "leftRatio": 0.32,
    "centerRatio": 0.38,
    "rightRatio": 0.30,
    "upperRatio": 0.25,
    "middleRatio": 0.45,
    "lowerRatio": 0.30,
    "edgeDensity": 0.06,
    "connectedComponentCount": 12
  },
  "assessment": {
    "depressionScore": 20,
    "anxietyScore": 16,
    "stressScore": 18
  },
  "readyForReport": true
}
```

上述视觉数值仅为 JSON 结构示意，并非同一张实际图片的计算结果。不存在的 `artwork`、`artworkAnalysis` 或 `assessment` 返回 `null`；`readyForReport` 由 ArtworkAnalysis 和 Assessment 是否同时存在动态计算，不入库。报告是否已完成由 `completedAt` 判断；**不增设 `reportId` 或 `hasReport` 数据库字段**。

### 6.2 错误与幂等

- 不存在的 Subject / Case / Artwork → `404 Not Found`。
- 非法请求（文件不可解码、格式/大小不合法、答案不符要求）→ `400 Bad Request` 或 `422 Unprocessable Entity`，同类错误在实现中保持一致。
- 报告已存在后再次上传、修改量表 → `409 Conflict`。
- 生成报告时缺少 ArtworkAnalysis 或 Assessment → `409 Conflict`。
- `PUT /artwork` 的逻辑资源始终是该 Case 的同一张画作，覆盖时保留原 `artwork.id`；更新文件内容和相关元数据，清除旧分析结果并重新计算。这样重复提交同一内容不会创造多个 Artwork。当前答辩 Demo 由单实例、单操作者按顺序调用，不要求同一 Case 上的并发覆盖正确性。
- `PUT /assessment` 以 Case 为唯一资源，重复提交相同答案结果相同。
- `POST /report` 先查询已存在报告；`report.case_id` 主键保证数据库中至多一条记录。并发请求仍可能导致重复调用外部模型，不能将“数据库唯一”误称为“外部调用只发生一次”。

## 7. 文件存储与画作替换

定义一个简洁的 `FileStorage` 抽象，当前仅实现 `LocalFileStorage`。数据库存相对 `storage_key`，不存绝对操作系统路径。

```text
data/
└── artworks/
    └── {subjectId}/
        └── {caseId}/
            └── {artworkId}.jpg 或 .png
```

- 上传时校验文件大小、扩展名与**实际图像内容**；避免仅信任 `Content-Type`。
- 路径由服务端 UUID 组装，不将用户文件名拼入路径；读取与删除应限制在存储根目录内。
- Spring Boot 必须先完成第 8.1 节的全部基础校验（文件体积、实际格式、可解码性、宽高、像素总数及非动图），再将合法新图片写入临时文件并替换旧文件。基础校验失败或新文件保存失败时，保留原文件、Artwork 元数据和原 ArtworkAnalysis，不得提前覆盖或删除。
- 对已接收的新画作：先令旧 ArtworkAnalysis 失效，再尝试 FastAPI 分析。若分析失败，保留新图片及 Artwork，允许调用重试接口。
- 当报告已完成时禁止覆盖文件。
- 本地文件与 MySQL 不构成天然原子事务；当前采用临时文件、失败清理与可重试处理，不引入分布式事务。
- **答辩 Demo 的运行约束**：单实例、单操作者、串行提交；一个 Case 不会同时发起多个上传或分析请求。暂不实现同一 Case 的并发互斥、版本比较、异步任务队列。后续若支持多人公开使用，再补充并发一致性方案。这不意味着系统只能创建一个 Subject 或 Case。

## 8. FastAPI / OpenCV：输入、预处理与视觉指标

内部接口：

```http
POST /analyze
Content-Type: multipart/form-data
file=<image>
```

另提供 `GET /health`。返回指标 JSON；FastAPI 不直接返回任何心理判断。

### 8.1 输入约束与处理边界

为保证答辩原型稳定，**调用者必须上传已裁切好的完整绘画画布**：白色/浅色底、黑色/深色笔画，画面同时包含房、树、人。允许手机拍照，但应在上传前手动裁切到整张纸张边缘，保留纸面四周的自然留白；不允许自动裁到笔画 bbox。当前服务**不做自动找纸、透视矫正、阴影校正、房/树/人目标检测**。复杂背景、严重倾斜或阴影图片应提示重新上传。

文件校验固定为：

- 仅接受实际可解码的 JPEG / PNG；不得仅信任扩展名或请求 `Content-Type`。
- 上传文件上限 **10 MiB**；解码像素总数上限 **2000 万像素**；图片宽和高分别不得小于 **256 px**。先做文件大小限制，再做受限解码，防止异常大图占用过多内存。
- 禁止空文件、损坏文件、动图及非图片数据。对空白图、几乎没有有效笔画的图像返回明确错误，不伪造正常统计值。
- Spring Boot 在接收新文件或替换旧文件前，必须独立完成上述全部基础校验：先限制体积、读取图像头以检查实际格式和尺寸/像素总数，再在限制范围内验证图像可解码且不是动图。这些校验不得依赖 FastAPI 可用，也不得留到旧图或旧分析失效之后。
- FastAPI 作为独立服务仍须重复执行上述基础校验；通过预处理才能判断的空白图、前景不足等问题，属于后续分析失败。此时保留已通过基础校验的新 Artwork 和文件，不生成 ArtworkAnalysis，返回可识别的输入错误，由 Spring Boot 如实返回 `analysisReady=false`。
- **不上传真实受测者敏感数据作调试样本**。

### 8.2 固定预处理流程与坐标系

**关键不变量：所有位置与空间分布指标均相对于上传图像中完整纸张/完整画布计算。** 既不裁掉纸张留白，也不对笔画 bbox 做裁切；仅对整张画布等比例缩放。

在当前 Demo 中固定以下处理顺序：

1. 解码 JPEG/PNG，按照 EXIF Orientation 纠正方向。若含 Alpha 通道或调色板透明信息，先合成到白色画布上再转换 RGB；不可丢弃透明度后直接把不可见 RGB 当成笔画。全透明图片等同空白画布，后续前景校验必须拒绝。原始画布已在客户端裁切好，不做自动找纸。
2. 如果长边大于 **1024 px**，以 `scale = 1024 / max(originalWidth, originalHeight)` 等比例缩小；不强制拉成正方形，不补白边，不放大较小图片。缩小使用 `cv2.INTER_AREA`。
3. 转换为 8 位灰度图 `gray`，使用 `cv2.GaussianBlur(gray, (3, 3), 0)` 做轻微平滑。
4. 在平滑灰度图上执行 `cv2.threshold(grayBlurred, 0, 255, cv2.THRESH_BINARY_INV | cv2.THRESH_OTSU)`，使深色笔画为前景 `255`、浅色纸张为背景 `0`。
5. 使用 **8 连通域**过滤小噪点：前景连通域像素数小于 `minArea = max(4, round(W * H * 0.00001))` 的区域视为噪声并删除。剩余二值结果称 `mask`，作为后续全部空间指标的唯一输入。
6. 若过滤后没有前景，或 `foregroundRatio < 0.0005`，判定画作过空，返回明确的输入错误；不生成 ArtworkAnalysis。极端光照或有严重背景干扰的图片由客户端重新上传。
7. 使用 `mask` 计算前景密度、bbox、视觉重心、三区分布、连通域数量；使用 `cv2.Canny(mask, 50, 150)` 计算边缘密度。**Canny 的输入是经去噪的二值图，不是未经处理的手机原图。**

`W`、`H` 是等比例缩放后的完整画布宽高，保存为 `width`、`height`。坐标原点为左上角，`x` 向右、`y` 向下。所有比例值为 `[0,1]`。预处理参数是固定的图像工程参数，**不是用于判断心理状态的阈值**。

### 8.3 视觉指标的精确定义

令 `F = {(x,y) | mask[y,x] = 255}`，`N = |F| > 0`；横向 `x ∈ {0,...,W-1}`，纵向 `y ∈ {0,...,H-1}`。对任意有效 `F`：

| 指标 | 固定计算方式 | 说明 |
| --- | --- | --- |
| `foregroundRatio` | `N / (W * H)` | **前景像素密度**；不是绘画包围框面积比 |
| `bboxWidthRatio` | `(maxX - minX + 1) / W` | 画作前景横向跨度 |
| `bboxHeightRatio` | `(maxY - minY + 1) / H` | 画作前景纵向跨度 |
| `centerX` | `mean((x + 0.5) / W for (x,y) in F)` | 前景像素重心；0 靠左，1 靠右 |
| `centerY` | `mean((y + 0.5) / H for (x,y) in F)` | 前景像素重心；0 靠上，1 靠下 |
| `leftRatio` / `centerRatio` / `rightRatio` | 在三个横向区间分别统计前景像素数，除以 `N` | 三项之和应为 1（浮点误差除外） |
| `upperRatio` / `middleRatio` / `lowerRatio` | 在三个纵向区间分别统计前景像素数，除以 `N` | 三项之和应为 1（浮点误差除外） |
| `edgeDensity` | `countNonZero(cv2.Canny(mask, 50, 150)) / (W * H)` | 图像边缘统计，不等于“心理复杂度” |
| `connectedComponentCount` | `mask` 中 8 连通前景区域数量（不含背景） | 已按面积阈值过滤噪声 |

三区归属统一按整数公式 `horizontalZone = floor(3*x/W)`、`verticalZone = floor(3*y/H)`，取值为 `0/1/2`，确保区域互斥且覆盖所有像素。所有比例用浮点数计算；同一输入和固定参数下应获得一致结果。

**验证用例：** 准备一张纯白图（必须拒绝）、一张 1024×768 白底黑色几何图（必须输出合法 JSON）、同一图重复分析两次（数值结果一致）；验证左右/上下三区之和约等于 1，所有比例均在 `[0,1]`，bbox 比例大于 0。

FastAPI 响应样例：

```json
{
  "width": 1024,
  "height": 768,
  "foregroundRatio": 0.18,
  "bboxWidthRatio": 0.63,
  "bboxHeightRatio": 0.57,
  "centerX": 0.31,
  "centerY": 0.46,
  "leftRatio": 0.40,
  "centerRatio": 0.42,
  "rightRatio": 0.18,
  "upperRatio": 0.31,
  "middleRatio": 0.45,
  "lowerRatio": 0.24,
  "edgeDensity": 0.28,
  "connectedComponentCount": 17
}
```

以上仅为**接口结构示意值**，不代表某张实际图像的算法结果。

## 9. DASS-21 题目与计分规范

使用标准 DASS-21 的 21 个条目，题目按原问卷序号 **1–21** 排列，分别按受测者**过去一周**的体验作答，取值为整数 0、1、2、3。系统仅接受全部 21 题完整作答；不实现缺失值插补。

**固定题目映射（这里是问卷题号，不是 0 起始数组索引）：**

| 维度 | 题号 | 原始分范围 |
| --- | --- | --- |
| Depression | 3, 5, 10, 13, 16, 17, 21 | 0–21 |
| Anxiety | 2, 4, 7, 9, 15, 19, 20 | 0–21 |
| Stress | 1, 6, 8, 11, 12, 14, 18 | 0–21 |

计分公式：`dimensionScore = 2 * sum(该维度 7 道题的答案)`。数据库 `depression_score`、`anxiety_score`、`stress_score` 均存换算分，范围 0–42。需要使用 DASS-42 常模分界时，才以**换算分**对照，不允许拿原始分直接对照。

当前只实现原始答卷校验和确定性计分；**不把自动划分的等级直接反馈给公众受测者，也不把 DASS 分数视为临床诊断结论。** 具体中文题目采用官方收录的中文翻译并保留原序号，不由 LLM 临时改写；正式使用前应核对选用译本及其适用人群。

便于单元测试的固定用例：全 0 答案 → 三维度均 0；全 3 答案 → 三维度均 42；仅第 3 题为 2 → Depression=4、其余为 0；仅第 2 题为 1 → Anxiety=2；仅第 1 题为 3 → Stress=6。

## 10. 检索增强与报告生成（后续目标能力）

### 10.1 视觉观察标签

Spring Boot 将 OpenCV 连续指标转化为**客观观察标签**，如 `LEFT_POSITION`、`HIGH_EDGE_DENSITY`、`SMALL_OCCUPANCY`。标签阈值须按明确规则固定并结合样本调试；标签只描述视觉统计现象，不表示抑郁、焦虑等心理分类。

### 10.2 本地知识库

使用 `knowledge/*.md` 储存带稳定 `id`、`tags`、`source`、`doi/url` 和 `content` 的短文献片段。检索采用标签匹配及简单排序，返回 Top-K 证据。文献无法支持的解释不应生成；知识片段需保留研究局限，不将群体统计关联直接视为个体结论。不依赖 Embedding 或向量数据库。

### 10.3 LLM

仅当 ArtworkAnalysis 和 Assessment 同时存在时，Spring Boot 传入：

```text
visualMetrics
observationTags
assessmentScores
retrievedEvidence[]  // id, source, content
```

LLM 不得修改量表结果、凭空添加图片特征、把某项视觉特征解释为确定心理问题或输出医疗诊断。生成结果区分客观观察、文献证据、量表计算结果和研究局限；提示词约束可降低但无法消除幻觉。

报告保存 `provider`、`model_id`、`retrieved_chunk_ids`、`input_tokens`、`output_tokens`、`latency_ms`；再次请求已存在的报告直接返回，不重复生成。外部调用仅在连接重置、超时、5xx 等瞬时故障时最多重试一次；不得对请求参数错误或无效凭据盲目重试。报告的唯一约束只能保证**本地结果不重复**，不保证外部模型不会被重复计费。

## 11. Appointment（外围功能）

`Appointment` 仅保存 Subject 对应的预约申请及其状态：`PENDING`、`CONFIRMED`、`CANCELLED`。不提供真实咨询师排班、支付、即时聊天功能。由于当前不做管理员鉴权，状态修改接口只能用于本地受控演示，不能公开提供可任意确认预约的功能。

## 12. 安全、隐私与研究使用限制

### 12.1 UUID 的用途与边界

- 服务端使用密码学安全随机数生成 UUIDv4。UUIDv4 有约 122 位随机位，随机碰撞和盲猜概率极低。
- 当前原型中，`subjectId`、`caseId` 等 UUID 事实上是**持有即访问**的能力凭据。它们不证明操作者身份，泄漏后也不能防止他人访问。
- 当前仅供本地/受控科研答辩演示，可接受这种简化；不引入 JWT、登录或 RBAC。但接口不得被描述为“具备正式隐私安全保障”。
- 正式公网部署前需重新设计访问授权、HTTPS、图片访问控制、日志脱敏、数据留存和删除策略。不要将原始 UUID 或心理结果写入公开日志/演示截图。

### 12.2 DASS 施测与解释限制

UNSW DASS 官方 FAQ 说明：问卷和计分规则可自由使用，但不建议在面向公众的网站/应用中施测并直接自动反馈得分或解释；受控研究或临床场景应由相应专业人员处理结果。**当前 DASS-21 功能仅用于受控研究演示及后端计算验证**。微信小程序最终上线的受众、结果反馈方式和量表使用方案需单独审查，不能默认沿用演示做法。

### 12.3 其他限制

- 画作、量表和报告均可能包含敏感心理信息；测试应优先采用自制画作、虚构答案或获许可数据，避免无授权采集真实受测者数据。
- 系统不能声称依据单次绘画就能准确判断焦虑、抑郁或诊断心理疾病。
- 当前不承诺可用于紧急心理危机判断，也不能以模型生成的建议代替专业帮助。

## 13. 工程实现范围与后续文档

本文件记录**完整目标系统的设计**，不表示所有接口必须立即交付。`docs/SPEC/development.md` 单独规定答辩前 OWL / Codex 的代码任务、启动方式、必要接口、测试向量、端到端验收与禁止扩展清单。

答辩前优先交付：

```text
Subject → AnalysisCase → Artwork + LocalFileStorage
                   → FastAPI/OpenCV → ArtworkAnalysis
                   → DASS-21 Assessment → Case 聚合查询
```

RAG、LLM 报告、微信小程序和 Appointment 均在该闭环稳定之后实现。

## 参考依据

1. UNSW DASS 官方 FAQ（计分、施测限制、公众应用建议）：https://dass.psy.unsw.edu.au/DASSFAQ.htm
2. UNSW 官方 DASS 翻译列表（中文翻译入口）：https://dass.psy.unsw.edu.au/DASS%20Translations.htm
3. 医疗信息学倡议 DASS-21 结构化规则（题号分组、换算规则）：https://build.fhir.org/ig/medizininformatik-initiative/kerndatensatzmodul-proms/branches/v2026.7.0/en/dass-21.html
4. DASS-21 计分与分界参考：https://comorbidityguidelines.org.au/appendix-k-depression-anxiety-stress-scale-dass-21/dass21-scoring-template-and-interpretation
5. Guo H, Feng B, Ma Y, et al. *Analysis of the screening and predicting characteristics of the house-tree-person drawing test for mental disorders: A systematic review and meta-analysis*. Frontiers in Psychiatry. 2023;13:1041770. DOI: 10.3389/fpsyt.2022.1041770.
6. Lin Y, Zhang N, Qu Y, et al. *The House-Tree-Person test is not valid for the prediction of mental health: An empirical study using deep neural networks*. Acta Psychologica. 2022;230:103734. DOI: 10.1016/j.actpsy.2022.103734.
