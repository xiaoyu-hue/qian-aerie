# 更新记录

## [0.1.0-stage0] - 2026-12-28

阶段 0：地基与规范。

- 建立独立私有仓库与七份设计文档，明确与 `haoche-eonest` 及其他参照项目的关系；
- 后端骨架：FastAPI 应用装配、环境变量启动校验、`0001_init.sql` 顺序迁移、`/v1/health` 与 `/admin/health`、精确依赖锁文件、Docker Compose 双服务（管理后台仅绑定回环地址）与 Caddy 反代示例；
- Android 骨架：单 Gradle 模块、三层设计令牌（明暗两套）、空白首页与 4 Tab 导航壳、最小权限清单与矢量自适应图标；
- 工程护栏：源码体量与禁止项检查、CI 工作流、开发约定；
- 实测锁定版本：Gradle 9.8.2、AGP 9.5.3、Kotlin 2.5.0、Compose BOM 2026.12.00、compileSdk 37.2（AGP DSL 为 `compileSdk = 37` + `compileSdkMinor = 2`）、FastAPI 0.169.1、Uvicorn 0.58.0（详见 `android/gradle/libs.versions.toml` 与 `server/requirements.lock`）。

阶段 0 实测记录：
- AGP 9.0 起内置 Kotlin 支持，已移除 `org.jetbrains.kotlin.android` 插件与 `kotlinOptions` 块；
- 最新 Compose / Core 依赖要求 compileSdk 37.1 以上，已安装 Android Platform 37.2 并启用 `compileSdkMinor`；
- 构建使用独立 Gradle 用户目录，避开沙箱预置且语法有误的全局 `init.gradle`，直连 Google Maven 与 Maven Central。

验证结果：
- `./gradlew assembleDebug` 成功，产出 `app-debug.apk`（13 MB，`app.aerie.qian`，minSdk 26，targetSdk 36，仅 `INTERNET` 权限）；
- 后端 `unittest` 2 项通过（启动校验、健康检查与迁移应用）；
- `docker compose config` 通过，管理后台仅绑定 `127.0.0.1:8001`；
- `scripts/check_guardrails.py` 通过。
