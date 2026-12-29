-- 0003 恢复密钥封装副本与己方消息自留密文
-- 两者均为密文：服务端无法解开，也不保存助记词

CREATE TABLE IF NOT EXISTS recovery_backups (
  account_id          TEXT PRIMARY KEY REFERENCES accounts(id),
  public_key          TEXT NOT NULL,
  wrapped_private_key TEXT NOT NULL,
  kdf_params          TEXT NOT NULL,
  schema_version      INTEGER NOT NULL DEFAULT 1,
  updated_at          INTEGER NOT NULL
);

ALTER TABLE envelopes ADD COLUMN self_ciphertext BLOB;
