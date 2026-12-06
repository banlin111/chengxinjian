"""Prepare a built release-mode mini program for WeChat's 2 MiB main package."""
from io import BytesIO
import json
from pathlib import Path
import sys

from PIL import Image


def main():
    root = Path(sys.argv[1]).resolve()
    project = root / "project.config.json"
    config = json.loads(project.read_text())
    if not (root / "app.json").is_file() or config["setting"].get("urlCheck") is not True:
        raise ValueError("Expected a built WeChat project with domain checks enabled")
    if "https://api.chengxinjian.com/api/v1" not in (root / "config.js").read_text():
        raise ValueError("Expected the client trial API origin")
    ignore = config.setdefault("packOptions", {}).setdefault("ignore", [])
    if not any(item.get("value") == "static/course-sample" for item in ignore):
        ignore.append({"type": "folder", "value": "static/course-sample"})
    config["setting"].update(minified=True, minifyWXSS=True, minifyWXML=True)
    project.write_text(json.dumps(config, ensure_ascii=False, indent=2) + "\n")
    saved = 0
    for path in sorted((root / "static").rglob("*.jpg")):
        if path.stat().st_size < 16384:
            continue
        with Image.open(path) as original:
            result = BytesIO()
            original.save(result, "JPEG", quality=78, optimize=True, progressive=True,
                          icc_profile=original.info.get("icc_profile"), exif=original.info.get("exif", b""))
            result.seek(0)
            with Image.open(result) as encoded:
                if encoded.size != original.size:
                    raise ValueError(f"Unexpected image dimensions for {path.name}")
                encoded.load()
        data = result.getvalue()
        difference = path.stat().st_size - len(data)
        if difference > 0:
            path.write_bytes(data)
            saved += difference
    print("JPEG bytes saved at original dimensions:", saved)


if __name__ == "__main__":
    main()
