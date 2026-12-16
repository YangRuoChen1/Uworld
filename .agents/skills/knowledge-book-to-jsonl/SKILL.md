---
name: knowledge-book-to-jsonl
description: >-
  Convert classic USMLE, LMCHK, and PLAB medical textbooks (PDF or EPUB, local or
  from Google Drive) into distilled, high-yield JSONL chapter files with
  structured mind maps, chapter-end rapid check questions, exact page
  provenance, and external compressed figures for MedSpire's subject-based
  Knowledge Library (./knowledge/). Use whenever the user uploads or points to a
  medical textbook PDF/EPUB for the Knowledge Library or asks to convert
  textbook chapters into MedSpire knowledge JSONL files.
---

# MedSpire Knowledge Library: Textbook to JSONL Skill

Distill classic medical textbooks (such as Pathoma, Costanzo Physiology, BRS, First Aid, Kaplan, Sketchy text, Oxford Handbook of Clinical Medicine, Toronto Notes, or Davidson's) into high-yield, self-study-ready JSONL files for MedSpire's subject-based Knowledge Library (`./knowledge/`).

## Core Distillation Philosophy

1. **90% Exam Essentials, Zero Fluff**: Do not dump raw textbook paragraphs. Extract core foundational principles and high-yield exam concepts so studying this output alone covers at least 90% of testable points for USMLE, LMCHK, and PLAB. Omit low-yield historical trivia, obscure research details, and repetitive filler.
2. **Concise Yet Complete**: Keep text as short as possible without sacrificing causal logic or testable thresholds. Every sentence must earn its space.
3. **High Self-Study Readability**: Write in engaging, clear, structured Simplified Chinese paired with exact English medical terms in parentheses on first mention (for example, `心肌梗死 (Myocardial Infarction, MI)`). A learner should grasp the big picture on the first read and master all details after two to three reviews.
4. **Intuition First, Mechanism Second**: Open each unit with a crisp intuitive anchor before diving into causal chains, comparison tables, and exam traps.
5. **Exact Provenance Everywhere**: Tag every chapter, unit, and block with exact source book, chapter, and textbook page numbers so global keyword search in MedSpire displays precise citations (`[学科 · 书名 · 第X章 · P.123]`).
6. **Immutable Block IDs for Note Anchoring**: Assign deterministic, human-readable `block_id` values to every content block. Never use random UUIDs. MedSpire's underlined text-bound notes and inter-block comprehensive notes anchor directly to these IDs.
7. **External Compressed Figures Only**: Never embed Base64 image data inside JSONL. Save high-yield textbook figures as external compressed JPEG/PNG files so mobile and tablet clients load smoothly without memory spikes.

## Directory and Naming Convention (Strict Lowercase)

Organize outputs directly inside MedSpire's `./knowledge/` folder (all directory slugs **must be lowercase** to match Linux GitHub Pages):

- JSONL file: `knowledge/<subject_slug>/<book_slug>_ch<NN>.jsonl` (or `<book_slug>_ch<NN>_<MM>.jsonl` for multi-chapter batches).
- External figures: `knowledge/images/<subject_slug>/<book_slug>_p<page>_fig<n>.jpg` (referenced in JSONL as `"image_path": "images/<subject_slug>/<book_slug>_p<page>_fig<n>.jpg"`).

Standard `<subject_slug>` values (with display names):

- `pathology` (病理学)
- `physiology` (生理学)
- `pharmacology` (药理学)
- `microbiology` (微生物学)
- `immunology` (免疫学)
- `biochemistry` (生物化学)
- `anatomy` (解剖学)
- `neuroscience` (神经科学)
- `internal_medicine` (内科学)
- `surgery` (外科学)
- `pediatrics` (儿科学)
- `obgyn` (妇产科学)
- `psychiatry` (精神病学)
- `biostatistics_ethics` (生物统计与伦理)
- `public_health` (公共卫生与预防)

## Strict JSONL Schema (One Chapter Per Line)

Each line in the `.jsonl` file is one complete, valid JSON object representing a single chapter (UTF-8 without BOM, `ensure_ascii=False`):

```json
{
  "schema_version": "1.0",
  "book_id": "costanzo_physiology_7e",
  "subject": "physiology",
  "subject_name": "生理学",
  "source_book": "Costanzo Physiology (7th Ed)",
  "chapter_number": 4,
  "chapter_title": "Cardiovascular Physiology (心血管生理)",
  "page_range": "119-190",
  "exam_tags": ["USMLE", "LMCHK", "PLAB"],
  "estimated_minutes": 25,
  "chapter_overview": "2-3 sentences summarizing the core logic of this chapter and how exam questions test it.",
  "units": [
    {
      "unit_id": "costanzo_ch04_u01",
      "unit_title": "4.1 心室压力-容积环 (Ventricular Pressure-Volume Loops)",
      "page": "138-143",
      "core_intuition": "一句话直觉锚点: P-V环本质是左心室在一个心动周期内'充血-加压-射血-卸压'的四步做功轨迹，环的面积就是每搏功。",
      "blocks": [
        {
          "block_id": "costanzo_ch04_u01_b01",
          "type": "mechanism_chain",
          "title": "心动周期四阶段与瓣膜开关",
          "page": "139",
          "keywords": ["Pressure-Volume Loop", "Isovolumetric Contraction", "Ejection Fraction", "前负荷", "后负荷"],
          "steps": [
            "1. 等容收缩期 (Isovolumetric Contraction): 二尖瓣关闭 (S1) -> 室内压急升，容积不变 (维持在 EDV)",
            "2. 射血期 (Ventricular Ejection): 室内压 > 主动脉压 -> 主动脉瓣开放 -> 血液射出，容积由 EDV 降至 ESV",
            "3. 等容舒张期 (Isovolumetric Relaxation): 主动脉瓣关闭 (S2) -> 室内压骤降，容积不变 (维持在 ESV)",
            "4. 心室充盈期 (Ventricular Filling): 室内压 < 左房压 -> 二尖瓣开放 -> 血液充盈回 EDV"
          ]
        },
        {
          "block_id": "costanzo_ch04_u01_b02",
          "type": "comparison_table",
          "title": "三大负荷与心肌收缩力对 P-V 环的影响",
          "page": "141",
          "keywords": ["Preload", "Afterload", "Contractility", "SV", "EF", "ESPVR"],
          "headers": ["变量变化", "EDV / ESV 变化", "SV 与 EF 变化", "典型临床场景"],
          "rows": [
            ["前负荷升高 (Preload↑)", "EDV↑, ESV 不变", "SV↑, 环向右变宽", "补液过量、二尖瓣反流"],
            ["后负荷升高 (Afterload↑)", "EDV 不变, ESV↑", "SV↓, EF↓, 环变窄增高", "高血压、主动脉瓣狭窄"],
            ["收缩力增强 (Contractility↑)", "EDV 不变, ESV↓", "SV↑, EF↑, ESPVR 变陡", "儿茶酚胺、地高辛"]
          ]
        },
        {
          "block_id": "costanzo_ch04_u01_b03",
          "type": "clinical_pearl",
          "title": "临床题眼: 射血分数计算",
          "page": "140",
          "keywords": ["Ejection Fraction", "Stroke Volume", "HFrEF"],
          "content": "SV = EDV - ESV; EF = SV / EDV (正常 >= 55%)。题干若只给 P-V 环横坐标两个端点，直接用宽度除以右端点即可秒算 EF。"
        },
        {
          "block_id": "costanzo_ch04_u01_b04",
          "type": "exam_pitfall",
          "title": "高频陷阱: 区分后负荷升高与收缩力下降",
          "page": "142",
          "keywords": ["Afterload", "Contractility", "Pitfall"],
          "content": "两者都会导致 ESV 升高、SV 下降。核心鉴别看峰值收缩压与 ESPVR 斜率: 后负荷升高时环顶变高且 ESPVR 斜率不变; 收缩力下降时环顶变低且 ESPVR 斜率变平。"
        },
        {
          "block_id": "costanzo_ch04_u01_b05",
          "type": "figure",
          "title": "图 4-1: 左心室压力-容积环与瓣膜事件",
          "page": "139",
          "keywords": ["P-V Loop Diagram", "Mitral Valve", "Aortic Valve"],
          "image_path": "images/physiology/costanzo_ch04_p139_fig1.jpg",
          "caption": "标注了二尖瓣/主动脉瓣开闭点、EDV、ESV 及每搏功面积的经典 P-V 环。"
        }
      ]
    }
  ],
  "rapid_drills": [
    {
      "drill_id": "costanzo_ch04_q01",
      "stem": "一名62岁高血压患者未规律服药，BP 185/105 mmHg。与血压正常时相比，其左心室 P-V 环最可能出现哪种变化？",
      "options": [
        "A. 环向右变宽，ESV 降低",
        "B. 环变窄增高，ESV 升高，SV 降低",
        "C. 环向左变窄，峰值收缩压降低",
        "D. ESPVR 斜率显著变陡，EF 升高"
      ],
      "answer_index": 1,
      "rationale": "严重高血压直接升高后负荷 (Afterload)。心室需产生更高压力才能冲开主动脉瓣，射血期缩短导致 ESV 升高、SV 下降，P-V 环表现为变窄增高。选项 C 为收缩力下降表现，选项 D 为正性肌力药物表现。",
      "page": "141",
      "linked_block_id": "costanzo_ch04_u01_b02"
    }
  ],
  "mind_map": {
    "id": "mm_root",
    "label": "心血管生理核心",
    "note": "围绕心输出量、血压调控与血流动力学",
    "children": [
      {
        "id": "mm_1",
        "label": "P-V 环与心泵功能",
        "block_id": "costanzo_ch04_u01_b01",
        "children": [
          { "id": "mm_1_1", "label": "四期与 S1/S2 瓣膜点", "block_id": "costanzo_ch04_u01_b01" },
          { "id": "mm_1_2", "label": "前/后负荷与收缩力变化", "block_id": "costanzo_ch04_u01_b02" },
          { "id": "mm_1_3", "label": "后负荷 vs 收缩力陷阱", "block_id": "costanzo_ch04_u01_b04" }
        ]
      }
    ]
  }
}
```

### Allowed Block Types

Use only these six semantic `type` values:

- `concept_card`: High-yield concise prose or bullet summary (`content` string or `bullets` array of strings). Keep under 120 Chinese characters per bullet.
- `mechanism_chain`: Numbered causal sequence (`steps` array of strings using `->` arrows).
- `comparison_table`: Side-by-side matrix for easily confused entities (`headers` array, `rows` 2D array, max 5 columns).
- `clinical_pearl`: Exam-decisive rule, triad, formula, or pathognomonic clue (`content` string).
- `exam_pitfall`: Classic distractor trap or differential distinction (`content` string).
- `figure`: High-yield diagram or clinical image (`image_path` relative to `knowledge/`, `caption` string).

## Step-by-Step Execution Workflow

### Step 1: Locate and Inspect the Textbook

- If the textbook is on Google Drive, download it first to the conversation `scratch/` directory using `gdrive readonly download <FILE_ID> --out <scratch_path>`. If it is a local file, use its path directly.
- Run a Python inspection script via `run_command`:
  - **PDF**: Use `pypdf` or `pdfplumber` to read total page count, outline/TOC (`reader.outline`), and sample 3 pages to determine the offset between PDF page index and printed textbook page numbers. If text extraction is empty (scanned PDF), render pages with `pypdfium2` and inspect key pages with `read_file`.
  - **EPUB**: Unzip with Python `zipfile`, parse `content.opf` spine and `toc.ncx` / `nav.xhtml` with `BeautifulSoup` to list all chapters, titles, and image assets.
- If the textbook exceeds 100 pages or 5 chapters and the user has not specified target chapters, present the clean chapter list and propose processing in focused batches (1 to 3 chapters per turn).

### Step 2: Extract Source Text and High-Yield Figures

1. Extract the full text of target chapter(s) into a temporary text file in the conversation `scratch/` directory with explicit printed page markers (`=== PAGE 138 ===`).
2. Selectively extract only **high-yield figures** (core pathways, anatomical/physiological curves, classic pathology/radiology/ECG images). Skip decorative icons, chapter banners, and low-value stock art.
3. Crop or export each selected figure using `pypdf` / `pypdfium2` + `PIL` (or copy from EPUB `images/`), resize so max width is `<= 900px`, convert to RGB JPEG (quality 80, or PNG only if line art needs sharp transparency), and save directly to:
   `knowledge/images/<subject_slug>/<book_slug>_p<page>_fig<n>.jpg`
4. Visually inspect cropped figures with `read_file` to verify captions and axes are intact and legible.

### Step 3: Distill Chapter Content into High-Yield Units

Synthesize 3 to 8 logical `units` per chapter:

- **Coverage Audit**: Cross-check all major headings, bold terms, tables, and summary boxes in the source chapter to capture >= 90% of exam-testable content while dropping low-yield trivia and filler.
- **Formatting Discipline**: Break dense mechanisms into `mechanism_chain`, pair confusable entities into `comparison_table`, highlight board-favorite buzzwords in `clinical_pearl`, and call out look-alike distractors in `exam_pitfall`.
- **Keywords**: Populate 3 to 6 bilingual `keywords` per block (English canonical term + common abbreviation + Chinese term).
- **Deterministic IDs**: Format `unit_id` as `<book_slug>_ch<NN>_u<MM>`, `block_id` as `<book_slug>_ch<NN>_u<MM>_b<KK>`, and `drill_id` as `<book_slug>_ch<NN>_q<KK>`.

### Step 4: Author Rapid Check Drills and Interactive Mind Map

1. **Rapid Drills (`rapid_drills`)**: Write 5 to 10 high-yield multiple-choice questions per chapter (4 options A-D each). Prioritize short clinical vignettes (2 to 4 sentences) and mechanism/differential traps. Every drill must include `answer_index` (0-based integer), a tight `rationale`, exact `page`, and a valid `linked_block_id`.
2. **Mind Map (`mind_map`)**: Build a clean 3-level (max 4-level) recursive JSON tree covering every unit in the chapter. Keep every node `label` concise (ideally under 18 Chinese characters or 30 English characters) and attach `block_id` on nodes that map to specific knowledge blocks.

### Step 5: Write, Validate, and Update `knowledge/manifest.json`

Write chapter JSON objects (`encoding="utf-8"`, `ensure_ascii=False`, one JSON object per line, no trailing comma, no UTF-8 BOM) to `knowledge/<subject_slug>/<book_slug>_ch<NN>.jsonl`.

Run the bundled validation and manifest script via `run_command`:

```powershell
python .agents/skills/knowledge-book-to-jsonl/scripts/validate_and_manifest.py --file knowledge/<subject_slug>/<book_slug>_ch<NN>.jsonl --update-manifest
```

Fix any reported validation errors (missing fields, duplicate `block_id`, broken `linked_block_id`, invalid `answer_index`, Base64 strings, or missing image files) before finishing.

### Step 6: Deliver Summary

Present a concise handoff summary:
- Output `.jsonl` file path and extracted image paths under `knowledge/`
- Coverage stats (units, blocks, rapid drills, mind map nodes, extracted figures)
- Confirmation that validation passed and `knowledge/manifest.json` was updated.
