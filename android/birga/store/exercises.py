"""The exercise pictures of Sog'lom hayot: one source for the drawables and a picture to look at.

Style (0.9): a figure of rounded limbs on a 120 x 80 grid, in the brand colour; the limbs on the far
side are lighter, so the body reads in depth. A floor line with a soft shadow, and a saffron arrow
for the way the body moves. The same rounded strokes as the app's icons (store/icons.py).

Run from android/birga:
    python3 store/exercises.py              writes app/src/main/res/drawable/ex_<name>.xml
    python3 store/exercises.py --preview    also store/exercises-preview.png (needs: pip install cairosvg)
"""

import math
import os
import sys

BRAND = "@color/brand"
SAFFRON = "@color/saffron"
GREY = "@color/text_second"
SVG = {BRAND: "#2B45D9", SAFFRON: "#FFB01F", GREY: "#5C6278"}

LIMB = 6.5
TORSO = 10
FAR = 0.45
HEAD = 6.6


def n(v):
    return f"{round(v, 2):g}"


def path(points):
    return "M" + " L".join(f"{n(x)},{n(y)}" for x, y in points)


def circle(cx, cy, r):
    return f"M{n(cx - r)},{n(cy)} a{n(r)},{n(r)} 0 1,0 {n(2 * r)},0 a{n(r)},{n(r)} 0 1,0 {n(-2 * r)},0 Z"


def ellipse(cx, cy, rx, ry):
    return f"M{n(cx - rx)},{n(cy)} a{n(rx)},{n(ry)} 0 1,0 {n(2 * rx)},0 a{n(rx)},{n(ry)} 0 1,0 {n(-2 * rx)},0 Z"


def arrow(points, head=4.2):
    """A line through [points] with an open arrowhead at the last one."""
    (x1, y1), (x2, y2) = points[-2], points[-1]
    a = math.atan2(y2 - y1, x2 - x1)
    left = (x2 - head * math.cos(a - 0.6), y2 - head * math.sin(a - 0.6))
    right = (x2 - head * math.cos(a + 0.6), y2 - head * math.sin(a + 0.6))
    return [path(points), path([left, (x2, y2), right])]


class Picture:
    def __init__(self, what):
        self.what = what
        self.parts = []  # (kind, data, colour, width, alpha)

    def fill(self, data, colour=BRAND, alpha=1.0):
        self.parts.append(("fill", data, colour, 0, alpha))
        return self

    def line(self, points, colour=BRAND, width=LIMB, alpha=1.0):
        self.parts.append(("line", path(points), colour, width, alpha))
        return self

    def stroke(self, data, colour, width, alpha=1.0):
        self.parts.append(("line", data, colour, width, alpha))
        return self

    def floor(self, x1=8, x2=112, y=73, shadow=None):
        if shadow:
            cx, rx = shadow
            self.fill(ellipse(cx, y - 0.5, rx, 2.6), GREY, 0.14)
        return self.line([(x1, y), (x2, y)], GREY, 2, 0.5)

    def head(self, x, y):
        return self.fill(circle(x, y, HEAD))

    def torso(self, top, bottom):
        return self.line([top, bottom], BRAND, TORSO)

    def limb(self, *points, far=False):
        return self.line(list(points), BRAND, LIMB, FAR if far else 1.0)

    def move(self, *points):
        for data in arrow(list(points)):
            self.stroke(data, SAFFRON, 2.6)
        return self


