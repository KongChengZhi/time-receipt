#!/usr/bin/env python3
# r4_png.py -- stdlib-only PNG utilities for round-4 acceptance evidence.
# Subcommands: raw2png, crop, zoom, px, row, stats, diff
import sys, struct, zlib

def read_png(path):
    with open(path, 'rb') as f:
        data = f.read()
    assert data[:8] == b'\x89PNG\r\n\x1a\n', 'not a png'
    pos = 8; idat = b''; w = h = bitdepth = ctype = None
    while pos < len(data):
        ln = struct.unpack('>I', data[pos:pos+4])[0]
        typ = data[pos+4:pos+8]
        chunk = data[pos+8:pos+8+ln]
        if typ == b'IHDR':
            w, h, bitdepth, ctype, comp, filt, interlace = struct.unpack('>IIBBBBB', chunk)
            assert bitdepth == 8 and interlace == 0, 'unsupported png format'
            assert ctype in (2, 6), 'unsupported color type %d' % ctype
        elif typ == b'IDAT':
            idat += chunk
        elif typ == b'IEND':
            break
        pos += 12 + ln
    raw = zlib.decompress(idat)
    ch = 3 if ctype == 2 else 4
    stride = w * ch
    out = bytearray(h * stride)
    prev = bytearray(stride)
    p = 0
    for y in range(h):
        ft = raw[p]; p += 1
        line = bytearray(raw[p:p+stride]); p += stride
        if ft == 1:
            for i in range(ch, stride): line[i] = (line[i] + line[i-ch]) & 255
        elif ft == 2:
            for i in range(stride): line[i] = (line[i] + prev[i]) & 255
        elif ft == 3:
            for i in range(stride):
                a = line[i-ch] if i >= ch else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 255
        elif ft == 4:
            for i in range(stride):
                a = line[i-ch] if i >= ch else 0
                b = prev[i]
                c = prev[i-ch] if i >= ch else 0
                pp = a + b - c
                pa, pb, pc = abs(pp-a), abs(pp-b), abs(pp-c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 255
        out[y*stride:(y+1)*stride] = line
        prev = line
    return w, h, ch, out

def write_png(path, w, h, ch, px):
    ctype = 2 if ch == 3 else 6
    raw = b''.join(b'\x00' + bytes(px[y*w*ch:(y+1)*w*ch]) for y in range(h))
    def chunk(typ, payload):
        c = struct.pack('>I', len(payload)) + typ + payload
        return c + struct.pack('>I', zlib.crc32(typ + payload) & 0xffffffff)
    ihdr = struct.pack('>IIBBBBB', w, h, 8, ctype, 0, 0, 0)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + chunk(b'IDAT', zlib.compress(raw, 9) ) + chunk(b'IEND', b''))

def get(px, w, ch, x, y):
    i = (y*w + x)*ch
    return tuple(px[i:i+3])

def main():
    cmd = sys.argv[1]
    if cmd == 'raw2png':
        src, dst = sys.argv[2], sys.argv[3]
        with open(src, 'rb') as f: data = f.read()
        w, h, fmt = struct.unpack('<III', data[:12])
        body = data[16:]
        assert len(body) >= w*h*4, 'raw too short: %d < %d' % (len(body), w*h*4)
        px = bytearray(w*h*3)
        for i in range(w*h):
            px[i*3:i*3+3] = body[i*4:i*4+3]
        write_png(dst, w, h, 3, px)
        print('raw2png %dx%d fmt=%d -> %s' % (w, h, fmt, dst))
    elif cmd == 'crop':
        src, dst = sys.argv[2], sys.argv[3]
        x, y, cw, chh = map(int, sys.argv[4:8])
        w, h, ch, px = read_png(src)
        out = bytearray(cw*chh*ch)
        for yy in range(chh):
            s = ((y+yy)*w + x)*ch
            out[yy*cw*ch:(yy+1)*cw*ch] = px[s:s+cw*ch]
        write_png(dst, cw, chh, ch, out)
        print('crop %dx%d -> %s' % (cw, chh, dst))
    elif cmd == 'zoom':
        src, dst = sys.argv[2], sys.argv[3]
        f = int(sys.argv[4])
        w, h, ch, px = read_png(src)
        ow, oh = w*f, h*f
        out = bytearray(ow*oh*ch)
        for yy in range(oh):
            sy = yy//f
            for xx in range(ow):
                s = (sy*w + xx//f)*ch
                d = (yy*ow + xx)*ch
                out[d:d+ch] = px[s:s+ch]
        write_png(dst, ow, oh, ch, out)
        print('zoom x%d %dx%d -> %s' % (f, ow, oh, dst))
    elif cmd == 'px':
        src = sys.argv[2]
        w, h, ch, px = read_png(src)
        args = list(map(int, sys.argv[3:]))
        for i in range(0, len(args), 2):
            x, y = args[i], args[i+1]
            print('(%d,%d) = %s' % (x, y, get(px, w, ch, x, y)))
    elif cmd == 'row':
        src = sys.argv[2]
        y, x0, x1 = map(int, sys.argv[3:6])
        w, h, ch, px = read_png(src)
        runs = []
        last = None
        for x in range(x0, x1):
            c = get(px, w, ch, x, y)
            if c != last:
                runs.append((x, c))
                last = c
        for x, c in runs: print('x=%d %s' % (x, c))
    elif cmd == 'col':
        src = sys.argv[2]
        x, y0, y1 = map(int, sys.argv[3:6])
        w, h, ch, px = read_png(src)
        runs = []
        last = None
        for y in range(y0, y1):
            c = get(px, w, ch, x, y)
            if c != last:
                runs.append((y, c))
                last = c
        for y, c in runs: print('y=%d %s' % (y, c))
    elif cmd == 'stats':
        src = sys.argv[2]
        x, y, cw, chh = map(int, sys.argv[3:7])
        w, h, ch, px = read_png(src)
        rs = []; gs = []; bs = []
        for yy in range(y, y+chh):
            for xx in range(x, x+cw):
                r, g, b = get(px, w, ch, xx, yy)
                rs.append(r); gs.append(g); bs.append(b)
        n = len(rs)
        print('n=%d R[%d..%d] avg=%.2f G[%d..%d] avg=%.2f B[%d..%d] avg=%.2f' % (
            n, min(rs), max(rs), sum(rs)/n, min(gs), max(gs), sum(gs)/n, min(bs), max(bs), sum(bs)/n))
    else:
        print('unknown cmd'); sys.exit(2)

if __name__ == '__main__':
    main()
