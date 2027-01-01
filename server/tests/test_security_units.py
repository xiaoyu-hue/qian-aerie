# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""security 模块单元测试：口令哈希、令牌与随机标识。"""

from __future__ import annotations

import base64
import unittest

from aerie.infrastructure.security import (
    PBKDF2_ITERATIONS,
    constant_time_eq,
    hash_password,
    new_id,
    new_pair_code,
    new_token,
    sha256_hex,
    verify_password,
)


class PasswordHashTests(unittest.TestCase):
    def test_roundtrip(self) -> None:
        stored = hash_password("S3cure!Pass")
        self.assertTrue(verify_password("S3cure!Pass", stored))
        self.assertFalse(verify_password("s3cure!pass", stored))
        self.assertFalse(verify_password("S3cure!Pass ", stored))

    def test_unique_salt_per_hash(self) -> None:
        self.assertNotEqual(hash_password("same"), hash_password("same"))

    def test_iterations_recorded(self) -> None:
        stored = hash_password("x")
        self.assertTrue(stored.startswith(f"pbkdf2_sha256${PBKDF2_ITERATIONS}$"))

    def test_malformed_stored_strings_rejected(self) -> None:
        good = hash_password("pw")
        bad = [
            "",
            "not-a-hash",
            "pbkdf2_sha256$210000",  # 段数不足
            "pbkdf2_sha256$210000$AAAA$BBBB$EXTRA",  # 段数过多
            f"md5$210000$AAAA$BBBB",  # 算法名不符
            f"pbkdf2_sha256$notanumber$AAAA$BBBB",  # 迭代数非数字
            f"pbkdf2_sha256$210000$!!!not-base64!!!$BBBB",  # 坏 base64
            f"pbkdf2_sha256$-5$AAAA$BBBB",  # 负迭代数
        ]
        for stored in bad:
            self.assertFalse(verify_password("pw", stored), msg=stored)
        # 正确格式但篡改摘要：必须拒绝
        parts = good.split("$")
        tampered = "$".join([parts[0], parts[1], parts[2], base64.b64encode(b"forged-digest").decode()])
        self.assertFalse(verify_password("pw", tampered))
        # 类型混淆：非字符串输入不抛异常、直接拒绝
        for weird in (None, 123, b"bytes", ["list"]):
            self.assertFalse(verify_password(weird, good))  # type: ignore[arg-type]


class TokenAndIdTests(unittest.TestCase):
    def test_token_entropy_and_uniqueness(self) -> None:
        tokens = {new_token() for _ in range(200)}
        self.assertEqual(len(tokens), 200)
        # token_urlsafe(32) => 32 字节 => base64 后 43 字符
        self.assertEqual(len(next(iter(tokens))), 43)

    def test_id_format(self) -> None:
        ids = {new_id() for _ in range(100)}
        self.assertEqual(len(ids), 100)
        self.assertTrue(all(len(v) == 32 and all(c in "0123456789abcdef" for c in v) for v in ids))

    def test_pair_code_shape(self) -> None:
        codes = [new_pair_code() for _ in range(50)]
        self.assertTrue(all(len(c) == 6 and c.isdigit() for c in codes))
        # 抽样不全部相同（碰撞概率 1e-5 per pair，50 个全相同概率可忽略）
        self.assertGreater(len(set(codes)), 1)


class ComparisonAndDigestTests(unittest.TestCase):
    def test_constant_time_eq(self) -> None:
        self.assertTrue(constant_time_eq("abc", "abc"))
        self.assertFalse(constant_time_eq("abc", "abd"))
        self.assertFalse(constant_time_eq("abc", "abcd"))
        self.assertFalse(constant_time_eq("", "a"))

    def test_sha256_hex(self) -> None:
        self.assertEqual(sha256_hex("abc"), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")


if __name__ == "__main__":
    unittest.main()
