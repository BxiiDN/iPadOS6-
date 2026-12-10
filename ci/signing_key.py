#!/usr/bin/env python3
"""The APK's permanent signing key, made again on every CI run from one repository secret.

usage: IPADOS6_SIGNING_SEED=... signing_key.py OUT.p12 PASSWORD_FILE

The seed (a long random text kept only as the GitHub Actions secret IPADOS6_SIGNING_SEED) drives an HMAC-DRBG; the
RSA-3072 primes are searched from it deterministically and the self-signed certificate is built with fixed fields and
signed with PKCS#1 v1.5 (deterministic), so every run gives the same certificate and Android accepts each new APK as an
update of the last one. The PKCS#12 file and its password are written with mode 0600 into the runner's temp folder and
never printed; only the certificate's SHA-256 is printed, which is public anyway (it is inside every APK).
"""
import datetime
import hashlib
import hmac
import os
import secrets
import sys

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID


class Drbg:
    """HMAC-DRBG (SHA-256), NIST SP 800-90A, no reseed."""

    def __init__(self, seed: bytes):
        self.k, self.v = b"\x00" * 32, b"\x01" * 32
        self._update(seed)

    def _update(self, data: bytes):
        self.k = hmac.new(self.k, self.v + b"\x00" + data, hashlib.sha256).digest()
        self.v = hmac.new(self.k, self.v, hashlib.sha256).digest()
        if data:
            self.k = hmac.new(self.k, self.v + b"\x01" + data, hashlib.sha256).digest()
            self.v = hmac.new(self.k, self.v, hashlib.sha256).digest()

    def bytes(self, n: int) -> bytes:
        out = b""
        while len(out) < n:
            self.v = hmac.new(self.k, self.v, hashlib.sha256).digest()
            out += self.v
        self._update(b"")
        return out[:n]


SMALL = [p for p in range(3, 2000) if all(p % q for q in range(2, int(p ** 0.5) + 1))]


def probable_prime(n: int, rng: Drbg) -> bool:
    if any(n % p == 0 for p in SMALL):
        return False
    d, s = n - 1, 0
    while d % 2 == 0:
        d, s = d // 2, s + 1
    for _ in range(40):
        a = 2 + int.from_bytes(rng.bytes(len(str(n))), "big") % (n - 3)
        x = pow(a, d, n)
        if x in (1, n - 1):
            continue
        for _ in range(s - 1):
            x = pow(x, 2, n)
            if x == n - 1:
                break
        else:
            return False
    return True


def prime(bits: int, rng: Drbg, e: int) -> int:
    while True:
        c = int.from_bytes(rng.bytes(bits // 8), "big") | (3 << (bits - 2)) | 1
        if probable_prime(c, rng) and (c - 1) % e:
            return c


def main():
    seed = os.environ.get("IPADOS6_SIGNING_SEED", "")
    if len(seed) < 32:
        sys.exit("IPADOS6_SIGNING_SEED must be at least 32 characters")
    out, pw_file = sys.argv[1], sys.argv[2]
    rng = Drbg(b"iPadOS6 APK signing key v1\x00" + seed.encode())
    e = 65537
    while True:
        p, q = prime(1536, rng, e), prime(1536, rng, e)
        if p != q:
            break
    p, q = max(p, q), min(p, q)
    n, phi = p * q, (p - 1) * (q - 1)
    d = pow(e, -1, phi)
    key = rsa.RSAPrivateNumbers(p, q, d, d % (p - 1), d % (q - 1), pow(q, -1, p), rsa.RSAPublicNumbers(e, n)).private_key()

    name = x509.Name([
        x509.NameAttribute(NameOID.COUNTRY_NAME, "ID"),
        x509.NameAttribute(NameOID.ORGANIZATION_NAME, "BxiiDN"),
        x509.NameAttribute(NameOID.COMMON_NAME, "iPadOS6"),
    ])
    serial = int.from_bytes(hashlib.sha256(b"iPadOS6 serial" + n.to_bytes(384, "big")).digest()[:16], "big") >> 1
    cert = (
        x509.CertificateBuilder()
        .subject_name(name).issuer_name(name).public_key(key.public_key()).serial_number(serial)
        .not_valid_before(datetime.datetime(2026, 12, 10, tzinfo=datetime.timezone.utc))
        .not_valid_after(datetime.datetime(2126, 12, 10, tzinfo=datetime.timezone.utc))
        .sign(key, hashes.SHA256())
    )
    password = secrets.token_urlsafe(32)
    data = pkcs12.serialize_key_and_certificates(
        b"ipados6", key, cert, None, serialization.BestAvailableEncryption(password.encode()))
    fd = os.open(out, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(data)
    fd = os.open(pw_file, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as f:
        f.write(password)
    print("signing certificate SHA-256:", hashlib.sha256(cert.public_bytes(serialization.Encoding.DER)).hexdigest())


if __name__ == "__main__":
    main()
