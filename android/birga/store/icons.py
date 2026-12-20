"""The app's own icons: one source for the Android drawables and a picture to look at.

Style (0.8): a 24 x 24 grid, a 2 px margin, rounded strokes of 1.9 and a soft fill of the same
colour at 22 % under the main shape (duotone). Every icon is tinted in code; the fill keeps its
transparency under a tint, so the two tones stay on any colour.

Run from android/birga:
    python3 store/icons.py              writes app/src/main/res/drawable/ic_<name>.xml
    python3 store/icons.py --preview    also store/icons-preview.png (needs: pip install cairosvg)

Change an icon here, never in its .xml: the next run overwrites the .xml.
Circles are written as two arcs: Android's pathData has no <circle>.
"""

import os
import sys

STROKE = 1.9
SOFT = 0.22


def n(value):
    """A number for path data: at most two decimals, no trailing zeros (14.9, not 14.899999999999999)."""
    return f"{round(value, 2):g}"


def circle(cx, cy, r):
    """A circle as path data (two half arcs)."""
    return f"M{n(cx - r)},{n(cy)} a{n(r)},{n(r)} 0 1,0 {n(2 * r)},0 a{n(r)},{n(r)} 0 1,0 {n(-2 * r)},0 Z"


def rect(x1, y1, x2, y2, r):
    """A rounded rectangle as path data."""
    r_ = n(r)
    return (f"M{n(x1 + r)},{n(y1)} H{n(x2 - r)} A{r_},{r_} 0 0,1 {n(x2)},{n(y1 + r)} V{n(y2 - r)} A{r_},{r_} 0 0,1 {n(x2 - r)},{n(y2)} "
            f"H{n(x1 + r)} A{r_},{r_} 0 0,1 {n(x1)},{n(y2 - r)} V{n(y1 + r)} A{r_},{r_} 0 0,1 {n(x1 + r)},{n(y1)} Z")


# name: (where it is used, [(kind, path data)]). kind: "soft" (the 22 % fill), "line" (stroke), "dot" (solid fill).
HOUSE = "M4.5,10.2 L12,3.8 L19.5,10.2 V18.5 A2,2 0 0,1 17.5,20.5 H6.5 A2,2 0 0,1 4.5,18.5 Z"
DROP = "M12,3.6 C9.6,7.2 6.2,10.6 6.2,14.4 A5.8,5.8 0 0,0 17.8,14.4 C17.8,10.6 14.4,7.2 12,3.6 Z"
HEART = "M12,20 C7.5,17.2 3.5,13.6 3.5,9.2 A4.6,4.6 0 0,1 12,6.6 A4.6,4.6 0 0,1 20.5,9.2 C20.5,13.6 16.5,17.2 12,20 Z"
PIN = "M12,21 C8.5,17.6 5,13.8 5,9.8 A7,7 0 0,1 19,9.8 C19,13.8 15.5,17.6 12,21 Z"
BELL = "M6,16.2 V11 A6,6 0 0,1 18,11 V16.2 L19.6,18 H4.4 Z"
SHIELD = "M12,3.3 L19,6 V11.4 C19,15.7 16.1,19 12,20.7 C7.9,19 5,15.7 5,11.4 V6 Z"
PAGE = "M13.8,3.5 H7 A2,2 0 0,0 5,5.5 V18.5 A2,2 0 0,0 7,20.5 H17 A2,2 0 0,0 19,18.5 V8.7 Z"
MOON = "M19.8,14.6 A8,8 0 1,1 9.4,4.2 A6.3,6.3 0 0,0 19.8,14.6 Z"
PLANE = "M20.5,3.5 L3.5,10.6 L10.4,13.6 L13.4,20.5 Z"
PENCIL = "M15.2,4.6 L19.4,8.8 L9,19.2 L4.2,19.8 L4.8,15 Z"
STAR = "M12,3.6 L14.6,8.9 L20.4,9.7 L16.2,13.8 L17.2,19.6 L12,16.9 L6.8,19.6 L7.8,13.8 L3.6,9.7 L9.4,8.9 Z"
FOOT = "M7.3,3.5 C5.3,3.5 4.2,5.6 4.2,8.2 C4.2,10.3 5,11.8 5.4,13.4 H9.4 C9.8,11.8 10.6,10.3 10.6,8.2 C10.6,5.6 9.4,3.5 7.3,3.5 Z"

