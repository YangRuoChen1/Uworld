#!/usr/bin/env python3
"""Validate MedSpire Knowledge Library JSONL files and optionally rebuild knowledge/manifest.json."""

import argparse
import datetime
import json
from pathlib import Path
import sys

REQUIRED_TOP_FIELDS = [
    "schema_version",
    "book_id",
    "subject",
    "subject_name",
    "source_book",
    "chapter_number",
    "chapter_title",
    "page_range",
    "units",
    "rapid_drills",
    "mind_map",
]

ALLOWED_BLOCK_TYPES = {
    "concept_card",
    "mechanism_chain",
    "comparison_table",
    "clinical_pearl",
    "exam_pitfall",
    "figure",
}


def collect_mind_map_block_ids(node, out):
    if not isinstance(node, dict):
        return
    bid = node.get("block_id")
    if bid:
        out.append(str(bid))
    for child in node.get("children") or []:
        collect_mind_map_block_ids(child, out)


def validate_jsonl_file(jsonl_path: Path, knowledge_root: Path):
    errors = []
    chapters = []
    raw = jsonl_path.read_text(encoding="utf-8")
    if raw.startswith("\ufeff"):
        errors.append(f"{jsonl_path}: contains UTF-8 BOM (must be UTF-8 without BOM)")

    for line_no, line in enumerate(raw.splitlines(), start=1):
        stripped = line.strip()
        if not stripped:
            continue
        if "data:image/" in stripped:
            errors.append(f"{jsonl_path}:{line_no}: contains forbidden Base64 image data (data:image/)")
        try:
            ch = json.loads(stripped)
        except json.JSONDecodeError as exc:
            errors.append(f"{jsonl_path}:{line_no}: invalid JSON ({exc})")
            continue

        if not isinstance(ch, dict):
            errors.append(f"{jsonl_path}:{line_no}: line must be a JSON object")
            continue

        for field in REQUIRED_TOP_FIELDS:
            val = ch.get(field)
            if val is None or val == "" or val == []:
                errors.append(f"{jsonl_path}:{line_no}: missing or empty required field '{field}'")

        block_ids = set()
        for u_idx, unit in enumerate(ch.get("units") or []):
            if not isinstance(unit, dict):
                errors.append(f"{jsonl_path}:{line_no}: units[{u_idx}] must be an object")
                continue
            for b_idx, block in enumerate(unit.get("blocks") or []):
                if not isinstance(block, dict):
                    errors.append(f"{jsonl_path}:{line_no}: units[{u_idx}].blocks[{b_idx}] must be an object")
                    continue
                bid = block.get("block_id")
                if not bid:
                    errors.append(f"{jsonl_path}:{line_no}: missing block_id in unit {unit.get('unit_id')}")
                elif bid in block_ids:
                    errors.append(f"{jsonl_path}:{line_no}: duplicate block_id '{bid}'")
                else:
                    block_ids.add(bid)

                btype = block.get("type")
                if btype not in ALLOWED_BLOCK_TYPES:
                    errors.append(f"{jsonl_path}:{line_no}: invalid block type '{btype}' on '{bid}'")

                if btype == "figure":
                    img_rel = str(block.get("image_path") or "").lstrip("./")
                    if not img_rel:
                        errors.append(f"{jsonl_path}:{line_no}: figure '{bid}' missing image_path")
                    else:
                        if img_rel.startswith("knowledge/"):
                            img_rel = img_rel[len("knowledge/"):]
                        img_file = knowledge_root / img_rel
                        if not img_file.is_file():
                            errors.append(f"{jsonl_path}:{line_no}: figure '{bid}' image not found at {img_file}")

        for d_idx, drill in enumerate(ch.get("rapid_drills") or []):
            if not isinstance(drill, dict):
                errors.append(f"{jsonl_path}:{line_no}: rapid_drills[{d_idx}] must be an object")
                continue
            opts = drill.get("options") or []
            ans = drill.get("answer_index")
            if not isinstance(ans, int) or ans < 0 or ans >= len(opts):
                errors.append(f"{jsonl_path}:{line_no}: rapid_drills[{d_idx}] invalid answer_index={ans}")
            lbid = drill.get("linked_block_id")
            if not lbid or lbid not in block_ids:
                errors.append(f"{jsonl_path}:{line_no}: rapid_drills[{d_idx}] linked_block_id '{lbid}' not in block_ids")

        mm_bids = []
        collect_mind_map_block_ids(ch.get("mind_map"), mm_bids)
        for mbid in mm_bids:
            if mbid not in block_ids:
                errors.append(f"{jsonl_path}:{line_no}: mind_map block_id '{mbid}' not in block_ids")

        chapters.append(ch)

    return errors, chapters


def rebuild_manifest(knowledge_root: Path):
    subjects_map = {}
    all_errors = []
    for jsonl_path in sorted(knowledge_root.rglob("*.jsonl")):
        errs, chapters = validate_jsonl_file(jsonl_path, knowledge_root)
        all_errors.extend(errs)
        rel_path = jsonl_path.relative_to(knowledge_root).as_posix()
        for ch in chapters:
            subj = ch.get("subject") or "general"
            subj_name = ch.get("subject_name") or subj
            if subj not in subjects_map:
                subjects_map[subj] = {
                    "subject": subj,
                    "subject_name": subj_name,
                    "files": [],
                }
            subjects_map[subj]["files"].append({
                "path": rel_path,
                "book_id": ch.get("book_id") or "",
                "source_book": ch.get("source_book") or "",
                "chapter_number": ch.get("chapter_number"),
                "chapter_title": ch.get("chapter_title") or "",
                "page_range": ch.get("page_range") or "",
                "unit_count": len(ch.get("units") or []),
                "drill_count": len(ch.get("rapid_drills") or []),
            })

    manifest = {
        "version": "1.4.1",
        "updated_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "subjects": list(subjects_map.values()),
    }
    manifest_path = knowledge_root / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return all_errors, manifest_path, len(subjects_map)


def main():
    parser = argparse.ArgumentParser(description="Validate Knowledge JSONL and update manifest.json")
    parser.add_argument("--file", type=Path, help="Specific .jsonl file to validate")
    parser.add_argument("--knowledge-root", type=Path, default=Path("knowledge"), help="Path to knowledge/ directory")
    parser.add_argument("--update-manifest", action="store_true", help="Rebuild knowledge/manifest.json")
    args = parser.parse_args()

    errors = []
    if args.file:
        errs, chapters = validate_jsonl_file(args.file, args.knowledge_root)
        errors.extend(errs)
        print(f"Validated {args.file}: {len(chapters)} chapter(s), {len(errs)} error(s)")

    if args.update_manifest:
        m_errs, m_path, subj_cnt = rebuild_manifest(args.knowledge_root)
        if not args.file:
            errors.extend(m_errs)
        print(f"Updated {m_path}: {subj_cnt} subject(s)")

    if errors:
        for e in errors:
            print("ERROR:", e, file=sys.stderr)
        sys.exit(1)
    print("PASS: All checks succeeded.")


if __name__ == "__main__":
    main()
