#!/usr/bin/env python3
"""Builds app/src/main/assets/ir from a Flipper-IRDB checkout (CC0).
Usage: python3 tools/build_ir_db.py path/to/Flipper-IRDB"""
import os, re, sys

CATEGORIES = ["TVs", "ACs", "Fans", "Projectors", "SoundBars", "Audio_and_Video_Receivers", "Cable_Boxes"]
out_dir = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "ir")

def clean(text):
    return re.sub(r"[\t|=\r\n]+", " ", text).strip()

def number(value):  # four little-endian hex bytes
    return int.from_bytes(bytes.fromhex(value.replace(" ", "")), "little")

def signal(f):
    try:
        if f.get("type") == "parsed":
            return "%s,%X,%X" % (f["protocol"], number(f["address"]), number(f["command"]))
        data = [int(x) for x in f["data"].split()]
        if not data or min(data) <= 0 or sum(data) > 1_500_000:
            return None
        return "raw,%d,%s" % (int(f["frequency"]), " ".join(map(str, data)))
    except (KeyError, ValueError):
        return None

def read(path):
    blocks, current = [], {}
    for line in open(path, encoding="utf-8", errors="ignore"):
        if line.startswith("#"):
            blocks.append(current); current = {}
        elif ":" in line:
            key, value = line.split(":", 1)
            if key == "name" and "name" in current:
                blocks.append(current); current = {}
            current[key] = value.strip()
    blocks.append(current)
    buttons = {}
    for block in blocks:
        name, code = clean(block.get("name", "")), signal(block)
        if name and code:
            buttons.setdefault(name, code)
    return buttons

for category in CATEGORIES:
    rows = []
    for folder, dirs, files in os.walk(os.path.join(sys.argv[1], category)):
        dirs.sort()
        for file in sorted(files):
            if not file.endswith(".ir"):
                continue
            path = os.path.join(folder, file)
            parts = os.path.relpath(path, os.path.join(sys.argv[1], category)).split(os.sep)
            brand = parts[0] if len(parts) > 1 else "Altro"
            buttons = read(path)
            if buttons:
                rows.append("\t".join([clean(brand.replace("_", " ")), clean(file[:-3].replace("_", " ")),
                                       "|".join(f"{n}={c}" for n, c in buttons.items())]))
    with open(os.path.join(out_dir, category + ".tsv"), "w", encoding="utf-8", newline="\n") as out:
        out.write("\n".join(rows) + "\n")
    print(category, len(rows))
