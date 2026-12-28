-- 0002 配对待确认状态：公钥槽与双方确认标记
ALTER TABLE pair_codes ADD COLUMN applicant_id TEXT REFERENCES accounts(id);
ALTER TABLE pair_codes ADD COLUMN applicant_public_key TEXT;
ALTER TABLE pair_codes ADD COLUMN confirmed_creator INTEGER NOT NULL DEFAULT 0;
ALTER TABLE pair_codes ADD COLUMN confirmed_applicant INTEGER NOT NULL DEFAULT 0;
