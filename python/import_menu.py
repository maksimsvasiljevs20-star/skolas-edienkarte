#!/usr/bin/env python3
"""Проверяет CSV и импортирует школьное меню в SQLite."""

import argparse
import csv
import json
import os
import re
import sqlite3
import sys
import unicodedata
from contextlib import closing
from datetime import date
from pathlib import Path
from typing import NamedTuple


ROOT = Path(__file__).resolve().parent.parent
SCHEMA_PATH = ROOT / "database" / "schema.sql"
DEFAULT_DATABASE = ROOT / "database" / "school_menu.db"
HEADERS = {"date", "category", "dish_name", "allergens"}
CATEGORIES = {"Brokastis", "Zupa", "Pamatēdiens", "Deserts", "Dzēriens"}
ISO_DATE = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}")
# Тот же набор пробельных символов, что удаляет Java String.strip().
JAVA_WHITESPACE = (
    "\t\n\v\f\r\x1c\x1d\x1e\x1f \u1680\u2000\u2001\u2002\u2003\u2004"
    "\u2005\u2006\u2008\u2009\u200a\u2028\u2029\u205f\u3000"
)


class MenuRow(NamedTuple):
    date: str
    category: str
    dish_name: str
    allergens: str


def normalize_text(value: str) -> str:
    return unicodedata.normalize("NFC", value.strip(JAVA_WHITESPACE))


def validate_row(values: dict[str, str], line: int) -> MenuRow:
    date_text = normalize_text(values["date"])
    category = normalize_text(values["category"])
    dish_name = normalize_text(values["dish_name"])
    allergens = normalize_text(values["allergens"])

    try:
        if ISO_DATE.fullmatch(date_text) is None:
            raise ValueError
        date.fromisoformat(date_text)
    except ValueError:
        raise ValueError(f"{line}. rinda: ievadiet derīgu datumu formātā GGGG-MM-DD.") from None

    if category not in CATEGORIES:
        raise ValueError(f"{line}. rinda: ēdiena kategorija nav derīga.")
    if not 1 <= len(dish_name) <= 150:
        raise ValueError(f"{line}. rinda: ēdiena nosaukumā jābūt 1–150 rakstzīmēm.")
    if len(allergens) > 250:
        raise ValueError(f"{line}. rinda: alergēnu laukā atļautas ne vairāk kā 250 rakstzīmes.")
    if any(unicodedata.category(char) == "Cc" for char in dish_name + allergens):
        raise ValueError(f"{line}. rinda: laukos nav atļautas vadības rakstzīmes.")

    return MenuRow(date_text, category, dish_name, allergens)


def read_menu(csv_path: Path) -> list[MenuRow]:
    # Сначала проверяем весь файл. Одинаковые строки объединяем, а конфликт отклоняем.
    rows_by_key: dict[tuple[str, str, str], MenuRow] = {}
    with csv_path.open(encoding="utf-8-sig", newline="") as csv_file:
        reader = csv.reader(csv_file, strict=True)
        try:
            headers = next(reader, [])
            if len(headers) != len(HEADERS) or set(headers) != HEADERS:
                raise ValueError("CSV galvenē jābūt laukiem date, category, dish_name un allergens.")

            for values in reader:
                if not values:
                    continue
                if len(values) != len(headers):
                    raise ValueError(f"{reader.line_num}. rinda: nepareizs lauku skaits.")

                row = validate_row(dict(zip(headers, values)), reader.line_num)
                key = (row.date, row.category, row.dish_name)
                if key in rows_by_key and rows_by_key[key] != row:
                    raise ValueError(f"{reader.line_num}. rinda: vienam ēdienam norādīti atšķirīgi alergēni.")
                rows_by_key[key] = row
        except csv.Error as error:
            raise ValueError(f"{max(1, reader.line_num)}. rinda: nederīgs CSV formāts.") from error

    if not rows_by_key:
        raise ValueError("CSV failā nav ēdienu.")
    return list(rows_by_key.values())


def save_menu(database_path: Path, rows: list[MenuRow]) -> dict[str, int]:
    counts = {"inserted": 0, "updated": 0, "unchanged": 0}
    database_path.parent.mkdir(parents=True, exist_ok=True)
    schema = SCHEMA_PATH.read_text(encoding="utf-8")

    with closing(sqlite3.connect(database_path, timeout=10)) as connection, connection:
        connection.executescript(f"BEGIN IMMEDIATE;\n{schema}\nCOMMIT;")
        # Блокируем запись на время импорта, чтобы другой процесс не изменил найденную строку.
        connection.execute("BEGIN IMMEDIATE")
        for row in rows:
            existing = connection.execute(
                "SELECT id, allergens, is_demo FROM menu WHERE date = ? AND category = ? AND dish_name = ?",
                (row.date, row.category, row.dish_name),
            ).fetchone()

            if existing is None:
                connection.execute(
                    "INSERT INTO menu (date, category, dish_name, allergens) VALUES (?, ?, ?, ?)",
                    row,
                )
                counts["inserted"] += 1
            elif existing[1] != row.allergens or existing[2]:
                connection.execute(
                    "UPDATE menu SET allergens = ?, is_demo = 0 WHERE id = ?",
                    (row.allergens, existing[0]),
                )
                counts["updated"] += 1
            else:
                counts["unchanged"] += 1

        connection.execute(
            "INSERT OR IGNORE INTO app_metadata (key, value) VALUES ('demo_initialized', '1')"
        )

    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description="Importē skolas ēdienkarti no UTF-8 CSV faila.")
    parser.add_argument("csv_file", type=Path, metavar="CSV", help="CSV faila ceļš")
    parser.add_argument(
        "--db",
        type=Path,
        default=os.environ.get("SCHOOL_MENU_DB", str(DEFAULT_DATABASE)),
        metavar="DB",
        help="SQLite datubāzes ceļš",
    )
    args = parser.parse_args()

    try:
        rows = read_menu(args.csv_file)
        counts = save_menu(args.db, rows)
    except UnicodeDecodeError:
        print("CSV failam jābūt UTF-8 kodējumā.", file=sys.stderr)
        return 2
    except ValueError as error:
        print(error, file=sys.stderr)
        return 2
    except (OSError, sqlite3.Error) as error:
        print(f"Neizdevās nolasīt failu vai saglabāt ēdienkarti: {error}", file=sys.stderr)
        return 3

    # Java-сервер читает этот JSON и показывает администратору итоги импорта.
    print(json.dumps(counts))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