def pictures():
    p = {}

    # --- Push-up, from the side, facing right ---
    up = Picture("Push-up: arms straight, the body one straight line.")
    up.floor(shadow=(52, 42))
    up.limb((81, 37), (82, 53), (83, 71), far=True)
    up.limb((52, 51), (33, 59), (16, 66), (11, 71), far=True)
    up.torso((84, 36), (52, 50))
    up.limb((52, 50), (34, 58), (17, 65), (12, 71))
    up.limb((84, 36), (86, 53), (87, 71))
    up.head(93, 30)
    up.move((106, 30), (106, 50))
    p["ex_pushup_a"] = up

    down = Picture("Push-up: the chest near the floor, elbows bent.")
    down.floor(shadow=(52, 44))
    down.limb((80, 56), (71, 59), (80, 71), far=True)
    down.limb((50, 61), (33, 64), (16, 67), (11, 71), far=True)
    down.torso((83, 55), (50, 60))
    down.limb((50, 60), (33, 63), (17, 66), (12, 71))
    down.limb((83, 55), (74, 61), (84, 71))
    down.head(92, 52)
    down.move((106, 58), (106, 38))
    p["ex_pushup_b"] = down

    # --- Squat, from the side, facing right ---
    stand = Picture("Squat: standing, arms forward.")
    stand.floor(shadow=(62, 16))
    stand.limb((59, 46), (60, 59), (59, 71), (66, 72), far=True)
    stand.limb((58, 24), (70, 27), (82, 28), far=True)
    stand.torso((60, 23), (60, 45))
    stand.limb((61, 45), (62, 58), (61, 71), (68, 72))
    stand.limb((61, 24), (73, 26), (85, 26))
    stand.head(61, 13)
    stand.move((40, 22), (40, 46))
    p["ex_squat_a"] = stand

    sit = Picture("Squat: down, thighs level with the floor, back straight.")
    sit.floor(shadow=(58, 20))
    sit.limb((44, 54), (61, 54), (59, 71), (66, 72), far=True)
    sit.limb((52, 33), (65, 34), (78, 34), far=True)
    sit.torso((55, 32), (44, 53))
    sit.limb((45, 53), (63, 53), (61, 71), (68, 72))
    sit.limb((55, 33), (68, 33), (81, 33))
    sit.head(59, 23)
    sit.move((30, 60), (30, 36))
    p["ex_squat_b"] = sit

    # --- Jumping jack, from the front ---
    closed = Picture("Jumping jack: legs together, arms down.")
    closed.floor(shadow=(60, 14))
    closed.limb((55, 46), (55, 59), (56, 71))
    closed.limb((65, 46), (65, 59), (64, 71))
    closed.torso((60, 24), (60, 45))
    closed.limb((53, 25), (50, 36), (49, 47))
    closed.limb((67, 25), (70, 36), (71, 47))
    closed.head(60, 13)
    closed.move((84, 44), (92, 30))
    closed.move((36, 44), (28, 30))
    p["ex_jump_a"] = closed

    opened = Picture("Jumping jack: legs apart, arms over the head.")
    opened.floor(shadow=(60, 22))
    opened.limb((56, 46), (49, 59), (42, 71))
    opened.limb((64, 46), (71, 59), (78, 71))
    opened.torso((60, 24), (60, 45))
    opened.limb((54, 24), (46, 15), (42, 5))
    opened.limb((66, 24), (74, 15), (78, 5))
    opened.head(60, 13)
    opened.move((28, 60), (34, 70))
    opened.move((92, 60), (86, 70))
    p["ex_jump_b"] = opened

    # --- Pull-up, from the front, on a bar ---
    def bar(pic):
        pic.line([(22, 20), (98, 20)], GREY, 3.2)
        pic.line([(22, 14), (22, 26)], GREY, 3.2)
        pic.line([(98, 14), (98, 26)], GREY, 3.2)

    hang = Picture("Pull-up: hanging, arms straight.")
    bar(hang)
    hang.limb((45, 20), (49, 31), (53, 42))
    hang.limb((75, 20), (71, 31), (67, 42))
    hang.torso((60, 42), (60, 62))
    hang.limb((57, 62), (56, 70), (57, 78))
    hang.limb((63, 62), (64, 70), (63, 78))
    hang.head(60, 35)
    hang.move((88, 58), (88, 36))
    p["ex_pullup_a"] = hang

    top = Picture("Pull-up: the chin over the bar, elbows bent.")
    bar(top)
    top.limb((45, 20), (40, 30), (52, 34))
    top.limb((75, 20), (80, 30), (68, 34))
    top.torso((60, 30), (60, 50))
    top.limb((57, 50), (56, 58), (57, 66))
    top.limb((63, 50), (64, 58), (63, 66))
    top.head(60, 12)
    top.move((92, 36), (92, 58))
    p["ex_pullup_b"] = top

    # --- Plank, from the side, facing right ---
    plank = Picture("Plank: on the forearms, the body one straight line, held.")
    plank.floor(shadow=(54, 44))
    plank.limb((79, 54), (79, 71), (92, 71), far=True)
    plank.limb((50, 60), (33, 63), (16, 67), (11, 71), far=True)
    plank.torso((82, 53), (50, 59))
    plank.limb((50, 59), (33, 63), (17, 66), (12, 71))
    plank.limb((82, 53), (82, 71), (95, 71))
    plank.head(91, 48)
    plank.stroke(path([(16, 55), (86, 41)]), SAFFRON, 2.2)
    plank.stroke(path([(16, 51), (16, 59)]), SAFFRON, 2.2)
    plank.stroke(path([(86, 37), (86, 45)]), SAFFRON, 2.2)
    p["ex_plank_a"] = plank
    return p


