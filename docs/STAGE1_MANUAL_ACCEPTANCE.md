# 阶段 1 单手机真机验收指引

| 项 | 值 |
|---|---|
| 适用范围 | 只有一台 Android 手机（API 26+）时的阶段 1 人工验收 |
| 对应阶段 | [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) 第 5.3 节 |
| 前提 | 一台手机、一个手机能访问的 **HTTPS** 后端地址 |

> 1.1.1 服务端新增可选注册门禁与 PoW 人机验证（默认关闭）。若部署时设置 `AERIE_REGISTRATION_MODE=invite|closed`，注册页需填写邀请码（`AERIE_INVITE_CODE`）或关闭注册；若开启 `AERIE_POW_ENABLED=1`，客户端（1.1.1+）会自动先取挑战求解 `altcha` 再提交，无需手工操作。旧版客户端在开启 PoW 后会收到 403 `pow_required`，请先用 1.1.1 客户端。

## 1. 为什么可以只用一台手机

正常配对需要两台设备。本仓库提供测试实例构建开关，用同一个源码打出两个不同包名的 APK，可在同一台手机上并存：

| 构建参数 | 包名 | 桌面名称 | 输出文件 |
|---|---|---|---|
| 默认 | `app.aerie.qian` | 栖安 | `android/app/build/outputs/apk/debug/app-debug.apk` |
| `-PaerieTestInstance=b` | `app.aerie.qian.b` | 栖安 B | 同上，会覆盖前一份 |

构建方式（正式包不受影响，不传参数即原名；两次构建输出同名文件，需自行复制改名保存）：

```bash
cd android
./gradlew assembleDebug                        # 栖安
cp app/build/outputs/apk/debug/app-debug.apk /tmp/aerie-a.apk
./gradlew assembleDebug -PaerieTestInstance=b  # 栖安 B
cp app/build/outputs/apk/debug/app-debug.apk /tmp/aerie-b.apk
```

`/tmp` 只是示例目录，仓库的 `artifacts/` 已被 `.gitignore` 忽略，不要提交 APK。

两个实例的数据目录相互隔离（Android 应用沙箱），各自生成独立身份密钥，等效于两台手机。

## 2. 后端前提：为什么必须有 HTTPS

客户端只允许 `https://` 开头的服务端地址，且不关闭证书校验。因此：

- `http://192.168.x.x:8000` 会被客户端直接拒绝；
- 自签名证书也会被系统信任链拒绝；
- 需要一个手机能访问、证书有效的 HTTPS 域名。

最低成本的临时办法：在本机运行 `docker compose up -d`（见 `server/docker-compose.yml`），再用 Cloudflare Tunnel 等内网穿透把 `127.0.0.1:8000` 映射到一个有效的 HTTPS 域名；有现成 VPS 与域名则按 `server/Caddyfile.example` 部署。后端启动不需要管理口令（1.0.1 已移除管理后台与 `AERIE_ADMIN_*` 配置）。

## 3. 三项验收步骤

### 3.1 真机配对与互发文字

1. 手机安装两个 APK：「栖安」与「栖安 B」；
2. 两者都填入同一个 HTTPS 服务器地址，分别注册两个不同邮箱（如 `a@example.com`、`b@example.com`）；
3. 在「栖安」点「创建配对码」，记下 6 位数字；
4. 在「栖安 B」点「输入对方的配对码」，填入后 B 端显示 6 个表情；「栖安」的创建配对码页每 2 秒自动轮询对方公钥，随后自动进入核对页显示 6 个表情；
5. **核对两端 6 个表情完全一致**才勾选「我看到的与对方一致」并确认；若不一致，说明公钥可能被替换：不要勾选，点「取消配对」删除待确认码后重新配对（界面没有「忽略继续」按钮）；
6. 两端完成 24 词复述校验（第 3、9、17 词）后进入应用；
7. 「栖安」发「今晚吃面」，「栖安 B」应在 2 秒内收到；反向再发一条；
8. 在服务器上打开 SQLite，搜索「今晚吃面」应无结果，`envelopes.ciphertext` 与 `self_ciphertext` 均为不可读字节。

### 3.2 中间人模拟（公钥替换）

在步骤 3.1.4 中 B 端加入之后、A 端轮询到对方公钥之前（约 2 秒窗口），手动把服务端数据库 `pair_codes.applicant_public_key` 改成任意另一个 32 字节 Base64 公钥。A 端轮询到被替换的公钥后进入核对页，与 B 端早先算出的表情应不一致，此时不要勾选确认并取消配对。若没赶上 2 秒窗口，可重新走一遍配对；自动测试 `test_tampered_peer_key_breaks_emoji_agreement` 覆盖了同一性质。

### 3.3 换机恢复与 KeyStore 路径结论

1. 记下「栖安」配对时那 24 个词（必须离线抄写，不要截图）；
2. 卸载「栖安」（`allowBackup=false`，本地身份与本地密文会全部清除）；
3. 重新安装保存的 A 实例 APK（`aerie-a.apk`），登录同一个邮箱与密码；
4. 进入「已有 24 词恢复密钥？恢复身份与历史」，输入 24 词；
5. 应进入消息页，并看到配对前的全部文字历史——包括自己发出去的「今晚吃面」与对方回复；
6. 再试着发一条新消息，确认恢复后的身份仍能加密通信；
7. 用错误助记词重复第 4 步，应提示「恢复密钥与云端身份不匹配，请核对 24 个词」，且本机原身份不被覆盖，不出现半可读数据。

**KeyStore 路径结论**：本版本代码统一走降级路径——Tink X25519 生成密钥对，Android KeyStore 内 AES-256-GCM 密钥封装私钥后写入应用私有目录（见 `SECURITY_AND_PRIVACY.md` 4.2 与 ADR-009）。在这台真机上完成上述步骤且无报错，即可把机型与系统版本记入下方表格，作为实测结论。

## 4. 实测结果记录（由执行者填写）

| 项 | 结果 | 机型 / 系统版本 | 备注 |
|---|---|---|---|
| 两端 6 表情一致 | 待测 | | |
| 互发文字 ≤ 2 秒 | 待测 | | |
| 服务端明文零命中 | 待测 | | |
| 公钥替换被拒绝 | 待测 | | |
| 24 词换机恢复含己方历史 | 待测 | | |
| 错误助记词被拒绝 | 待测 | | |
| KeyStore 降级路径运行正常 | 待测 | | |

以上任一项未通过，先按 [TESTING_AND_ACCEPTANCE.md](TESTING_AND_ACCEPTANCE.md) 排查，不进入阶段 2。
