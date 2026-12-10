import sys
sys.path.insert(0, r'D:/Minimax工作区/time-receipt/tools')
from r4_png import read_png, get
path = sys.argv[1]
dark = len(sys.argv) > 2 and sys.argv[2] == 'dark'
target = (58, 55, 51) if dark else (216, 209, 194)
paper = (28, 27, 25) if dark else (250, 247, 240)
W, H, ch, px = read_png(path)
ys = []
for y in range(H):
    c = get(px, W, ch, 600, y)
    if all(abs(c[i] - target[i]) <= 2 for i in range(3)):
        ys.append(y)
runs = []
for y in ys:
    if runs and y == runs[-1][-1] + 1:
        runs[-1].append(y)
    else:
        runs.append([y])
print('handRule runs at x=600:', [(r[0], r[-1]) for r in runs])
if not runs:
    sys.exit(0)
y0 = runs[0][-1] + 6
h = 24
pts = []
for yy in range(y0, y0 + h):
    for xx in range(150, 950):
        c = get(px, W, ch, xx, yy)
        d = [abs(c[i] - paper[i]) for i in range(3)]
        if 6 <= min(d) and max(d) <= 20 and max(d) - min(d) <= 6:
            pts.append((xx, yy, d))
clusters = []
for xx, yy, d in pts:
    hit = None
    for cl in clusters:
        if any(abs(xx - a) <= 2 and abs(yy - b) <= 2 for a, b, _ in cl):
            hit = cl
            break
    if hit is None:
        clusters.append([(xx, yy, d)])
    else:
        hit.append((xx, yy, d))
print('strip y=%d..%d clusters=%d' % (y0, y0 + h, len(clusters)))
for cl in clusters[:16]:
    best = max(cl, key=lambda t: sum(t[2]))
    print('center(%d,%d) maxdRGB=%s npix=%d' % (best[0], best[1], best[2], len(cl)))