def drawable(pic):
    out = []
    for kind, data, colour, width, alpha in pic.parts:
        if kind == "fill":
            a = f'\n        android:fillAlpha="{n(alpha)}"' if alpha < 1 else ""
            out.append(f'    <path\n        android:pathData="{data}"\n        android:fillColor="{colour}"{a} />')
        else:
            a = f'\n        android:strokeAlpha="{n(alpha)}"' if alpha < 1 else ""
            out.append(f'    <path\n        android:pathData="{data}"\n        android:strokeColor="{colour}"\n        android:strokeWidth="{n(width)}"{a}\n'
                       f'        android:strokeLineCap="round"\n        android:strokeLineJoin="round" />')
    body = "\n".join(out)
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Exercise picture (Sogʻlom hayot): {pic.what} Made by store/exercises.py: change it there. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="120dp"\n    android:height="80dp"\n'
            f'    android:viewportWidth="120"\n    android:viewportHeight="80">\n{body}\n</vector>\n')


def svg(pic, tint=None):
    out = []
    for kind, data, colour, width, alpha in pic.parts:
        c = tint or SVG[colour]
        if kind == "fill":
            out.append(f'<path d="{data}" fill="{c}" fill-opacity="{n(alpha)}"/>')
        else:
            out.append(f'<path d="{data}" fill="none" stroke="{c}" stroke-width="{n(width)}" stroke-opacity="{n(alpha)}" stroke-linecap="round" stroke-linejoin="round"/>')
    return "".join(out)


def preview(pics):
    names = list(pics)
    w, h = 300, 230
    cols = 3
    rows = (len(names) + cols - 1) // cols
    parts = [f'<rect width="{cols * w}" height="{rows * h}" fill="#EEF0FB"/>']
    for i, name in enumerate(names):
        x, y = (i % cols) * w, (i // cols) * h
        parts.append(f'<rect x="{x + 10}" y="{y + 10}" width="{w - 20}" height="{h - 20}" rx="18" fill="#DDE3FF"/>')
        parts.append(f'<g transform="translate({x + 30},{y + 22}) scale(2)">{svg(pics[name])}</g>')
        parts.append(f'<text x="{x + w - 20}" y="{y + h - 18}" font-family="sans-serif" font-size="12" fill="#5C6278" text-anchor="end">{name}</text>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{cols * w}" height="{rows * h}">{"".join(parts)}</svg>'


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    res = os.path.join(here, "..", "app", "src", "main", "res", "drawable")
    pics = pictures()
    for name, pic in pics.items():
        with open(os.path.join(res, name + ".xml"), "w", encoding="utf-8", newline="\n") as f:
            f.write(drawable(pic))
    print(f"{len(pics)} pictures written to app/src/main/res/drawable")
    if "--preview" in sys.argv:
        import cairosvg

        out = os.path.join(here, "exercises-preview.png")
        cairosvg.svg2png(bytestring=preview(pics).encode(), write_to=out)
        print("preview:", out)


if __name__ == "__main__":
    main()
