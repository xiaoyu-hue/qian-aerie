-- Copyright 2027 xiaoyu-hue
-- SPDX-License-Identifier: Apache-2.0
-- 位置状态只保留每对配对的最新一条密文，不积累轨迹历史。
CREATE TABLE IF NOT EXISTS presence_states (
    pair_id TEXT PRIMARY KEY,
    sender_id TEXT NOT NULL,
    ciphertext BLOB NOT NULL,
    aad TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
