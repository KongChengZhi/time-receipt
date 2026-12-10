import sys
sys.path.insert(0, r'D:/Minimax工作区/time-receipt/tools')
from r4_png import read_png, get
path = sys.argv[1]
x, y, w, h = map(int, sys.argv[2:6])
paper = tuple(map(int, sys.argv[6:9]))
W, H, ch, px = read_png(path)
pts = []
for yy in range(y, y + h):
    for xx in range(x, x + w):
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
print('clusters:', len(clusters))
for cl in clusters[:14]:
    best = max(cl, key=lambda t: sum(t[2]))
    print('center(%d,%d) maxdRGB=%s npix=%d' % (best[0], best[1], best[2], len(cl)))