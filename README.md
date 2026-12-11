# Mind Canvas

AI 辅助绘画心理分析科研训练原型，包含 Spring Boot 业务后端和 FastAPI / OpenCV 图像服务。
本文说明本地部署与启动；项目使用范围见 [使用约束](docs/USAGE.md#3-研究使用限制)。

## 环境要求

| 组件 | 要求 |
| --- | --- |
| Java | JDK 21 |
| Maven | 3.9+ |
| Python | 3.12 |
| MySQL | 8.x |

默认端口：后端 `8080`、图像服务 `8000`、MySQL `3306`。以下命令均从仓库根目录执行，启动服务时使用两个终端。

## 数据库与配置

确保 MySQL 服务已启动。首次部署时创建数据库与项目账号，已有配置则跳过：

```sql
CREATE DATABASE IF NOT EXISTS mind_canvas CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'mind_canvas_app'@'localhost' IDENTIFIED BY '<your-password>';
GRANT ALL PRIVILEGES ON mind_canvas.* TO 'mind_canvas_app'@'localhost';
```

按下方对应平台的步骤复制配置示例，然后编辑生成的本地文件：

| 配置项 | 填写内容 |
| --- | --- |
| `spring.datasource.url` | MySQL 地址、端口与数据库名 |
| `spring.datasource.username` / `spring.datasource.password` | 项目数据库账号与密码 |
| `app.file-storage.root` | 画作存储目录的绝对路径，例如 `D:/mind-canvas/data` 或 `/mnt/d/mind-canvas/data` |
| `app.image-service.base-url` | 图像服务地址，默认 `http://127.0.0.1:8000` |

启动脚本会加载本地配置，Spring Boot 启动时自动执行 [建表脚本](db/schema.sql)。本地配置与 `data/` 由 Git 忽略；`.env.example` 仅作环境变量参考，Spring Boot 不会自动加载 `.env`。

## Windows 部署

在 PowerShell 中首次准备配置与依赖：

```powershell
if (-not (Test-Path -LiteralPath config/application-windows-local.properties)) {
    Copy-Item config/application-windows-local.properties.example config/application-windows-local.properties
}
py -3.12 -m venv image-service/.venv-win
& .\image-service\.venv-win\Scripts\python.exe -m pip install -r image-service/requirements.txt
mvn -f backend/pom.xml package
```

编辑 `config/application-windows-local.properties` 后，启动服务。

终端 1：图像服务

```powershell
.\scripts\start-image-service.ps1
```

终端 2：业务后端

```powershell
.\scripts\start-backend.ps1 -UseJar
```

使用 IDEA 时，打开仓库根目录，将 `backend/pom.xml` 添加为 Maven 项目并选择 JDK 21；在 Terminal 启动图像服务，再运行共享配置 **Mind Canvas Backend (Windows)**。详细步骤见 [IDEA 启动说明](docs/IDEA.md)。

## Ubuntu / WSL 部署

首次准备配置与依赖：

```bash
test -e config/application-wsl-local.properties || \
  cp config/application-wsl-local.properties.example config/application-wsl-local.properties
python3.12 -m venv image-service/.venv
image-service/.venv/bin/python -m pip install -r image-service/requirements.txt
mvn -f backend/pom.xml package
```

编辑 `config/application-wsl-local.properties`，存储路径使用 Linux 绝对路径。WSL 访问 Windows MySQL 时，填写已验证可达的宿主机地址；镜像网络下可使用已验证的 `127.0.0.1`。

终端 1：图像服务

```bash
cd image-service
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

终端 2：在仓库根目录启动后端

```bash
bash scripts/start-backend.sh --jar
```

Windows 使用 `.venv-win`，WSL 使用 `.venv`，分别安装依赖。

## 启动检查

- 访问图像服务的 [健康检查](http://127.0.0.1:8000/health)，应返回 `{"status":"ok","service":"image-service"}`。
- 后端日志出现 `Started MindCanvasApplication`，监听 `8080`。
- 当前提供 HTTP 接口，没有网页首页；访问后端根路径 `/` 返回 `404`。

停止时，在相应服务终端按 `Ctrl+C`；IDEA 后端使用停止按钮。

## 其他文档

- [IDEA 启动说明](docs/IDEA.md)
- [接口示例与输入约束](docs/USAGE.md)
- [测试与验收](docs/TESTING.md)
- [系统设计](docs/SPEC/system-design.md) / [开发任务书](docs/SPEC/development.md)
- [交付与验证记录](docs/DELIVERY.md)
