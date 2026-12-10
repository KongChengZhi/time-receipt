import sys
sys.path.insert(0, r'D:/Minimax工作区/time-receipt/tools')
from r4_png import read_png, get

def lum(c):
    def f(v):
        v = v / 255.0
        return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4
    r, g, b = c
    return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b)

def ratio(a, b):
    la, lb = lum(a), lum(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)

path = sys.argv[1]
x, y, w, h = map(int, sys.argv[2:6])
pr, pg, pb = map(int, sys.argv[6:9])
mode = sys.argv[9] if len(sys.argv) > 9 else 'dots'
W, H, ch, px = read_png(path)
paper = (pr, pg, pb)
if mode == 'dots':
    found = []
    for yy in range(y, y + h):
        for xx in range(x, x + w):
            c = get(px, W, ch, xx, yy)
            d = [abs(c[i] - paper[i]) for i in range(3)]
            if 6 <= min(d) and max(d) <= 20 and max(d) - min(d) <= 6:
                found.append((xx, yy, c, d))
    print('dot candidates:', len(found))
    for xx, yy, c, d in found[:12]:
        print('(%d,%d) rgb=%s dRGB=%s' % (xx, yy, c, d))
elif mode == 'col':
    x0 = x
    last = None
    for yy in range(y, y + h):
        c = get(px, W, ch, x0, yy)
        if c != last:
            print('y=%d %s' % (yy, c))
            last = c
elif mode == 'contrast':
    # argv: path paperRGB handRuleRGB ruleRGB
    hr = tuple(map(int, sys.argv[10:13]))
    rl = tuple(map(int, sys.argv[13:16]))
    print('paper=%s handRule=%s rule=%s' % (paper, hr, rl))
    print('handRule:paper = %.3f' % ratio(hr, paper))
    print('rule:paper     = %.3f' % ratio(rl, paper))
