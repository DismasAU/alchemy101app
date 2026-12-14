#!/usr/bin/env python3
"""Build app/src/main/assets/afcd.db from the FSANZ Australian Food Composition Database.

Reads the "Nutrient profiles" Excel file and writes a SQLite database that Room opens with
createFromAsset. The tables are created from the SQL in Room's exported schema JSON, so the
asset always matches the AfcdDatabase entities exactly.

Usage (from the project root):

    pip install openpyxl
    ./gradlew :app:kspDebugKotlin        # only if the AFCD entities changed
    python tools/afcd/convert_afcd.py

With no --source the Excel file is downloaded to tools/afcd/source/ (git-ignored).
For a new AFCD release: pass its URL or file, raise `version` in AfcdDatabase, rebuild the
schema, then run this script again.
"""

from __future__ import annotations

import argparse
import json
import re
import sqlite3
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_URL = (
    "https://www.foodstandards.gov.au/sites/default/files/2025-12/"
    "AFCD%20Release%203%20-%20Nutrient%20profiles.xlsx"
)
DEFAULT_SOURCE = ROOT / "tools" / "afcd" / "source" / "AFCD Release 3 - Nutrient profiles.xlsx"
SCHEMA_DIR = ROOT / "app" / "schemas" / "io.github.dismasau.alchemy101.data.afcd.AfcdDatabase"
DEFAULT_OUT = ROOT / "app" / "src" / "main" / "assets" / "afcd.db"

SHEET_PER_100G = "All solids & liquids per 100 g"
SHEET_PER_100ML = "Liquids only per 100 mL"

# Column in afcd_foods -> header in the Excel file (whitespace collapsed).
# Energy includes dietary fibre, which is how Australian labels state it.
COLUMNS = {
    "energyKj": "Energy with dietary fibre, equated (kJ)",
    "protein": "Protein (g)",
    "carbs": "Available carbohydrate, with sugar alcohols (g)",
    "fat": "Fat, total (g)",
    "fibre": "Total dietary fibre (g)",
    "sugar": "Total sugars (g)",
    "sodiumMg": "Sodium (Na) (mg)",
}
REQUIRED = ("energyKj", "protein", "carbs", "fat")


def clean(text) -> str:
    return re.sub(r"\s+", " ", str(text or "")).strip()


def number(value):
    if value is None or value == "":
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def read_sheet(workbook, sheet_name: str) -> dict[str, dict]:
    """Returns {public food key: row dict} for one sheet."""
    if sheet_name not in workbook.sheetnames:
        sys.exit(f"Sheet '{sheet_name}' not found. Sheets: {workbook.sheetnames}")
    rows = workbook[sheet_name].iter_rows(values_only=True)

    header = None
    for row in rows:
        if row and clean(row[0]) == "Public Food Key":
            header = [clean(cell) for cell in row]
            break
    if header is None:
        sys.exit(f"No header row starting with 'Public Food Key' in '{sheet_name}'")

    index = {"key": 0, "name": header.index("Food Name")}
    for column, title in COLUMNS.items():
        if title not in header:
            sys.exit(f"Column '{title}' not found in '{sheet_name}'")
        index[column] = header.index(title)

    foods = {}
    for row in rows:
        key = clean(row[0])
        name = clean(row[index["name"]])
        if not key or not name:
            continue
        food = {"publicFoodKey": key, "name": name}
        for column in COLUMNS:
            food[column] = number(row[index[column]])
        foods[key] = food
    return foods


def latest_schema() -> Path:
    files = sorted(SCHEMA_DIR.glob("*.json"), key=lambda p: int(p.stem))
    if not files:
        sys.exit(f"No Room schema in {SCHEMA_DIR}. Run: ./gradlew :app:kspDebugKotlin")
    return files[-1]


def create_tables(db: sqlite3.Connection, schema_file: Path) -> int:
    schema = json.loads(schema_file.read_text(encoding="utf-8"))["database"]
    for entity in schema["entities"]:
        db.execute(entity["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
        for idx in entity.get("indices", []):
            db.execute(idx["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
    for query in schema["setupQueries"]:
        db.execute(query)
    db.execute(f"PRAGMA user_version = {int(schema['version'])}")
    return int(schema["version"])


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="Nutrient profiles .xlsx")
    parser.add_argument("--url", default=DEFAULT_URL, help="Where to download the file if missing")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()

    try:
        import openpyxl
    except ImportError:
        sys.exit("openpyxl is required: pip install openpyxl")

    if not args.source.exists():
        print(f"Downloading {args.url}")
        args.source.parent.mkdir(parents=True, exist_ok=True)
        request = urllib.request.Request(args.url, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(request) as response:
            args.source.write_bytes(response.read())

    workbook = openpyxl.load_workbook(args.source, read_only=True, data_only=True)
    solids = read_sheet(workbook, SHEET_PER_100G)
    liquids = read_sheet(workbook, SHEET_PER_100ML)

    foods, skipped = [], 0
    for key, food in solids.items():
        # Drinks and other liquids are stored per 100 ml so they can be logged by volume.
        is_liquid = key in liquids
        if is_liquid:
            food = liquids[key]
        if any(food[column] is None for column in REQUIRED):
            skipped += 1
            continue
        foods.append({**food, "isLiquid": 1 if is_liquid else 0})

    args.out.parent.mkdir(parents=True, exist_ok=True)
    if args.out.exists():
        args.out.unlink()
    db = sqlite3.connect(args.out)
    schema_file = latest_schema()
    version = create_tables(db, schema_file)
    db.executemany(
        """
        INSERT INTO afcd_foods
            (publicFoodKey, name, isLiquid, energyKj, protein, carbs, fat, fibre, sugar, sodiumMg)
        VALUES
            (:publicFoodKey, :name, :isLiquid, :energyKj, :protein, :carbs, :fat, :fibre, :sugar, :sodiumMg)
        """,
        sorted(foods, key=lambda f: f["name"].lower()),
    )
    # Fill the full-text index from the content table.
    db.execute("INSERT INTO afcd_foods_fts(afcd_foods_fts) VALUES ('rebuild')")
    db.commit()
    db.execute("VACUUM")
    db.close()

    liquid_count = sum(f["isLiquid"] for f in foods)
    print(f"Wrote {args.out.relative_to(ROOT) if args.out.is_relative_to(ROOT) else args.out}")
    print(f"  {len(foods)} foods ({liquid_count} per 100 ml), {skipped} skipped for missing values")
    print(f"  Room schema version {version} from {schema_file.name}, {args.out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
