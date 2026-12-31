-- 0004 同一账号同时只能有一条 active 配对（应用层事务之外的最后一道约束）
-- 触发器不依赖历史数据，已有异常数据时迁移仍可执行

CREATE TRIGGER IF NOT EXISTS trg_pairs_active_member_insert
BEFORE INSERT ON pairs
WHEN NEW.status = 'active' AND EXISTS (
  SELECT 1 FROM pairs
  WHERE status = 'active' AND (
    member_a_id IN (NEW.member_a_id, NEW.member_b_id)
    OR member_b_id IN (NEW.member_a_id, NEW.member_b_id)
  )
)
BEGIN
  SELECT RAISE(ABORT, 'member_already_paired');
END;

CREATE TRIGGER IF NOT EXISTS trg_pairs_active_member_update
BEFORE UPDATE OF member_a_id, member_b_id, status ON pairs
WHEN NEW.status = 'active' AND EXISTS (
  SELECT 1 FROM pairs
  WHERE status = 'active' AND id <> NEW.id AND (
    member_a_id IN (NEW.member_a_id, NEW.member_b_id)
    OR member_b_id IN (NEW.member_a_id, NEW.member_b_id)
  )
)
BEGIN
  SELECT RAISE(ABORT, 'member_already_paired');
END;
