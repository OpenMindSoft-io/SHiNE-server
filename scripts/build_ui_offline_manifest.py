#!/usr/bin/env python3
"""Манифест ресурсов автономного UI для staged copy."""

import json
import sys
from pathlib import Path


def main():
    root = Path(sys.argv[1]).resolve()
    version = sys.argv[2]
    suffixes = {'.js', '.mjs', '.css', '.json', '.woff', '.woff2', '.ttf', '.svg', '.png', '.webp', '.ico', '.webmanifest'}
    paths = []
    for folder in ('app', 'js', 'styles', 'img', 'assets'):
        for path in (root / folder).rglob('*'):
            if path.is_file() and path.suffix in suffixes:
                paths.append('/' + path.relative_to(root).as_posix() + '?v=' + version)
    paths.append('/manifest.webmanifest?v=' + version)
    (root / 'offline-assets.json').write_text(
        json.dumps({'version': version, 'assets': sorted(set(paths))}, separators=(',', ':')),
        encoding='utf-8',
    )


if __name__ == '__main__':
    main()
