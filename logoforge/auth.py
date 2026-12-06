"""cert2 证书摘要检查。

已实测确认：
  * OID 2.16.886.2454.2.4 = SHA-256(该段 512 字节头部)
  * OID 2.16.886.2454.2.1 = 32 字节“镜像摘要”，原厂值不等于
    SHA-256(payload / 整段 / 解压帧) 等常见组合，属于厂商自定义计算，
    不能用普通 zlib 工具重算。

因此：只要 payload 或头部有任何变化，cert2 都不可能再匹配；本工具只做
“是否仍然匹配”的诊断，并保留证书原始字节，绝不重签。
"""

from __future__ import annotations

import hashlib
from dataclasses import dataclass
from typing import Dict, Optional

OID_PREFIX = b"\x06\x07\x60\x86\x76\x93\x16\x02"


@dataclass
class CertReport:
    image_digest: Optional[bytes]      # OID ...2.1
    header_digest: Optional[bytes]     # OID ...2.4
    header_ok: bool
    payload_ok: bool

    def describe(self) -> str:
        lines = []
        if self.header_digest is None:
            lines.append("未找到头部摘要 (OID 2.16.886.2454.2.4)")
        else:
            lines.append(f"头部摘要 (OID .2.4): {'匹配' if self.header_ok else '不匹配'}")
            lines.append(f"  cert2: {self.header_digest.hex()}")
        if self.image_digest is None:
            lines.append("未找到镜像摘要 (OID 2.16.886.2454.2.1)")
        else:
            lines.append(f"镜像摘要 (OID .2.1): {'匹配 SHA-256(payload)' if self.payload_ok else '不等于 SHA-256(payload)（厂商自定义算法）'}")
            lines.append(f"  cert2: {self.image_digest.hex()}")
        return "\n".join(lines)


def _extract_digests(cert2: bytes) -> Dict[int, bytes]:
    out: Dict[int, bytes] = {}
    i = 0
    while True:
        j = cert2.find(OID_PREFIX, i)
        if j < 0:
            break
        suffix_off = j + len(OID_PREFIX)
        if suffix_off >= len(cert2):
            break
        oid_last = cert2[suffix_off]
        k = suffix_off + 1
        # 期望紧跟 BIT STRING: 03 21 00 <32 bytes>
        if k + 3 + 32 <= len(cert2) and cert2[k] == 0x03 and cert2[k + 1] == 0x21 and cert2[k + 2] == 0x00:
            out[oid_last] = cert2[k + 3:k + 3 + 32]
        i = suffix_off
    return out


def analyze(header: bytes, payload: bytes, cert2: bytes) -> CertReport:
    digests = _extract_digests(cert2)
    image = digests.get(0x01)
    hdr = digests.get(0x04)
    header_ok = bool(hdr and hashlib.sha256(header).digest() == hdr)
    payload_ok = bool(image and hashlib.sha256(payload).digest() == image)
    return CertReport(image, hdr, header_ok, payload_ok)
