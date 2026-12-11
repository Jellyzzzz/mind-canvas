# IDEA 启动说明

先按 [README](../README.md) 完成数据库、本地配置与 Python 依赖准备。以下路径以 `D:\mind-canvas` 为例，移动仓库后按实际路径填写。

1. 用 IDEA 打开仓库根目录 `D:\mind-canvas`，保留 `.run/` 和 `config/` 在项目根目录下。右键 `backend/pom.xml`，选择 **Add as Maven Project（添加为 Maven 项目）**，等待依赖同步完成。
2. 打开 **File → Project Structure → Project SDK**，选择 Windows JDK 21。Maven 的 Importer / Runner JRE 也选项目 JDK。
3. 确认 MySQL 服务处于运行状态，并在 `config/application-windows-local.properties` 填好项目数据库连接；后端启动会读取该文件。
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
