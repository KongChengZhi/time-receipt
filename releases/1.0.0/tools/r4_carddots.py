import sys
sys.path.insert(0, r'D:/Minimax工作区/time-receipt/tools')
from r4_png import read_png, get
path = sys.argv[1]
dark = len(sys.argv) > 2 and sys.argv[2] == 'dark'
paper = (28, 27, 25) if dark else (250, 247, 240)
y0, y1 = int(sys.argv[3]), int(sys.argv[4])
W, H, ch, px = read_png(path)
pts = []
for yy in range(y0, y1):
    for xx in range(80, 1000):
        c = get(px, W, ch, xx, yy)
        d = [abs(c[i] - paper[i]) for i in range(3)]
        if not (6 <= min(d) and max(d) <= 16):
            continue
        if dark:
            ok = d[2] >= d[0] * 0.85 - 1 and d[2] <= d[0] * 1.05 + 1
        else:
            ok = d[2] <= d[0] * 1.15 + 1 and d[2] >= d[0] * 0.85 - 1
        if ok:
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
small = [cl for cl in clusters if len(cl) <= 8]
print('clusters total=%d small=%d' % (len(clusters), len(small)))
vals = []
for cl in small:
    best = max(cl, key=lambda t: sum(t[2]))
    vals.append(best[2])
    print('center(%d,%d) maxdRGB=%s npix=%d' % (best[0], best[1], best[2], len(cl)))
if vals:
    for i in range(3):
        chv = [v[i] for v in vals]
        print('channel%d min=%d max=%d' % (i, min(chv), max(chv)))