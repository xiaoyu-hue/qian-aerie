# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""阶段 2A 密文文件服务测试：幂等、越权、配额与随机路径。"""

from __future__ import annotations

import tempfile
import unittest
import uuid
from pathlib import Path

from aerie.application import media_service
from aerie.infrastructure.sqlite import accounts, media_blobs, pairs
from aerie.infrastructure.sqlite.connection import Database


class MediaServiceTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.base = Path(self.tmp.name)
        self.db = Database(self.base / "aerie.db")
        self.db.initialize()
        self.blob_dir = self.base / "blob"
        with self.db.connect() as conn:
            self.a = accounts.create_account(conn, "a@e.com", "password-1234")
            self.b = accounts.create_account(conn, "b@e.com", "password-1234")
            self.c = accounts.create_account(conn, "c@e.com", "password-1234")
            pairs.create_pair(conn, self.a["id"], self.b["id"])
        self.msg_id = str(uuid.uuid4())

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def test_upload_download_and_idempotency(self) -> None:
        secret = b"\x00\xff\x01" * 30 + b"not-a-plain-photo"
        with self.db.connect() as conn:
            first = media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, secret)
            second = media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, secret)
            self.assertEqual(first, second)
            self.assertEqual(media_service.download(conn, self.blob_dir, self.b["id"], first["id"]), secret)
            self.assertEqual(media_service.download(conn, self.blob_dir, self.a["id"], first["id"]), secret)
            row = media_blobs.find_by_id(conn, first["id"])
            self.assertIsNotNone(row)
            self.assertEqual(row["size_bytes"], len(secret))
            self.assertNotIn("photo", row["file_path"])
            self.assertTrue(row["file_path"].endswith(".bin"))
        files = list(self.blob_dir.iterdir())
        self.assertEqual(len(files), 1)
        self.assertEqual(files[0].read_bytes(), secret)

    def test_forbidden_unpaired_and_quota(self) -> None:
        with self.db.connect() as conn:
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.upload(conn, self.blob_dir, self.c["id"], self.msg_id, b"abc")
            self.assertEqual(ctx.exception.code, "not_paired")
            self.assertEqual(ctx.exception.status, 409)
            media_id = media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, b"cipher")["id"]
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.download(conn, self.blob_dir, self.c["id"], media_id)
            self.assertEqual(ctx.exception.code, "forbidden")
            self.assertEqual(ctx.exception.status, 403)
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.upload(conn, self.blob_dir, self.a["id"], str(uuid.uuid4()), b"x" * (2 * 1024 * 1024 + 1))
            self.assertEqual(ctx.exception.code, "invalid_size")

    def test_id_conflict_across_pairs_and_quota_exceeded(self) -> None:
        with self.db.connect() as conn:
            first = media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, b"cipher")
            conn.execute("UPDATE pairs SET status='ended'")
            conn.commit()
            pairs.create_pair(conn, self.a["id"], self.c["id"])
            connector = conn.execute("SELECT id FROM pairs WHERE status='active'").fetchone()["id"]
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, b"cipher")
            self.assertEqual((ctx.exception.code, ctx.exception.status), ("id_conflict", 409))
            media_blobs.insert(
                conn, uuid.uuid4().hex, connector, self.c["id"], str(uuid.uuid4()),
                "f" * 32 + ".bin", 2 * 1024 * 1024 * 1024,
            )
            conn.commit()
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.upload(conn, self.blob_dir, self.a["id"], str(uuid.uuid4()), b"tiny")
            self.assertEqual((ctx.exception.code, ctx.exception.status), ("quota_exceeded", 413))

    def test_global_storage_budget_rejects_upload(self) -> None:
        with self.db.connect() as conn:
            media_service.upload(conn, self.blob_dir, self.a["id"], self.msg_id, b"cipher")
            with self.assertRaises(media_service.MediaError) as ctx:
                media_service.upload(
                    conn, self.blob_dir, self.b["id"], str(uuid.uuid4()), b"cipher",
                    max_total_bytes=10,
                )
            self.assertEqual((ctx.exception.code, ctx.exception.status), ("storage_full", 507))
            self.assertEqual(media_blobs.sum_all_bytes(conn), 6)
        self.assertEqual(len(list(self.blob_dir.iterdir())), 1)


if __name__ == "__main__":
    unittest.main()
