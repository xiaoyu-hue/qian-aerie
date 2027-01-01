# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""测试环境变量补丁：写入前记录旧值，结束时恢复，避免用例间相互污染。"""

from __future__ import annotations

import os
from typing import Iterator, Mapping

from contextlib import contextmanager


def apply_env(values: Mapping[str, str]) -> dict[str, str | None]:
    """写入一组环境变量，返回旧值快照供 restore_env 还原。"""
    saved = {key: os.environ.get(key) for key in values}
    os.environ.update(values)
    return saved


def restore_env(saved: Mapping[str, str | None]) -> None:
    """按 apply_env 的快照恢复环境变量（原本不存在的键会被删除）。"""
    for key, old in saved.items():
        if old is None:
            os.environ.pop(key, None)
        else:
            os.environ[key] = old


@contextmanager
def patched_env(values: Mapping[str, str]) -> Iterator[None]:
    """函数级作用域的临时环境变量。"""
    saved = apply_env(values)
    try:
        yield
    finally:
        restore_env(saved)
