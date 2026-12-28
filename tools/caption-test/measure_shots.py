"""Measures caption screenshots (1600x720) against numbers taken from the reference screenshot.

The reference picture itself is not in the repository; `python3 measure_shots.py --print picture.jpg`
shows how REFERENCE was read from it.
"""
import sys
from PIL import Image, ImageFilter

# line: (search rows, nominal width of the sentence in pixels)
LINES = [((590, 639), 406), ((639, 688), 558)]
# Read from the reference ("Right here, right now, / I'm going to surpass my limits.") with measure() below.
REFERENCE = {
    "line 1 left": 599, "line 1 right": 1006, "line 1 top": 597, "line 1 baseline": 626,
    "line 2 left": 526, "line 2 right": 1072, "line 2 top": 645, "line 2 baseline": 674,
}
TOLERANCE = 3  # pixels


def measure(path):
    grey = Image.open(path).convert("L")
    dark = grey.filter(ImageFilter.MinFilter(11)).load()
    px = grey.load()
    out = {}
    for n, ((top, bottom), width) in enumerate(LINES, 1):
        ink = [(x, y) for y in range(top, bottom) for x in range(800 - width // 2 - 6, 800 + width // 2 + 7)
               if px[x, y] > 190 and dark[x, y] < 30]
        if not ink:
            return {"no caption found": 1}
        rows = {}
        for _, y in ink:
            rows[y] = rows.get(y, 0) + 1
        out[f"line {n} left"] = min(x for x, _ in ink)
        out[f"line {n} right"] = max(x for x, _ in ink)
        out[f"line {n} top"] = min(rows)
        out[f"line {n} baseline"] = max(y for y, count in rows.items() if count > max(rows.values()) * 0.35)
    return out


def letters(path):
    """Left and right edge of each separate piece of white on each line, to see which letters moved."""
    grey = Image.open(path).convert("L")
    dark = grey.filter(ImageFilter.MinFilter(11)).load()
    px = grey.load()
    for n, ((top, bottom), width) in enumerate(LINES, 1):
        cols = [x for x in range(800 - width // 2 - 8, 800 + width // 2 + 9)
                if sum(px[x, y] > 190 and dark[x, y] < 30 for y in range(top, bottom)) > 1]
        runs = []
        for x in cols:
            if runs and x == runs[-1][1] + 1:
                runs[-1][1] = x
            else:
                runs.append([x, x])
        print(f"line {n} pieces:", " ".join(f"{a}-{b}" for a, b in runs))


if __name__ == "__main__":
    if sys.argv[1] == "--print":
        print(measure(sys.argv[2]))
        letters(sys.argv[2])
        sys.exit()
    letters(f"{sys.argv[1]}/captions/asta.png")
    got = measure(f"{sys.argv[1]}/captions/asta.png")
    worst = 0
    print(f"{'measure':18}{'reference':>10}{'emulator':>10}{'off by':>8}")
    for key, want in REFERENCE.items():
        have = got.get(key, -999)
        worst = max(worst, abs(have - want))
        print(f"{key:18}{want:>10}{have:>10}{have - want:>8}")
    print("largest difference:", worst, "px")
    sys.exit(0 if worst <= TOLERANCE else 1)
