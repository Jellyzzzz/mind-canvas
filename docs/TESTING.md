# 测试与验收

先按 [README](../README.md) 准备运行环境。历史验证结果见 [交付记录](DELIVERY.md)。

测试前，在图像服务目录中安装测试依赖：

```powershell
# Windows PowerShell
& .\.venv-win\Scripts\python.exe -m pip install -r requirements-dev.txt
```

```bash
# Ubuntu / WSL
.venv/bin/python -m pip install -r requirements-dev.txt
```

## 1. FastAPI 单元测试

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

## 2. Spring Boot 单元测试

```bash
cd /mnt/d/mind-canvas/backend
mvn -B test
# Tests run: 17, Failures: 0, Errors: 0
```

覆盖：DASS-21 全部固定向量与非法答案、上传基础校验（真实格式嗅探、尺寸/像素/体积、
动图检测）、文件存储路径与目录逃逸防护。

## 3. 三服务端到端验收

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

## 4. 重启持久化检查

```bash
# 重启 Spring Boot 后，用先前得到的 CASE 查询
BASE=http://127.0.0.1:8080
CASE='<existing-case-id>'
curl --noproxy '*' -sS "$BASE/cases/$CASE" | python3 -m json.tool
```

数据库数据与 `data/` 下文件均在进程重启后保留。

## 5. 直接检查数据库与文件

```bash
mysql --defaults-extra-file="$HOME/.config/mind-canvas/mysql.cnf" mind_canvas -e "
  SELECT COUNT(*) AS subjects FROM subject;
  SELECT COUNT(*) AS cases FROM analysis_case;
  SELECT COUNT(*) AS artworks FROM artwork;
  SELECT COUNT(*) AS analyses FROM artwork_analysis;
  SELECT COUNT(*) AS assessments FROM assessment;"

find data/artworks -type f | head
```
