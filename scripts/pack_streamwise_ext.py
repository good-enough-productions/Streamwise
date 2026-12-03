#!/usr/bin/env python3
"""
scripts/pack_streamwise_ext.py
Syncs fresh StreamWise seed + podcast catalogs into apps/streamwise-extension/,
publishes the shared film_engine.js to dannyschmidgall.com/assets/, runs unit tests,
and builds dannyschmidgall.com/assets/streamwise-companion-ext.zip for 1-click install.
"""
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
EXT_DIR = REPO_ROOT / "apps" / "streamwise-extension"
WEB_ASSETS = REPO_ROOT / "dannyschmidgall.com" / "assets"
ZIP_OUT = WEB_ASSETS / "streamwise-companion-ext.zip"


def main() -> int:
    WEB_ASSETS.mkdir(parents=True, exist_ok=True)
    (EXT_DIR / "data").mkdir(parents=True, exist_ok=True)

    seed_src = WEB_ASSETS / "streamwise_seed.json"
    if seed_src.exists():
        shutil.copy2(seed_src, EXT_DIR / "data" / "streamwise_seed.json")

    pod_src = REPO_ROOT / "apps" / "streamwise" / "app" / "src" / "main" / "assets" / "podcast_titles.json"
    if pod_src.exists():
        shutil.copy2(pod_src, EXT_DIR / "data" / "podcast_titles.json")
        shutil.copy2(pod_src, WEB_ASSETS / "podcast_titles.json")

    # Mirror universal engine for the live web playground on dannyschmidgall.com/streamwise-extension.html
    shutil.copy2(EXT_DIR / "shared" / "film_engine.js", WEB_ASSETS / "streamwise_film_engine.js")

    # Run Node unit tests before packaging
    test_file = EXT_DIR / "tests" / "engine.test.mjs"
    if test_file.exists():
        proc = subprocess.run(["node", "--test", str(test_file)], check=False)
        if proc.returncode != 0:
            print("[!] Unit tests failed; aborting ZIP package.", file=sys.stderr)
            return proc.returncode

    exclude_dirs = {"tests", ".git", "node_modules", "__pycache__"}
    file_count = 0
    with zipfile.ZipFile(ZIP_OUT, "w", zipfile.ZIP_DEFLATED) as zf:
        for root, dirs, files in os.walk(EXT_DIR):
            dirs[:] = [d for d in dirs if d not in exclude_dirs]
            for fn in files:
                if fn.endswith(".zip"):
                    continue
                full_path = Path(root) / fn
                rel_path = full_path.relative_to(EXT_DIR)
                zf.write(full_path, arcname=str(rel_path).replace("\\", "/"))
                file_count += 1

    size_kb = ZIP_OUT.stat().st_size / 1024.0
    print(f"[+] Packaged {file_count} files -> {ZIP_OUT} ({size_kb:.1f} KB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