ICONS = {
    "ic_home": ("Bottom menu: Asosiy; the child's Bugun.", [
        ("soft", HOUSE),
        ("line", "M3,11.4 L12,3.8 L21,11.4"),
        ("line", "M4.5,10.2 V18.5 A2,2 0 0,0 6.5,20.5 H17.5 A2,2 0 0,0 19.5,18.5 V10.2"),
        ("line", "M9.8,20.5 V15.8 A2.2,2.2 0 0,1 14.2,15.8 V20.5"),
    ]),
    "ic_tasks": ("Bottom menu: Vazifalar; the home tile Vazifa berish.", [
        ("soft", rect(5, 4.5, 19, 21, 2.2)),
        ("line", "M8.8,4.5 H7.2 A2.2,2.2 0 0,0 5,6.7 V18.8 A2.2,2.2 0 0,0 7.2,21 H16.8 A2.2,2.2 0 0,0 19,18.8 V6.7 A2.2,2.2 0 0,0 16.8,4.5 H15.2"),
        ("line", rect(8.8, 2.8, 15.2, 6.2, 1.4)),
        ("line", "M8.6,13.4 L11,15.8 L15.6,11"),
    ]),
    "ic_family": ("Bottom menu: Oila; a new phone waits for approval.", [
        ("soft", circle(9, 7.8, 3.3)),
        ("soft", "M2.8,20 C2.8,16.4 5.6,13.8 9,13.8 C12.4,13.8 15.2,16.4 15.2,20 Z"),
        ("line", circle(9, 7.8, 3.3)),
        ("line", "M2.8,20 C2.8,16.4 5.6,13.8 9,13.8 C12.4,13.8 15.2,16.4 15.2,20"),
        ("line", circle(17.2, 10.2, 2.3)),
        ("line", "M15.6,15.2 C16.1,15 16.6,14.9 17.2,14.9 C19.4,14.9 21.2,16.7 21.2,20"),
    ]),
    "ic_person": ("Bottom menu: Profil; the profile lines.", [
        ("soft", circle(12, 8, 4)),
        ("soft", "M4.5,20.5 C5.3,16.7 8.3,14.4 12,14.4 C15.7,14.4 18.7,16.7 19.5,20.5 Z"),
        ("line", circle(12, 8, 4)),
        ("line", "M4.5,20.5 C5.3,16.7 8.3,14.4 12,14.4 C15.7,14.4 18.7,16.7 19.5,20.5"),
    ]),
    "ic_check": ("A step done (Boshlash), a task done, the chosen language.", [
        ("line", "M5,12.6 L9.6,17.2 L19,7.6"),
    ]),
    "ic_back": ("The back button of every screen's title.", [
        ("line", "M19.5,12 H5"),
        ("line", "M11,5.5 L4.5,12 L11,18.5"),
    ]),
    "ic_menu": ("The side menu of a child's page: its sections, one tap away.", [
        ("line", "M4,6.5 H20"),
        ("line", "M4,12 H20"),
        ("line", "M4,17.5 H14"),
    ]),
    "ic_switch": ("Hisob almashtirish: another account or another part of the app.", [
        ("line", "M4.5,8.5 H18.5"),
        ("line", "M15,5 L18.5,8.5 L15,12"),
        ("line", "M19.5,15.5 H5.5"),
        ("line", "M9,12 L5.5,15.5 L9,19"),
    ]),
    "ic_chevron": ("The end of a settings line that leads to another screen.", [
        ("line", "M9.5,5.8 L15.7,12 L9.5,18.2"),
    ]),
    "ic_time": ("Ekran vaqti; Telefon jim qoldi; the weekly report's time.", [
        ("soft", circle(12, 12.6, 8)),
        ("line", circle(12, 12.6, 8)),
        ("line", "M12,8.4 V12.6 L14.8,14.4"),
        ("line", "M9.8,2.8 H14.2"),
    ]),
    "ic_apps": ("Ilovalar: blocked or always open apps.", [
        ("soft", rect(13.5, 3.5, 20.5, 10.5, 2.2)),
        ("soft", rect(3.5, 13.5, 10.5, 20.5, 2.2)),
        ("line", rect(3.5, 3.5, 10.5, 10.5, 2.2)),
        ("line", rect(13.5, 3.5, 20.5, 10.5, 2.2)),
        ("line", rect(3.5, 13.5, 10.5, 20.5, 2.2)),
        ("line", rect(13.5, 13.5, 20.5, 20.5, 2.2)),
    ]),
    "ic_place": ("Joylashuv: the child's place and the day's route.", [
        ("soft", PIN),
        ("line", PIN),
        ("line", circle(12, 9.8, 2.6)),
    ]),
    "ic_gift": ("Ball va sovgʻalar; the child's Sovgʻalar.", [
        ("soft", rect(4.8, 11, 19.2, 20.5, 1.8)),
        ("line", "M4.8,11 V18.7 A1.8,1.8 0 0,0 6.6,20.5 H17.4 A1.8,1.8 0 0,0 19.2,18.7 V11"),
        ("line", rect(3.5, 7.5, 20.5, 11, 1.4)),
        ("line", "M12,7.5 V20.5"),
        ("line", "M12,7.5 C11,4.9 9.4,3.8 8,4.3 C6.6,4.8 6.9,7 8.6,7.5 Z"),
        ("line", "M12,7.5 C13,4.9 14.6,3.8 16,4.3 C17.4,4.8 17.1,7 15.4,7.5 Z"),
    ]),
    "ic_review": ("Tekshirish: handed-in tasks to approve.", [
        ("soft", circle(10.6, 10.6, 6.6)),
        ("line", circle(10.6, 10.6, 6.6)),
        ("line", "M15.5,15.5 L20.5,20.5"),
        ("line", "M7.8,10.8 L9.8,12.8 L13.4,9"),
    ]),
    "ic_book": ("Tez orada: lessons for parents.", [
        ("soft", "M12,6.6 C10,5.1 7.2,4.6 3.5,4.9 V17.9 C7.2,17.6 10,18.1 12,19.6 Z"),
        ("soft", "M12,6.6 C14,5.1 16.8,4.6 20.5,4.9 V17.9 C16.8,17.6 14,18.1 12,19.6 Z"),
        ("line", "M12,6.6 C10,5.1 7.2,4.6 3.5,4.9 V17.9 C7.2,17.6 10,18.1 12,19.6 C14,18.1 16.8,17.6 20.5,17.9 V4.9 C16.8,4.6 14,5.1 12,6.6 Z"),
        ("line", "M12,6.6 V19.6"),
    ]),
    "ic_drop": ("A task about washing and tidiness (gigiyena): a drop of water.", [
        ("soft", DROP),
        ("line", DROP),
        ("line", "M9.4,14.2 A2.8,2.8 0 0,0 11.6,16.8"),
    ]),
    "ic_pill": ("Dori, shifokor va emlash: a capsule.", [
        ("soft", "M10.13,18.53 L14.33,14.33 L9.67,9.67 L5.47,13.87 A3.3,3.3 0 0,0 10.13,18.53 Z"),
        ("line", "M10.13,18.53 L18.53,10.13 A3.3,3.3 0 0,0 13.87,5.47 L5.47,13.87 A3.3,3.3 0 0,0 10.13,18.53 Z"),
        ("line", "M9.67,9.67 L14.33,14.33"),
    ]),
    "ic_puzzle": ("Aql oʻyinlari: a puzzle piece.", [
        ("soft", "M5,8 H9.5 A2,2 0 1,1 12.5,8 H17 V10.5 A2,2 0 1,1 17,13.5 V19 H5 Z"),
        ("line", "M5,8 H9.5 A2,2 0 1,1 12.5,8 H17 V10.5 A2,2 0 1,1 17,13.5 V19 H5 Z"),
    ]),
    "ic_heart": ("Sogʻlom hayot: a heart with a pulse.", [
        ("soft", HEART),
        ("line", HEART),
        ("line", "M6.6,11.6 H9.2 L10.6,9 L12.8,14 L14.2,11.6 H17.4"),
    ]),
    "ic_bell": ("Bildirishnomalar; SOS; Tez orada: reminders.", [
        ("soft", BELL),
        ("line", BELL),
        ("line", "M12,3 V5"),
        ("line", "M9.8,20.6 A2.3,2.3 0 0,0 14.2,20.6"),
    ]),
    "ic_school": ("Tez orada: teachers and kindergartens.", [
        ("soft", "M2.5,9.4 L12,4.8 L21.5,9.4 L12,14 Z"),
        ("line", "M2.5,9.4 L12,4.8 L21.5,9.4 L12,14 Z"),
        ("line", "M6.4,11.3 V15.8 C6.4,17.6 9,19.2 12,19.2 C15,19.2 17.6,17.6 17.6,15.8 V11.3"),
        ("line", "M21.5,9.4 V14.4"),
    ]),
    "ic_language": ("Til: the app's language.", [
        ("soft", circle(12, 12, 8.5)),
        ("line", circle(12, 12, 8.5)),
        ("line", "M3.5,12 H20.5"),
        ("line", "M12,3.5 C9.7,5.8 8.6,8.8 8.6,12 C8.6,15.2 9.7,18.2 12,20.5 C14.3,18.2 15.4,15.2 15.4,12 C15.4,8.8 14.3,5.8 12,3.5 Z"),
    ]),
    "ic_dark": ("Koʻrinish: light or dark; Tinch vaqt.", [
        ("soft", MOON),
        ("line", MOON),
        ("line", "M17.2,3.6 V6.4 M15.8,5 H18.6"),
    ]),
    "ic_sun": ("Yorugʻ rejimga oʻtish (shown while the app is dark).", [
        ("soft", circle(12, 12, 4.2)),
        ("line", circle(12, 12, 4.2)),
        ("line", "M12,2.8 V4.6 M12,19.4 V21.2 M2.8,12 H4.6 M19.4,12 H21.2"),
        ("line", "M5.5,5.5 L6.8,6.8 M17.2,17.2 L18.5,18.5 M5.5,18.5 L6.8,17.2 M17.2,6.8 L18.5,5.5"),
    ]),
    "ic_down": ("The small arrow of a button that opens a list (the language).", [
        ("line", "M6.5,9.5 L12,15 L17.5,9.5"),
    ]),
    "ic_finger": ("Barmoq izi bilan ochish (the app's lock).", [
        ("line", "M7.2,5.6 A8,8 0 0,1 18.6,8.4"),
        ("line", "M5.2,9.6 A7,7 0 0,1 19,11.6 V13.2"),
        ("line", "M8.4,19.4 C7.8,17.6 7.6,15.8 7.6,13.6 A4.4,4.4 0 0,1 16.4,13.6 V14.6"),
        ("line", "M12,13.4 V15 C12,17 12.6,18.8 13.6,20.4"),
        ("line", "M16.2,18.2 C16.4,17.4 16.4,16.6 16.4,16"),
    ]),
    "ic_help": ("Yordam va fikr.", [
        ("soft", circle(12, 12, 8.5)),
        ("line", circle(12, 12, 8.5)),
        ("line", "M9.6,9.6 A2.5,2.5 0 1,1 13.4,11.7 C12.6,12.2 12,12.8 12,13.8 V14.2"),
        ("dot", circle(12, 17.1, 1.2)),
    ]),
    "ic_shield": ("Maxfiylik siyosati; Himoya oʻchirildi.", [
        ("soft", SHIELD),
        ("line", SHIELD),
        ("line", "M9,12 L11.2,14.2 L15.2,10"),
    ]),
    "ic_doc": ("Foydalanish shartlari; the fonts' licence.", [
        ("soft", PAGE),
        ("line", PAGE),
        ("line", "M13.8,3.5 V7.2 A1.5,1.5 0 0,0 15.3,8.7 H19"),
        ("line", "M8.8,12.8 H15.2 M8.8,16.4 H13"),
    ]),
    "ic_info": ("Ilova haqida.", [
        ("soft", circle(12, 12, 8.5)),
        ("line", circle(12, 12, 8.5)),
        ("line", "M12,11 V16.4"),
        ("dot", circle(12, 7.8, 1.2)),
    ]),
    "ic_logout": ("Chiqish: signing out of this phone.", [
        ("soft", "M10.5,3.8 H6.5 A2,2 0 0,0 4.5,5.8 V18.2 A2,2 0 0,0 6.5,20.2 H10.5 Z"),
        ("line", "M10.5,3.8 H6.5 A2,2 0 0,0 4.5,5.8 V18.2 A2,2 0 0,0 6.5,20.2 H10.5"),
        ("line", "M10.8,12 H20"),
        ("line", "M16.4,8.2 L20.2,12 L16.4,15.8"),
    ]),
    "ic_edit": ("The pencil on the profile card.", [
        ("soft", PENCIL),
        ("line", PENCIL),
        ("line", "M13,6.8 L17.2,11"),
    ]),
    "ic_send": ("Telegram hisobot.", [
        ("soft", PLANE),
        ("line", PLANE),
        ("line", "M10.4,13.6 L20.5,3.5"),
    ]),
    "ic_lock": ("A value that cannot be changed here: the phone number.", [
        ("soft", rect(4.8, 10.5, 19.2, 20.6, 2.4)),
        ("line", rect(4.8, 10.5, 19.2, 20.6, 2.4)),
        ("line", "M8,10.5 V7.8 A4,4 0 0,1 16,7.8 V10.5"),
        ("line", "M12,14.6 V16.6"),
    ]),
    "ic_walk": ("Kunlik qadam maqsadi: two footprints.", [
        ("soft", FOOT),
        ("line", FOOT),
        ("line", "M5.6,15.6 H9.2 V16.4 A1.8,1.8 0 0,1 5.6,16.4 Z"),
        ("soft", "M16.7,6.5 C18.7,6.5 19.8,8.6 19.8,11.2 C19.8,13.3 19,14.8 18.6,16.4 H14.6 C14.2,14.8 13.4,13.3 13.4,11.2 C13.4,8.6 14.6,6.5 16.7,6.5 Z"),
        ("line", "M16.7,6.5 C18.7,6.5 19.8,8.6 19.8,11.2 C19.8,13.3 19,14.8 18.6,16.4 H14.6 C14.2,14.8 13.4,13.3 13.4,11.2 C13.4,8.6 14.6,6.5 16.7,6.5 Z"),
        ("line", "M14.8,18.6 H18.4 V19.4 A1.8,1.8 0 0,1 14.8,19.4 Z"),
    ]),
    "ic_run": ("Kunlar tarixi: a day with a run (0.10).", [
        ("soft", circle(15.4, 5, 2.3)),
        ("line", circle(15.4, 5, 2.3)),
        ("line", "M13.4,9 L11.6,14.2"),
        ("line", "M13.4,9 L9.8,10.4 L7.6,9.2"),
        ("line", "M13.4,9 L16.2,11.8 L18.9,10.8"),
        ("line", "M11.6,14.2 L14.8,16.4 L13.6,20.5"),
        ("line", "M11.6,14.2 L9.4,17.6 L5.3,18.2"),
    ]),
    "ic_star": ("The plan; Sovgʻaga yetildi.", [
        ("soft", STAR),
        ("line", STAR),
    ]),
}

