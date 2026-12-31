# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""生成仅用于自动化验收的临时 CA 与服务器证书；私钥不写入仓库。"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path

SERVER_SAN = "subjectAltName=DNS:localhost,IP:127.0.0.1,IP:10.0.2.2"


def run(args: list[str]) -> None:
    subprocess.run(args, check=True, capture_output=True, text=True)


def generate(out_dir: Path, ca_cert: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    ca_cert.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        ca_key = work / "ca.key"
        ca_crt = work / "ca.crt"
        srv_key = out_dir / "server.key"
        srv_csr = work / "server.csr"
        srv_crt = out_dir / "server.crt"
        ext = work / "server.ext"
        ext.write_text(
            "basicConstraints=CA:FALSE\n"
            "keyUsage=digitalSignature,keyEncipherment\n"
            "extendedKeyUsage=serverAuth\n"
            f"{SERVER_SAN}\n",
            encoding="utf-8",
        )
        run([
            "openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
            "-days", "2", "-subj", "/CN=Aerie E2E Test CA",
            "-keyout", str(ca_key), "-out", str(ca_crt),
        ])
        run([
            "openssl", "req", "-newkey", "rsa:2048", "-nodes",
            "-subj", "/CN=Aerie E2E Local Server",
            "-keyout", str(srv_key), "-out", str(srv_csr),
        ])
        run([
            "openssl", "x509", "-req", "-days", "2",
            "-in", str(srv_csr), "-CA", str(ca_crt), "-CAkey", str(ca_key),
            "-CAcreateserial", "-out", str(srv_crt), "-extfile", str(ext),
        ])
        shutil.copyfile(ca_crt, ca_cert)
        shutil.copyfile(ca_crt, out_dir / "ca.crt")
    print(f"CA 证书已写入 {ca_cert} 与 {out_dir / 'ca.crt'}；服务器证书与密钥已写入 {out_dir}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--ca-cert", type=Path, required=True)
    args = parser.parse_args()
    generate(args.out_dir, args.ca_cert)


if __name__ == "__main__":
    main()
