#!/usr/bin/env python3
from __future__ import annotations

import re
from pathlib import Path


LINE_RE = re.compile(r'^(\s*)<string name="([^"]+)">(.*)</string>\s*$')

UPDATES: dict[str, dict[str, str]] = {
    "ru": {
        "explore_search_label": "Поиск дайв-сайтов...",
        "explore_search_centers": "Поиск дайв-центров...",
        "explore_search_shops": "Поиск магазинов...",
        "explore_sites": "Дайв-сайты",
        "explore_centers": "Дайв-центры",
        "explore_shops": "Магазины",
        "profile_service_section": "Услуги",
        "trip_create_equipment_available": "Доступна аренда снаряжения",
        "trip_create_import_add_link": "Добавить поездку по ссылке",
        "trip_create_nitrox_available": "Доступен Nitrox",
        "trip_create_photo_add_photos": "Добавить фотографии",
        "trip_create_section_capacity": "Вместимость",
        "trip_create_section_description": "Описание",
        "trip_create_section_import": "Импорт с сайта",
        "trip_create_section_main": "Основная информация",
        "trip_create_section_options": "Опции",
        "trip_create_section_requirements": "Требования",
        "auth_oauth_google_soon": "В этой сборке Google Sign-In не настроен (добавьте Web client ID в Firebase).",
    },
    "es": {
        "trip_create_equipment_available": "Alquiler de equipo disponible",
        "trip_create_import_add_link": "Agregar viaje por enlace",
        "trip_create_nitrox_available": "Nitrox disponible",
        "trip_create_photo_add_photos": "Agregar fotos",
        "trip_create_section_capacity": "Capacidad",
        "trip_create_section_description": "Descripción",
        "trip_create_section_import": "Importar desde el sitio",
        "trip_create_section_main": "Información principal",
        "trip_create_section_options": "Opciones",
        "trip_create_section_requirements": "Requisitos",
    },
    "de": {
        "trip_create_equipment_available": "Ausruestungsverleih verfuegbar",
        "trip_create_import_add_link": "Reise per Link hinzufuegen",
        "trip_create_nitrox_available": "Nitrox verfuegbar",
        "trip_create_photo_add_photos": "Fotos hinzufuegen",
        "trip_create_section_capacity": "Kapazitaet",
        "trip_create_section_description": "Beschreibung",
        "trip_create_section_import": "Von Website importieren",
        "trip_create_section_main": "Hauptinformationen",
        "trip_create_section_options": "Optionen",
        "trip_create_section_requirements": "Anforderungen",
    },
    "fr": {
        "trip_create_equipment_available": "Location de materiel disponible",
        "trip_create_import_add_link": "Ajouter un voyage via un lien",
        "trip_create_nitrox_available": "Nitrox disponible",
        "trip_create_photo_add_photos": "Ajouter des photos",
        "trip_create_section_capacity": "Capacite",
        "trip_create_section_description": "Description",
        "trip_create_section_import": "Importer depuis le site",
        "trip_create_section_main": "Informations principales",
        "trip_create_section_options": "Options",
        "trip_create_section_requirements": "Exigences",
    },
    "zh": {
        "trip_create_equipment_available": "可提供装备租赁",
        "trip_create_import_add_link": "通过链接添加行程",
        "trip_create_nitrox_available": "提供 Nitrox",
        "trip_create_photo_add_photos": "添加照片",
        "trip_create_section_capacity": "容量",
        "trip_create_section_description": "描述",
        "trip_create_section_import": "从网站导入",
        "trip_create_section_main": "主要信息",
        "trip_create_section_options": "选项",
        "trip_create_section_requirements": "要求",
    },
    "ar": {
        "trip_create_equipment_available": "تتوفر خدمة تأجير المعدات",
        "trip_create_import_add_link": "إضافة رحلة عبر الرابط",
        "trip_create_nitrox_available": "Nitrox متاح",
        "trip_create_photo_add_photos": "إضافة صور",
        "trip_create_section_capacity": "السعة",
        "trip_create_section_description": "الوصف",
        "trip_create_section_import": "استيراد من الموقع",
        "trip_create_section_main": "المعلومات الرئيسية",
        "trip_create_section_options": "الخيارات",
        "trip_create_section_requirements": "المتطلبات",
    },
}


def patch_locale_file(path: Path, updates: dict[str, str]) -> int:
    lines = path.read_text(encoding="utf-8").splitlines()
    changed = 0
    out: list[str] = []
    for line in lines:
        m = LINE_RE.match(line)
        if not m:
            out.append(line)
            continue
        indent, key, _ = m.groups()
        if key in updates:
            out.append(f'{indent}<string name="{key}">{updates[key]}</string>')
            changed += 1
        else:
            out.append(line)
    path.write_text("\n".join(out) + "\n", encoding="utf-8")
    return changed


def main() -> int:
    root = Path(__file__).resolve().parents[1] / "DiveHubAndroid" / "app" / "src" / "main" / "res"
    total = 0
    for lang, updates in UPDATES.items():
        file_path = root / f"values-{lang}" / "strings.xml"
        if not file_path.exists():
            continue
        changed = patch_locale_file(file_path, updates)
        total += changed
        print(f"{lang}: updated {changed} entries")
    print(f"Total updates: {total}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
