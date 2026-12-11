# 接口使用与输入约束

先按 [README](../README.md) 启动服务。以下命令从仓库根目录执行；仅使用合成图片和虚构答案。

## 1. HTTP 演示顺序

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

## 2. 错误语义

| 情况 | HTTP |
| --- | --- |
| 不存在的 Subject / Case / Artwork | `404` |
| 非法 UUID、非 21 题、答案非 0-3 整数、基础图片校验失败 | `400` |
| 报告已存在后修改画作/量表 | `409` |
| 图片通过基础校验但 FastAPI 判定为空图/前景不足 | 上传响应 `analysisReady=false`；重试接口 `422` |
| FastAPI 不可用或返回 5xx | 上传响应 `analysisReady=false`；重试接口 `502` |
| 其他未预期服务端错误 | `500`（日志记录，不泄露内部路径/凭据） |

## 3. 研究使用限制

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
