# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""测试辅助：纯标准库 X25519 与 HKDF-SHA256，用于与 Android Tink 实现交叉验证。"""

from __future__ import annotations

import hashlib
import hmac

P = 2**255 - 19
A24 = 121665
BASEPOINT = (9).to_bytes(32, "little")
EMOJIS = ("🌿", "🏡", "☕", "🌙", "🕊", "🍃", "🫖", "✨", "🌾", "🪴")
INFO = b"aerie-pair-v1"


def clamp(secret: bytes) -> bytes:
    raw = bytearray(secret)
    raw[0] &= 248
    raw[31] &= 127
    raw[31] |= 64
    return bytes(raw)


def public_from_private(private: bytes) -> bytes:
    return x25519(private, BASEPOINT)


def x25519(secret: bytes, point: bytes) -> bytes:
    key = clamp(secret)
    x1 = int.from_bytes(point, "little") & ((1 << 255) - 1)
    x2, z2 = 1, 0
    x3, z3 = x1, 1
    swap = 0
    for t in range(254, -1, -1):
        kt = (key[t // 8] >> (t % 8)) & 1
        swap ^= kt
        if swap:
            x2, x3 = x3, x2
            z2, z3 = z3, z2
        swap = kt
        a = (x2 + z2) % P
        aa = a * a % P
        b = (x2 - z2) % P
        bb = b * b % P
        e = (aa - bb) % P
        c = (x3 + z3) % P
        d = (x3 - z3) % P
        da = d * a % P
        cb = c * b % P
        x3 = pow(da + cb, 2, P)
        z3 = x1 * pow(da - cb, 2, P) % P
        x2 = aa * bb % P
        z2 = e * (aa + A24 * e % P) % P
    if swap:
        x2, x3 = x3, x2
        z2, z3 = z3, z2
    return ((x2 * pow(z2, P - 2, P)) % P).to_bytes(32, "little")


def hkdf_sha256(ikm: bytes, info: bytes, length: int) -> bytes:
    prk = hmac.new(bytes(32), ikm, hashlib.sha256).digest()
    return hmac.new(prk, info + b"\x01", hashlib.sha256).digest()[:length]


def derive_emojis(private: bytes, peer_public: bytes) -> list[str]:
    shared = x25519(private, peer_public)
    return [EMOJIS[byte % len(EMOJIS)] for byte in hkdf_sha256(shared, INFO, 5)]
