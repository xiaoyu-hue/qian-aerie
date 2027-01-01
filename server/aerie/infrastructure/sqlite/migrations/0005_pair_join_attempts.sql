-- Copyright 2027 xiaoyu-hue
-- SPDX-License-Identifier: Apache-2.0

-- 配对码错误尝试按请求账号计数与锁定，避免误伤他人待用码
CREATE TABLE IF NOT EXISTS pair_join_attempts (
    account_id TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    failures INTEGER NOT NULL DEFAULT 0,
    locked_until INTEGER NOT NULL DEFAULT 0
);
