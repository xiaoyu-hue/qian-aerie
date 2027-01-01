# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""持久化层单元测试：迁移幂等、事务回滚、外键约束与信封幂等写入。"""

from __future__ import annotations

import sqlite3
import tempfile
import threading
import unittest
from pathlib import Path

from aerie.infrastructure.sqlite.accounts import create_account, create_session, delete_session, find_session
from aerie.infrastructure.sqlite.connection import Database
from aerie.infrastructure.sqlite.envelopes import insert_envelope, list_envelopes


class DatabaseTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.db = Database(Path(self.tmp.name) / "t.sqlite3")

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def test_migration_idempotent(self) -> None:
        self.db.initialize()
        self.db.initialize()  # 第二次不应重复执行迁移或报错
        with self.db.connect() as conn:
            names = [r[0] for r in conn.execute("SELECT name FROM schema_migrations")]
        self.assertEqual(len(names), len(set(names)))
        self.assertEqual(len(names), len(list(self.db.migrations_dir.glob("*.sql"))))

    def test_rollback_on_exception(self) -> None:
        self.db.initialize()
        with self.assertRaises(RuntimeError):
            with self.db.connect() as conn:
                conn.execute("CREATE TABLE t (v INTEGER)")
                conn.execute("INSERT INTO t VALUES (1)")
                raise RuntimeError("boom")
        # DDL 会被 sqlite3 隐式提交，但 DML 必须已回滚
        with self.db.connect() as conn:
            rows = [r[0] for r in conn.execute("SELECT * FROM t")] if any(
                r[0] == "t" for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")
            ) else []
        self.assertEqual(rows, [])

    def test_foreign_keys_enforced(self) -> None:
        self.db.initialize()
        with self.db.connect() as conn:
            with self.assertRaises(sqlite3.IntegrityError):
                conn.execute(
                    "INSERT INTO sessions(account_id, token_hash, device_id, created_at, expires_at)"
                    " VALUES('ghost', 'h', 'd', 0, 1)"
                )

    def test_wal_mode(self) -> None:
        self.db.initialize()
        with self.db.connect() as conn:
            self.assertEqual(conn.execute("PRAGMA journal_mode").fetchone()[0], "wal")


class EnvelopePersistenceTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.db = Database(Path(self.tmp.name) / "t.sqlite3")
        self.db.initialize()
        with self.db.connect() as conn:
            self.acc_a = create_account(conn, "a@t.local", "Pw#123456")
            self.acc_b = create_account(conn, "b@t.local", "Pw#123456")

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def _pair(self) -> str:
        from aerie.infrastructure.sqlite.pairs import create_pair
        with self.db.connect() as conn:
            return create_pair(conn, self.acc_a["id"], self.acc_b["id"])

    def _payload(self, client_msg_id: str) -> dict:
        return {
            "client_msg_id": client_msg_id,
            "kind": "text",
            "schema_version": 1,
            "ciphertext": "CT" + client_msg_id,
            "aad": f"v1|pair|a|text|{client_msg_id}",
        }

    def test_duplicate_insert_is_idempotent(self) -> None:
        pair_id = self._pair()
        with self.db.connect() as conn:
            id1 = insert_envelope(conn, self.acc_a["id"], pair_id, self._payload("m1"))
            id2 = insert_envelope(conn, self.acc_a["id"], pair_id, self._payload("m1"))
        self.assertEqual(id1, id2)
        with self.db.connect() as conn:
            rows = list_envelopes(conn, pair_id, 0, 50, self.acc_a["id"])
        self.assertEqual(len(rows), 1)

    def test_same_msg_id_different_sender_not_collide(self) -> None:
        pair_id = self._pair()
        with self.db.connect() as conn:
            id_a = insert_envelope(conn, self.acc_a["id"], pair_id, self._payload("same"))
            id_b = insert_envelope(conn, self.acc_b["id"], pair_id, self._payload("same"))
        self.assertNotEqual(id_a, id_b)

    def test_concurrent_same_msg_id_single_row(self) -> None:
        pair_id = self._pair()
        errors: list[Exception] = []

        def writer():
            try:
                for _ in range(5):
                    with self.db.connect() as conn:
                        insert_envelope(conn, self.acc_a["id"], pair_id, self._payload("race"))
            except Exception as e:  # pragma: no cover
                errors.append(e)

        threads = [threading.Thread(target=writer) for _ in range(4)]
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        self.assertEqual(errors, [])
        with self.db.connect() as conn:
            rows = list_envelopes(conn, pair_id, 0, 50, self.acc_a["id"])
        self.assertEqual(len(rows), 1)


class SessionRoundtripTests(unittest.TestCase):
    def test_session_create_find_delete(self) -> None:
        tmp = tempfile.TemporaryDirectory()
        try:
            db = Database(Path(tmp.name) / "t.sqlite3")
            db.initialize()
            with db.connect() as conn:
                acc = create_account(conn, "s@t.local", "Pw#123456")
                token = create_session(conn, acc["id"], "dev1")
            with db.connect() as conn:
                row = find_session(conn, token)
                self.assertIsNotNone(row)
                self.assertEqual(row["account_id"], acc["id"])
            with db.connect() as conn:
                delete_session(conn, token)
            with db.connect() as conn:
                self.assertIsNone(find_session(conn, token))
        finally:
            tmp.cleanup()


if __name__ == "__main__":
    unittest.main()
