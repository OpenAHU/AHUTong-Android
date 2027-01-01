"""Build a signed AHUP v4 plugin from manifest.json, icon.png and page.json, plugin.apk or an h5 directory.

Requires Python cryptography. The private key stays outside the source directory.
Use --demo to build a self-signed declarative page, --demo-h5 for a self-signed H5 page
that reads the timetable through the host bridge. Both are for local integration testing.
"""
import argparse
import base64
import datetime
import hashlib
import io
import json
from pathlib import Path
import re
import struct
import zipfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from cryptography.x509.oid import NameOID

H5_MAX_ZIP = 25_000_000
H5_MAX_FILE = 16 * 1024 * 1024
H5_MAX_ENTRIES = 2000
NATIVE_CAPS = {"NETWORK", "PLUGIN_STORAGE", "CAMERA", "PICK_IMAGE", "SCHEDULE_READ", "EXAM_READ", "GRADE_READ",
               "CARD_READ", "CHAOXING_READ", "PROFILE_READ"}

DEMO_ICON = base64.b64decode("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")

DEMO_H5 = """<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>课程速览</title>
<style>body{font-family:system-ui,-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;margin:0;padding:16px;color:#111827;background:#fff}
h1{font-size:20px;margin:0 0 12px}.muted{color:#6b7280;font-size:13px;margin-bottom:12px}
.row{padding:10px 0;border-bottom:1px solid #f0f0f0}.row b{display:block;margin-bottom:2px}.row span{color:#6b7280;font-size:13px}</style></head>
<body><h1>课程速览</h1><div class="muted" id="meta">正在读取本机课表…</div><div id="list"></div>
<script>
(function(){var list=document.getElementById('list'),meta=document.getElementById('meta');
function esc(s){return String(s==null?'':s).replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}
function start(){var a=window.ahutong;if(!a)return;if(a.__error){meta.textContent='桥不可用：'+a.__error;return;}if(!a.__ready){meta.textContent='正在连接宿主桥…';return;}
a.schedule().then(function(r){
if(r.state==='error'){meta.textContent='无法读取：'+r.error;return;}
if(r.state==='empty'){meta.textContent='暂无课程，请先在课表页刷新';return;}
meta.textContent=(r.fromCache?'来自本机缓存':'已刷新')+' · '+new Date(r.fetchedAt).toLocaleString();
list.innerHTML=r.data.map(function(c){return '<div class="row"><b>'+esc(c.name)+'</b><span>周'+c.weekday+' 第'+c.section+'节 · '+esc(c.room||'—')+'</span></div>';}).join('');
}).catch(function(e){meta.textContent='读取失败：'+e;});}
if(window.ahutong&&(window.ahutong.__ready||window.ahutong.__error))start();else window.addEventListener('ahutongready',start);})();
</script></body></html>
"""


def payload(meta, content, icon):
    fields = [
        "AHUP4", meta["id"], meta["title"], meta["summary"], str(int(meta["tint"], 16)),
        meta["version"], meta["author"], meta["entryClass"], "icon.png", "2",
        meta["sdkVersion"], meta["signerFingerprint"], meta["signerCert"],
        ",".join(meta["capabilities"]), ",".join(meta["domains"]),
    ]
    parts = [field.encode("utf-8") for field in fields] + [content, icon]
    return b"".join(struct.pack(">I", len(part)) + part for part in parts)


def fresh_key_and_cert(name):
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    subject = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, name)])
    now = datetime.datetime.now(datetime.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(subject).issuer_name(subject)
            .public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(now).not_valid_after(now + datetime.timedelta(days=30))
            .sign(key, hashes.SHA256()))
    return key, cert


def demo():
    key, cert = fresh_key_and_cert("AHUP local demo")
    meta = dict(id="schedule_demo", title="课程速览", author="本地示例", version="1.0.0",
                entryClass="declarative", capabilities=["SCHEDULE_READ"])
    page = {"rows": [{"type": "text", "title": "数据来源", "text": "仅显示本机已同步的课程"},
                     {"type": "schedule", "title": "本学期课表"}]}
    icon = DEMO_ICON
    return meta, json.dumps(page, ensure_ascii=False).encode(), icon, key, cert


def demo_h5():
    key, cert = fresh_key_and_cert("AHUP local demo")
    meta = dict(id="schedule_h5_demo", title="课程速览 H5", author="本地示例", version="1.0.0",
                entryClass="h5", capabilities=["SCHEDULE_READ"])
    icon = DEMO_ICON
    return meta, h5_zip_of_files({"index.html": DEMO_H5.encode("utf-8")}), icon, key, cert


