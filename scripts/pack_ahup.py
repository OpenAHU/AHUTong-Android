"""Build a signed AHUP v4 plugin from manifest.json, icon.png and page.json or plugin.apk.

Requires Python cryptography. The private key stays outside the source directory.
Use --demo to build a self-signed, non-executable page for local integration testing.
"""
import argparse
import base64
import datetime
import hashlib
import json
from pathlib import Path
import re
import struct
import zipfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from cryptography.x509.oid import NameOID


def payload(meta, content, icon):
    fields = [
        "AHUP4", meta["id"], meta["title"], meta["summary"], str(int(meta["tint"], 16)),
        meta["version"], meta["author"], meta["entryClass"], "icon.png", "2",
        meta["sdkVersion"], meta["signerFingerprint"], meta["signerCert"],
        ",".join(meta["capabilities"]), ",".join(meta["domains"]),
    ]
    parts = [field.encode("utf-8") for field in fields] + [content, icon]
    return b"".join(struct.pack(">I", len(part)) + part for part in parts)


def demo():
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "AHUP local demo")])
    now = datetime.datetime.now(datetime.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
            .public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(now).not_valid_after(now + datetime.timedelta(days=30))
            .sign(key, hashes.SHA256()))
    meta = dict(id="schedule_demo", title="课程速览", author="本地示例", version="1.0.0",
                entryClass="declarative", capabilities=["SCHEDULE_READ"])
    page = {"rows": [{"type": "text", "title": "课程速览", "text": "仅显示本机已同步的课程"},
                     {"type": "schedule", "title": "本学期课表"}]}
    icon = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
    return meta, json.dumps(page, ensure_ascii=False).encode(), icon, key, cert


def build(output, meta, content, icon, key, cert):
    if not isinstance(key, rsa.RSAPrivateKey) or key.key_size < 2048:
        raise ValueError("Use an RSA key of at least 2048 bits")
    if cert.public_key().public_numbers() != key.public_key().public_numbers():
        raise ValueError("Certificate does not match the private key")
    if not re.fullmatch("[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}", meta["id"]):
        raise ValueError("Invalid plugin ID")
    page = meta["entryClass"] == "declarative"
    caps = sorted(set(meta.get("capabilities", [])))
    domains = sorted(set(meta.get("domains", [])))
    allowed = {"SCHEDULE_READ"} if page else {
        "NETWORK", "PLUGIN_STORAGE", "CAMERA", "PICK_IMAGE", "SCHEDULE_READ", "EXAM_READ", "GRADE_READ"
    }
    if any(not re.fullmatch(r"[a-z0-9][a-z0-9.-]{0,251}[.][a-z]{2,63}", domain) for domain in domains):
        raise ValueError("Invalid network domain")
    if set(caps) - allowed or ("NETWORK" in caps) != bool(domains):
        raise ValueError("Invalid capabilities or missing domains")
    if len(content) > (128 * 1024 if page else 32 * 1024 * 1024) or len(icon) > 1024 * 1024:
        raise ValueError("Plugin content too large")
    if page:
        rows = json.loads(content)["rows"]
        if not 1 <= len(rows) <= 64:
            raise ValueError("Invalid row count")
        for row in rows:
            if not row["title"] or row["type"] not in ("text", "schedule"):
                raise ValueError("Unsupported page row")
            if row["type"] == "schedule" and "SCHEDULE_READ" not in caps:
                raise ValueError("Missing SCHEDULE_READ permission")
    der = cert.public_bytes(serialization.Encoding.DER)
    meta = dict(meta, format=4, apiLevel=2, icon="icon.png", capabilities=caps, domains=domains,
                sdkVersion="2.0.0", summary=meta.get("summary", ""), tint=meta.get("tint", "0xFF607D8B"),
                signerFingerprint=hashlib.sha256(der).hexdigest(), signerCert=base64.b64encode(der).decode())
    digest = hashlib.sha256(payload(meta, content, icon)).digest()
    signature = key.sign(digest, padding.PKCS1v15(), hashes.SHA256())
    meta["signature"] = base64.b64encode(signature).decode()
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "x", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("manifest.json", json.dumps(meta, ensure_ascii=False).encode())
        archive.writestr("page.json" if page else "plugin.apk", content)
        archive.writestr("icon.png", icon)
    print(output, output.stat().st_size, hashlib.sha256(output.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--demo", action="store_true")
    parser.add_argument("--source", type=Path)
    parser.add_argument("--cert", type=Path)
    parser.add_argument("--key", type=Path)
    args = parser.parse_args()
    if args.demo:
        build(args.output, *demo())
        return
    if not all((args.source, args.cert, args.key)):
        parser.error("--source, --key and --cert are required")
    meta = json.loads((args.source / "manifest.json").read_text(encoding="utf-8"))
    content = args.source / ("page.json" if meta["entryClass"] == "declarative" else "plugin.apk")
    key = serialization.load_pem_private_key(args.key.read_bytes(), password=None)
    cert = x509.load_pem_x509_certificate(args.cert.read_bytes())
    build(args.output, meta, content.read_bytes(), (args.source / "icon.png").read_bytes(), key, cert)


if __name__ == "__main__":
    main()
