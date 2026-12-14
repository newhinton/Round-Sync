#!/bin/bash
set -euo pipefail

if [ "$#" -ne 2 ]; then
    echo "Usage: $0 <base_ref_or_commit_count> <translation_file>" >&2
    exit 1
fi

BASE_ARG="$1"
TARGET_FILE="$2"

if [[ "$BASE_ARG" =~ ^[0-9]+$ ]]; then
    BASE_REF="HEAD~${BASE_ARG}"
else
    BASE_REF="$BASE_ARG"
fi

MERGE_BASE=$(git merge-base "$BASE_REF" HEAD 2>/dev/null || printf '%s' "$BASE_REF")

python3 - "$MERGE_BASE" "$TARGET_FILE" << 'PYEOF'
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

merge_base, target_file = sys.argv[1], sys.argv[2]


def parse_strings(xml_bytes: bytes) -> list[tuple[str | None, str]]:
    if not xml_bytes.strip():
        return []
    root = ET.fromstring(xml_bytes)
    entries: list[tuple[str | None, str]] = []
    for elem in root.findall(".//string"):
        text = "".join(elem.itertext())
        entries.append((elem.attrib.get("name"), text))
    return entries


base_proc = subprocess.run(
    ["git", "show", f"{merge_base}:{target_file}"],
    stdout=subprocess.PIPE,
    stderr=subprocess.DEVNULL,
    check=False,
)
base_entries = parse_strings(base_proc.stdout) if base_proc.returncode == 0 else []
base_by_name = {name: text for name, text in base_entries if name is not None}
base_unnamed = {text for name, text in base_entries if name is None}

with open(target_file, "rb") as fh:
    head_entries = parse_strings(fh.read())

changed: list[str] = []
for name, text in head_entries:
    if name is not None:
        if base_by_name.get(name) != text:
            changed.append(text)
    elif text not in base_unnamed:
        changed.append(text)

normalized_lines = [re.sub(r"[\r\n]+", " ", item).strip() for item in changed]
normalized_lines = [line for line in normalized_lines if line]

with open("changed_texts.txt", "w", encoding="utf-8") as out:
    for line in normalized_lines:
        out.write(line + "\n")

joined = " ; ".join(normalized_lines)
joined = re.sub(r"%1\$s|%d|%s|\"", "", joined)
print(joined)
PYEOF
