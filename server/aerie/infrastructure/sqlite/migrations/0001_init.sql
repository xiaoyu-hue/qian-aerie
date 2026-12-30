-- 0001 初始表结构：身份、配对、密文信封、密文文件与审计
-- 服务端不存储任何消息正文、照片明文或坐标明文

CREATE TABLE IF NOT EXISTS accounts (
  id            TEXT PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  status        TEXT NOT NULL DEFAULT 'active',
  created_at    INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sessions (
  token_hash  TEXT PRIMARY KEY,
  account_id  TEXT NOT NULL REFERENCES accounts(id),
  device_id   TEXT NOT NULL,
  expires_at  INTEGER NOT NULL,
  created_at  INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sessions_account ON sessions(account_id);

CREATE TABLE IF NOT EXISTS pairs (
  id          TEXT PRIMARY KEY,
  member_a_id TEXT NOT NULL REFERENCES accounts(id),
  member_b_id TEXT NOT NULL REFERENCES accounts(id),
  status      TEXT NOT NULL DEFAULT 'active',
  created_at  INTEGER NOT NULL,
  CHECK (member_a_id <> member_b_id)
);

CREATE TABLE IF NOT EXISTS pair_codes (
  code_hash   TEXT PRIMARY KEY,
  creator_id  TEXT NOT NULL REFERENCES accounts(id),
  expires_at  INTEGER NOT NULL,
  attempts    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS device_keys (
  account_id  TEXT NOT NULL REFERENCES accounts(id),
  device_id   TEXT NOT NULL,
  public_key  TEXT NOT NULL,
  created_at  INTEGER NOT NULL,
  revoked_at  INTEGER,
  PRIMARY KEY (account_id, device_id)
);

CREATE TABLE IF NOT EXISTS envelopes (
  id             INTEGER PRIMARY KEY AUTOINCREMENT,
  client_msg_id  TEXT NOT NULL,
  pair_id        TEXT NOT NULL REFERENCES pairs(id),
  sender_id      TEXT NOT NULL REFERENCES accounts(id),
  kind           TEXT NOT NULL,
  schema_version INTEGER NOT NULL DEFAULT 1,
  ciphertext     BLOB NOT NULL,   -- Tink HPKE 输出：含封装密钥、随机数与 AEAD 密文
  aad            TEXT NOT NULL,
  size_bytes     INTEGER NOT NULL,
  created_at     INTEGER NOT NULL,
  UNIQUE (sender_id, client_msg_id)
);
CREATE INDEX IF NOT EXISTS idx_envelopes_pair_id ON envelopes(pair_id, id);

CREATE TABLE IF NOT EXISTS media_blobs (
  id             TEXT PRIMARY KEY,
  pair_id        TEXT NOT NULL REFERENCES pairs(id),
  owner_id       TEXT NOT NULL REFERENCES accounts(id),
  client_msg_id  TEXT NOT NULL,
  file_path      TEXT NOT NULL,
  size_bytes     INTEGER NOT NULL,
  created_at     INTEGER NOT NULL,
  UNIQUE (owner_id, client_msg_id)
);
CREATE INDEX IF NOT EXISTS idx_media_blobs_pair ON media_blobs(pair_id, id);

CREATE TABLE IF NOT EXISTS sync_cursors (
  account_id       TEXT PRIMARY KEY REFERENCES accounts(id),
  last_envelope_id INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS push_tokens (
  account_id TEXT NOT NULL REFERENCES accounts(id),
  provider   TEXT NOT NULL DEFAULT 'jpush',
  token      TEXT NOT NULL,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (account_id, provider)
);

CREATE TABLE IF NOT EXISTS audit_log (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  actor      TEXT,
  action     TEXT NOT NULL,
  detail     TEXT NOT NULL DEFAULT '',
  ip         TEXT,
  created_at INTEGER NOT NULL
);
