"""Validate every selected PDF, then copy the curated offline library into Android assets.

Usage: python tools/import_study_assets.py "D:/collage/New folder (2)/1year eng"
"""

from pathlib import Path
import hashlib
import json
import shutil
import sys

import pypdfium2 as pdfium
from pypdf import PdfReader


PROJECT = Path(__file__).resolve().parents[1]
ASSETS = PROJECT / "app" / "src" / "main" / "assets"
CATALOG = ASSETS / "study" / "catalog.json"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def main() -> None:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    source_root = Path(sys.argv[1]).resolve()
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    items = catalog["items"]
    prepared = []
    seen_sources = set()
    seen_assets = set()
    seen_hashes = set()
    for item in items:
        source = (source_root / item["source"]).resolve()
        target = (ASSETS / item["asset"]).resolve()
        if not source.is_relative_to(source_root) or not target.is_relative_to(ASSETS):
            raise ValueError(f"Path escapes allowed folder: {item}")
        if source.suffix.lower() != ".pdf" or target.suffix.lower() != ".pdf":
            raise ValueError(f"Only PDFs may be imported: {item}")
        if not source.is_file() or source.stat().st_size == 0:
            raise ValueError(f"Missing or empty source: {source}")
        if source in seen_sources or target in seen_assets:
            raise ValueError(f"Duplicate source or target: {source}")
        seen_sources.add(source)
        seen_assets.add(target)
        reader = PdfReader(str(source), strict=False)
        pages = len(reader.pages)
        if pages < 1:
            raise ValueError(f"No pages: {source}")
        with pdfium.PdfDocument(str(source)) as document:
            if len(document) != pages:
                raise ValueError(f"PDF parsers disagree on page count: {source}")
            page = document[0]
            bitmap = page.render(scale=0.35)
            if bitmap.width < 100 or bitmap.height < 100:
                raise ValueError(f"First page did not render properly: {source}")
            bitmap.close()
            page.close()
        digest = sha256(source)
        if digest in seen_hashes:
            raise ValueError(f"Duplicate document content: {source}")
        seen_hashes.add(digest)
        prepared.append((source, target, pages, digest, item))

    total_bytes = 0
    for source, target, pages, digest, item in prepared:
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.exists() or sha256(target) != digest:
            shutil.copy2(source, target)
        if sha256(target) != digest:
            raise ValueError(f"Copy verification failed: {target}")
        total_bytes += target.stat().st_size
        print(f"{item['semester']} | {item['code']} | {item['category']} | {pages} pages | {target.stat().st_size} bytes | {digest[:12]} | {item['title']}")
    print(f"VALIDATED_AND_IMPORTED {len(prepared)} PDFs, {total_bytes} bytes")


if __name__ == "__main__":
    main()
