# 栖安 · Aerie 开发约定

## 分支与提交

- `main` 只接收已通过阶段验收的合并；
- 阶段开发分支命名为 `stage-0`、`stage-1` …，`feature/模块名` 用于单模块改动；
- 提交格式 `type(scope): 简述`，type 取 `feat`、`fix`、`docs`、`test`、`chore`、`refactor`；
- 每阶段完成打 tag `v0.1.0` … `v1.0.0` 作为回退点。

## 代码护栏

CI 自动执行 `scripts/check_guardrails.py`，以下情况直接失败：

- 单个源码文件超过 300 行；
- Python 单个函数超过 60 行；
- `AndroidManifest.xml` 出现明文流量、JS 桥或与业务无关的系统权限；
- 仓库中出现明文 GitHub token 或其他凭证。

## 文档同步

改动涉及接口、加密信封格式、设计令牌或版本号时，同一次提交更新 `docs/` 对应文件与 `CHANGELOG.md`。

## 禁止入库

`.env`、`*.jks`、`*.keystore`、`keystore.pass`、`data/`、构建产物。需要新增环境变量时先更新 `server/.env.example`。
