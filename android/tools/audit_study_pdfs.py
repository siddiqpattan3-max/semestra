"""Read-only PDF inventory for the supplied engineering study folder."""

from pathlib import Path
import hashlib
import logging
import re
import sys

from pypdf import PdfReader


def main() -> None:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    logging.getLogger("pypdf").setLevel(logging.ERROR)
    root = Path(sys.argv[1]).resolve()
    for path in sorted(root.rglob("*.pdf")):
        relative = path.relative_to(root)
        try:
            reader = PdfReader(str(path), strict=False)
            if reader.is_encrypted:
                reader.decrypt("")
            pages = len(reader.pages)
            first = " ".join((reader.pages[index].extract_text() or "") for index in range(min(pages, 2)))
            preview = re.sub(r"\s+", " ", first).strip()[:260]
            digest = hashlib.sha256(path.read_bytes()).hexdigest()[:12]
            print(f"{relative}\t{path.stat().st_size}\t{pages}\t{digest}\t{preview}")
        except Exception as error:
            print(f"{relative}\tERROR\t{type(error).__name__}: {error}")


if __name__ == "__main__":
    main()
