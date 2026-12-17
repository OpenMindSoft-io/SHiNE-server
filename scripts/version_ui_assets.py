#!/usr/bin/env python3
"""Добавляет build-версию к локальным статическим ссылкам в staged UI."""

from __future__ import annotations

import re
import sys
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit


TEXT_SUFFIXES = {".css", ".html", ".js", ".mjs", ".webmanifest"}
ASSET_SUFFIXES = (
    ".css", ".gif", ".html", ".ico", ".jpeg", ".jpg", ".js", ".json", ".mjs",
    ".png", ".svg", ".ttf", ".webmanifest", ".webp", ".woff", ".woff2",
)

# Локальные пути в import/from, url(), src/href и строковых URL картинок.
LOCAL_ASSET = re.compile(
    r"(?P<quote>[\"'`])"
    r"(?P<url>(?:(?:\./|\.\./|/)(?!/)|(?:assets|img|js|styles)(?:/|$))"
    r"[^\"'`\s<>]*"
    r"(?:" + "|".join(re.escape(suffix) for suffix in ASSET_SUFFIXES) + r")"
    r"(?:\?[^\"'`\s<>]*)?(?:#[^\"'`\s<>]*)?)"
    r"(?P=quote)"
)


def version_url(raw: str, version: str) -> str:
    parts = urlsplit(raw)
    query = [(key, value) for key, value in parse_qsl(parts.query, keep_blank_values=True) if key != "v"]
    query.append(("v", version))
    return urlunsplit((parts.scheme, parts.netloc, parts.path, urlencode(query), parts.fragment))


def process_file(path: Path, root: Path, version: str) -> bool:
    if path.suffix.lower() not in TEXT_SUFFIXES:
        return False
    # Основной index.html уже добавляет версию к CSS и app.js в браузере;
    # там же есть template literals с runtime-параметрами, которые нельзя
    # переписывать как обычные статические URL.
    if path == root / "index.html":
        return False
    original = path.read_text(encoding="utf-8")

    def replace(match: re.Match[str]) -> str:
        return f"{match.group('quote')}{version_url(match.group('url'), version)}{match.group('quote')}"

    updated = LOCAL_ASSET.sub(replace, original)
    if updated == original:
        return False
    path.write_text(updated, encoding="utf-8")
    return True


def main() -> int:
    if len(sys.argv) != 3:
        print("usage: version_ui_assets.py UI_ROOT BUILD_VERSION", file=sys.stderr)
        return 2
    root = Path(sys.argv[1]).resolve()
    version = sys.argv[2].strip()
    if not root.is_dir() or not version:
        print("invalid UI root or build version", file=sys.stderr)
        return 2

    changed = 0
    for path in root.rglob("*"):
        if path.is_file() and process_file(path, root, version):
            changed += 1
    print(f"Versioned local UI asset URLs in {changed} files")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
