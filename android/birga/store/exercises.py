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
SVG = {BRAND: "#22408A", SAFFRON: "#E8A317", GREY: "#5E636E"}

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

    # --- 0.11: lunge, from the side, facing right ---
    lstand = Picture("Lunge: standing tall, hands on the hips.")
    lstand.floor(shadow=(62, 16))
    lstand.limb((59, 46), (60, 59), (59, 71), (66, 72), far=True)
    lstand.limb((58, 25), (52, 35), (57, 43), far=True)
    lstand.torso((60, 23), (60, 45))
    lstand.limb((61, 45), (62, 58), (61, 71), (68, 72))
    lstand.limb((61, 25), (68, 35), (63, 43))
    lstand.head(61, 13)
    lstand.move((76, 62), (96, 62))
    p["ex_lunge_a"] = lstand

    ldown = Picture("Lunge: a big step forward, both knees bent, the back knee near the floor.")
    ldown.floor(shadow=(58, 30))
    ldown.limb((54, 51), (41, 66), (29, 69), (25, 72), far=True)
    ldown.limb((54, 30), (48, 40), (53, 48), far=True)
    ldown.torso((56, 29), (56, 50))
    ldown.limb((57, 50), (75, 51), (76, 71), (83, 72))
    ldown.limb((57, 30), (64, 40), (59, 48))
    ldown.head(57, 18)
    ldown.move((100, 62), (100, 40))
    p["ex_lunge_b"] = ldown

    # --- High knees, from the side, facing right ---
    def knee_up(near_up):
        pic = Picture("High knees: one knee up to the hips, running on the spot." if near_up else "High knees: the other knee up.")
        pic.floor(shadow=(62, 14))
        if near_up:
            pic.limb((59, 46), (60, 59), (59, 71), (66, 72), far=True)
            pic.limb((58, 25), (66, 33), (73, 28), far=True)
        else:
            pic.limb((59, 46), (72, 47), (71, 60), (77, 61), far=True)
            pic.limb((58, 25), (52, 34), (57, 41), far=True)
        pic.torso((60, 23), (60, 45))
        if near_up:
            pic.limb((61, 45), (74, 46), (73, 59), (79, 60))
            pic.limb((61, 25), (55, 34), (60, 41))
        else:
            pic.limb((61, 45), (62, 58), (61, 71), (68, 72))
            pic.limb((61, 25), (69, 33), (76, 28))
        pic.head(61, 13)
        pic.move((92, 64), (92, 46))
        return pic

    p["ex_knees_a"] = knee_up(True)
    p["ex_knees_b"] = knee_up(False)

    # --- Sit-up, from the side, the head to the left ---
    slie = Picture("Sit-up: lying on the back, knees bent, feet on the floor.")
    slie.floor(shadow=(54, 40))
    slie.limb((57, 66), (72, 49), (85, 70), (91, 71), far=True)
    slie.torso((31, 65), (58, 67))
    slie.limb((59, 67), (75, 50), (88, 70), (94, 71))
    slie.limb((33, 64), (41, 58), (47, 61))
    slie.head(21, 63)
    slie.move((30, 52), (42, 36))
    p["ex_situp_a"] = slie

    sup = Picture("Sit-up: the body up towards the knees.")
    sup.floor(shadow=(66, 30))
    sup.limb((57, 66), (72, 49), (85, 70), (91, 71), far=True)
    sup.torso((50, 42), (58, 66))
    sup.limb((59, 67), (75, 50), (88, 70), (94, 71))
    sup.limb((51, 44), (60, 48), (68, 47))
    sup.head(50, 31)
    sup.move((36, 40), (26, 58))
    p["ex_situp_b"] = sup

    # --- Glute bridge, from the side, the head to the left ---
    blie = Picture("Glute bridge: lying on the back, knees bent, hips on the floor.")
    blie.floor(shadow=(54, 40))
    blie.limb((55, 66), (73, 50), (84, 70), (90, 71), far=True)
    blie.limb((28, 69), (40, 70), (51, 70))
    blie.torso((27, 66), (56, 67))
    blie.limb((57, 67), (76, 50), (87, 70), (93, 71))
    blie.head(17, 64)
    blie.move((56, 58), (56, 42))
    p["ex_bridge_a"] = blie

    bup = Picture("Glute bridge: hips up, shoulders, hips and knees in one line.")
    bup.floor(shadow=(54, 40))
    bup.limb((50, 52), (73, 46), (84, 70), (90, 71), far=True)
    bup.limb((28, 69), (40, 70), (51, 70))
    bup.torso((27, 66), (52, 52))
    bup.limb((53, 52), (76, 46), (87, 70), (93, 71))
    bup.head(17, 65)
    bup.stroke(path([(20, 58), (82, 34)]), SAFFRON, 2.2)
    p["ex_bridge_b"] = bup

    # --- Toe touch, from the side, facing right ---
    reach = Picture("Toe touch: standing straight, arms up.")
    reach.floor(shadow=(62, 16))
    reach.limb((59, 46), (60, 59), (59, 71), (66, 72), far=True)
    reach.limb((59, 25), (65, 15), (69, 5), far=True)
    reach.torso((60, 24), (60, 45))
    reach.limb((61, 45), (62, 58), (61, 71), (68, 72))
    reach.head(59, 13)
    reach.limb((62, 25), (69, 16), (74, 6))
    reach.move((80, 18), (88, 42))
    p["ex_toes_a"] = reach

    touch = Picture("Toe touch: bent forward from the hips, knees straight, hands at the toes.")
    touch.floor(shadow=(64, 20))
    touch.limb((55, 44), (57, 58), (57, 71), (64, 72), far=True)
    touch.limb((73, 53), (70, 62), (67, 70), far=True)
    touch.torso((57, 43), (74, 52))
    touch.limb((57, 44), (59, 58), (59, 71), (66, 72))
    touch.limb((75, 53), (73, 62), (70, 70))
    touch.head(84, 57)
    touch.move((100, 64), (100, 40))
    p["ex_toes_b"] = touch

    # --- Wall sit, from the side, the back to a wall on the left ---
    wall = Picture("Wall sit: the back against the wall, thighs level, knees at a right angle, held.")
    wall.line([(34, 6), (34, 73)], GREY, 3.2)
    wall.floor(x1=34, shadow=(56, 16))
    wall.limb((41, 48), (59, 48), (59, 71), (66, 72), far=True)
    wall.limb((40, 27), (49, 33), (57, 36), far=True)
    wall.torso((41, 26), (41, 47))
    wall.limb((42, 48), (62, 48), (62, 71), (69, 72))
    wall.limb((42, 27), (52, 32), (60, 34))
    wall.head(42, 15)
    wall.stroke(path([(56, 48), (56, 54), (62, 54)]), SAFFRON, 2.2)
    p["ex_wallsit_a"] = wall

    # --- Jumping rope, from the front ---
    def rope(up):
        lift = 7 if up else 0
        pic = Picture("Jumping rope: in the air, the rope under the feet." if up else "Jumping rope: on the toes, the rope over the head.")
        pic.floor(shadow=(60, 12 if up else 14))
        pic.limb((56, 46 - lift), (56, 59 - lift), (57, 71 - lift))
        pic.limb((64, 46 - lift), (64, 59 - lift), (63, 71 - lift))
        pic.torso((60, 24 - lift), (60, 45 - lift))
        pic.limb((53, 25 - lift), (46, 35 - lift), (41, 43 - lift))
        pic.limb((67, 25 - lift), (74, 35 - lift), (79, 43 - lift))
        pic.head(60, 13 - lift)
        if up:
            pic.stroke(f"M41,{43 - lift} C36,90 84,90 79,{43 - lift}", GREY, 2)
            pic.move((96, 62), (96, 46))
        else:
            pic.stroke("M41,43 C34,-14 86,-14 79,43", GREY, 2)
        return pic

    p["ex_rope_a"] = rope(False)
    p["ex_rope_b"] = rope(True)

    # --- One leg, from the front ---
    leg = Picture("One leg: standing on one foot, the other knee up, arms out, held.")
    leg.floor(shadow=(58, 10))
    leg.limb((57, 46), (57, 59), (58, 71))
    leg.limb((63, 46), (69, 53), (67, 63))
    leg.torso((60, 24), (60, 45))
    leg.limb((53, 25), (42, 27), (31, 29))
    leg.limb((67, 25), (78, 27), (89, 29))
    leg.head(60, 13)
    leg.stroke(path([(24, 38), (24, 20)]), SAFFRON, 2.2)
    leg.stroke(path([(96, 38), (96, 20)]), SAFFRON, 2.2)
    p["ex_oneleg_a"] = leg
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
    parts = [f'<rect width="{cols * w}" height="{rows * h}" fill="#F4F4F1"/>']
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