ORDER = ["soft", "line", "dot"]


def drawable(name):
    what, parts = ICONS[name]
    paths = []
    for kind in ORDER:
        for part_kind, data in parts:
            if part_kind != kind:
                continue
            if kind == "line":
                paths.append(
                    f'    <path\n        android:pathData="{data}"\n        android:strokeColor="@color/text"\n'
                    f'        android:strokeWidth="{STROKE}"\n        android:strokeLineCap="round"\n        android:strokeLineJoin="round" />'
                )
            else:
                alpha = f'\n        android:fillAlpha="{SOFT}"' if kind == "soft" else ""
                paths.append(f'    <path\n        android:pathData="{data}"\n        android:fillColor="@color/text"{alpha} />')
    body = "\n".join(paths)
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {what} Made by store/icons.py: change it there. Tinted in code. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="24dp"\n    android:height="24dp"\n'
            f'    android:viewportWidth="24"\n    android:viewportHeight="24">\n{body}\n</vector>\n')


def svg(name, color="#16181D"):
    """The same icon as SVG paths (for the preview and the design canvas)."""
    out = []
    for kind in ORDER:
        for part_kind, data in ICONS[name][1]:
            if part_kind != kind:
                continue
            if kind == "line":
                out.append(f'<path d="{data}" fill="none" stroke="{color}" stroke-width="{STROKE}" stroke-linecap="round" stroke-linejoin="round"/>')
            elif kind == "soft":
                out.append(f'<path d="{data}" fill="{color}" fill-opacity="{SOFT}"/>')
            else:
                out.append(f'<path d="{data}" fill="{color}"/>')
    return "".join(out)


