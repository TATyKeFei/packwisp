#!/usr/bin/env python3
"""生成用于集成测试的本地 packwiz 整合包"""
import hashlib
import os
import shutil
import sys


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def write_bytes(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def metafile(pack, meta_path, name, filename, payload, side="both", optional=None):
    payload_path = os.path.join(pack, payload)
    if not os.path.exists(payload_path):
        raise SystemExit("payload missing: " + payload_path)
    text = (
        f'name = "{name}"\n'
        f'filename = "{filename}"\n'
        f'side = "{side}"\n'
        "\n"
        "[download]\n"
        f'url = "../{payload}"\n'
        'hash-format = "sha256"\n'
        f'hash = "{sha256(payload_path)}"\n'
    )
    if optional is not None:
        text += (
            "\n[option]\n"
            "optional = true\n"
            f'default = {"true" if optional else "false"}\n'
            'description = "测试可选模组"\n'
        )
    write(os.path.join(pack, meta_path), text)
    return meta_path


def build(root, version=1, include_old=True, include_option=True, include_config=True):
    pack = os.path.join(root, "pack")
    if os.path.isdir(pack):
        shutil.rmtree(pack)
    os.makedirs(pack)
    write_bytes(os.path.join(pack, "payload", "alpha.jar"), f"alpha v{version}\n".encode())
    write_bytes(os.path.join(pack, "payload", "opt.jar"), b"opt v1\n")
    write_bytes(os.path.join(pack, "payload", "old.jar"), b"old v1\n")
    write_bytes(os.path.join(pack, "config", "pack.cfg"), f"config v{version}\n".encode())
    write_bytes(os.path.join(pack, "config", "preserve.txt"), b"pack-preserve\n")

    entries = []
    entries.append(metafile(pack, "mods/alpha.pw.toml", "Alpha Mod", "alpha.jar",
                            "payload/alpha.jar", side="both"))
    if include_option:
        entries.append(metafile(pack, "mods/opt.pw.toml", "Optional Mod", "opt.jar",
                                "payload/opt.jar", side="client", optional=False))
    if include_old:
        entries.append(metafile(pack, "mods/old.pw.toml", "Old Mod", "old.jar",
                                "payload/old.jar", side="both"))

    index = ['hash-format = "sha256"\n']
    for entry in entries:
        index.append("\n[[files]]\n")
        index.append(f'file = "{entry}"\n')
        index.append(f'hash = "{sha256(os.path.join(pack, entry))}"\n')
        index.append("metafile = true\n")
    if include_config:
        index.append("\n[[files]]\n")
        index.append('file = "config/pack.cfg"\n')
        index.append(f'hash = "{sha256(os.path.join(pack, "config", "pack.cfg"))}"\n')
    index.append("\n[[files]]\n")
    index.append('file = "config/preserve.txt"\n')
    index.append(f'hash = "{sha256(os.path.join(pack, "config", "preserve.txt"))}"\n')
    index.append("preserve = true\n")

    index_path = os.path.join(pack, "index.toml")
    write(index_path, "".join(index))
    write(os.path.join(pack, "pack.toml"), (
        'name = "Packwisp Test Pack"\n'
        f'version = "1.0.{version}"\n'
        'author = "tests"\n'
        'pack-format = "packwiz:1.1.0"\n'
        "\n[versions]\n"
        'minecraft = "1.20.1"\n'
        'fabric = "0.15.0"\n'
        "\n[index]\n"
        'file = "index.toml"\n'
        'hash-format = "sha256"\n'
        f'hash = "{sha256(index_path)}"\n'
    ))


if __name__ == "__main__":
    root = sys.argv[1] if len(sys.argv) > 1 else "/tmp/opencode/packwisp-it"
    version = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    include_old = "--no-old" not in sys.argv
    include_option = "--no-option" not in sys.argv
    include_config = "--no-config" not in sys.argv
    build(root, version, include_old, include_option, include_config)
    print(root)