def h5_zip_of_files(files):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as archive:
        for name in sorted(files):
            archive.writestr(name, files[name])
    return out.getvalue()


def h5_zip_of_directory(source):
    files = {}
    for path in sorted(source.rglob("*")):
        if not path.is_file() or any(part.startswith(".") for part in path.relative_to(source).parts):
            continue
        name = path.relative_to(source).as_posix()
        if name in ("manifest.json", "icon.png"):
            continue
        if not re.fullmatch(r"[A-Za-z0-9_./ -]+", name) or ".." in name.split("/"):
            raise ValueError(f"Unsupported file name in h5 source: {name}")
        if path.stat().st_size > H5_MAX_FILE:
            raise ValueError(f"File too large: {name}")
        files[name] = path.read_bytes()
    if "index.html" not in files:
        raise ValueError("h5 source must contain index.html at its root")
    return h5_zip_of_files(files)


def validate_h5(content):
    with zipfile.ZipFile(io.BytesIO(content)) as archive:
        entries = [e for e in archive.infolist() if not e.is_dir()]
        if len(entries) > H5_MAX_ENTRIES:
            raise ValueError("Too many files in h5.zip")
        total = 0
        for entry in entries:
            total += entry.file_size
            if entry.file_size > H5_MAX_FILE or total > 64 * 1024 * 1024:
                raise ValueError("h5.zip expands beyond the allowed size")
            if entry.filename != "index.html" and not re.fullmatch(r"[A-Za-z0-9_./ -]+", entry.filename):
                raise ValueError(f"Unsupported path in h5.zip: {entry.filename}")


def build(output, meta, content, icon, key, cert):
    if not isinstance(key, rsa.RSAPrivateKey) or key.key_size < 2048:
        raise ValueError("Use an RSA key of at least 2048 bits")
    if cert.public_key().public_numbers() != key.public_key().public_numbers():
        raise ValueError("Certificate does not match the private key")
    if not re.fullmatch("[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}", meta["id"]):
        raise ValueError("Invalid plugin ID")
    page = meta["entryClass"] == "declarative"
    h5 = meta["entryClass"] == "h5"
    caps = sorted(set(meta.get("capabilities", [])))
    domains = sorted(set(meta.get("domains", [])))
    allowed = {"SCHEDULE_READ"} if page else NATIVE_CAPS
    # 裸主机名 = 仅 HTTPS 443；http://host[:port] = 额外放行这一个明文来源（宿主 network_security_config 还需放行）
    if any(not re.fullmatch(r"(?:[a-z0-9][a-z0-9.-]{0,251}[.][a-z]{2,63}|http://[a-z0-9][a-z0-9.-]{0,251}[.][a-z]{2,63}(?::[0-9]{1,5})?)", domain) for domain in domains):
        raise ValueError("Invalid network domain")
    if set(caps) - allowed or ("NETWORK" in caps) != bool(domains):
        raise ValueError("Invalid capabilities or missing domains")
    limit = 128 * 1024 if page else H5_MAX_ZIP if h5 else 32 * 1024 * 1024
    if len(content) > limit or len(icon) > 1024 * 1024:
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
    if h5:
        validate_h5(content)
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
        archive.writestr("page.json" if page else "h5.zip" if h5 else "plugin.apk", content)
        archive.writestr("icon.png", icon)
    print(output, output.stat().st_size, hashlib.sha256(output.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--demo", action="store_true")
    parser.add_argument("--demo-h5", action="store_true")
    parser.add_argument("--source", type=Path)
    parser.add_argument("--cert", type=Path)
    parser.add_argument("--key", type=Path)
    args = parser.parse_args()
    if args.demo:
        build(args.output, *demo())
        return
    if args.demo_h5:
        build(args.output, *demo_h5())
        return
    if not all((args.source, args.cert, args.key)):
        parser.error("--source, --key and --cert are required")
    meta = json.loads((args.source / "manifest.json").read_text(encoding="utf-8"))
    if meta["entryClass"] == "h5":
        content = h5_zip_of_directory(args.source)
    else:
        content = (args.source / ("page.json" if meta["entryClass"] == "declarative" else "plugin.apk")).read_bytes()
    key = serialization.load_pem_private_key(args.key.read_bytes(), password=None)
    cert = x509.load_pem_x509_certificate(args.cert.read_bytes())
    build(args.output, meta, content, (args.source / "icon.png").read_bytes(), key, cert)


if __name__ == "__main__":
    main()