def preview():
    """Every icon three ways: large, at its real size on a tinted square, and on the dark card."""
    names = list(ICONS)
    cols, cell = 7, 150
    rows = (len(names) + cols - 1) // cols
    parts = [f'<rect width="{cols * cell}" height="{rows * cell}" fill="#F4F4F1"/>']
    for i, name in enumerate(names):
        x, y = (i % cols) * cell, (i // cols) * cell
        parts.append(f'<rect x="{x + 8}" y="{y + 8}" width="{cell - 16}" height="{cell - 16}" rx="18" fill="#FFFFFF"/>')
        parts.append(f'<g transform="translate({x + 35},{y + 16}) scale(3.4)">{svg(name)}</g>')
        parts.append(f'<rect x="{x + 22}" y="{y + 102}" width="40" height="40" rx="12" fill="#E3E8F4"/>')
        parts.append(f'<g transform="translate({x + 31},{y + 111}) scale(0.917)">{svg(name, "#22408A")}</g>')
        parts.append(f'<rect x="{x + 72}" y="{y + 102}" width="40" height="40" rx="12" fill="#1A1C21"/>')
        parts.append(f'<g transform="translate({x + 81},{y + 111}) scale(0.917)">{svg(name, "#EDEDEA")}</g>')
        parts.append(f'<text x="{x + cell - 14}" y="{y + 30}" font-family="sans-serif" font-size="11" fill="#5E636E" text-anchor="end">{name[3:]}</text>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{cols * cell}" height="{rows * cell}">{"".join(parts)}</svg>'


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    res = os.path.join(here, "..", "app", "src", "main", "res", "drawable")
    for name in ICONS:
        with open(os.path.join(res, name + ".xml"), "w", encoding="utf-8", newline="\n") as f:
            f.write(drawable(name))
    print(f"{len(ICONS)} icons written to app/src/main/res/drawable")
    if "--preview" in sys.argv:
        import cairosvg

        out = os.path.join(here, "icons-preview.png")
        cairosvg.svg2png(bytestring=preview().encode(), write_to=out)
        print("preview:", out)


if __name__ == "__main__":
    main()
