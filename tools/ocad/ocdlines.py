# Reads the line objects of chosen symbols from an OCAD (2018+) file and writes them as polylines in map image
# pixels: one line per object, "symbol x1 y1 x2 y2 ...". Bezier curves are flattened.
import struct, sys
path, out = sys.argv[1], sys.argv[2]
PX_PER_MM = 15 / 1.25            # 1 mm on paper is 15 m, the image is 1.25 m per pixel
X0, Y0 = 1232, 470               # where the image is cut from the page rendering (geo.py)
K_MM = 12.0                      # page pixels per paper mm at that rendering
d = open(path, 'rb').read()
blk, = struct.unpack_from('<I', d, 12)
lines = []
stats = {}
while blk:
    nxt, = struct.unpack_from('<I', d, blk)
    for k in range(256):
        o = blk + 4 + k * 40
        x0, y0, x1, y1, pos, ln, sym = struct.unpack_from('<iiiiiii', d, o)
        otp = d[o + 28]; status = d[o + 30]
        if pos <= 0 or status != 1: continue
        if not (800000 <= sym < 900000): continue
        osym, = struct.unpack_from('<i', d, pos)
        n, = struct.unpack_from('<I', d, pos + 44)
        stats.setdefault(sym, [0, 0, otp]); stats[sym][0] += 1; stats[sym][1] += n
        pts = []
        for i in range(n):
            x, y = struct.unpack_from('<ii', d, pos + 56 + 8 * i)
            pts.append(((x >> 8) / 100.0, (y >> 8) / 100.0, x & 0xff, y & 0xff))
        poly = []
        i = 0
        while i < len(pts):
            x, y, fx, fy = pts[i]
            if fx & 1 and i + 2 < len(pts) and poly:
                (ax, ay) = poly[-1]
                c1 = pts[i]; c2 = pts[i + 1]; p3 = pts[i + 2]
                for t in [s / 8 for s in range(1, 9)]:
                    u = 1 - t
                    bx = u**3 * ax + 3 * u * u * t * c1[0] + 3 * u * t * t * c2[0] + t**3 * p3[0]
                    by = u**3 * ay + 3 * u * u * t * c1[1] + 3 * u * t * t * c2[1] + t**3 * p3[1]
                    poly.append((bx, by))
                i += 3
                continue
            poly.append((x, y)); i += 1
        if len(poly) < 2: continue
        px = [((mx + 310.01) * K_MM - X0, (169.65 - my) * K_MM - Y0) for mx, my in poly]
        lines.append(str(sym) + ' ' + ' '.join(f'{a:.1f} {b:.1f}' for a, b in px))
    blk = nxt
open(out, 'w').write('\n'.join(lines) + '\n')
for s in sorted(stats): print(s, 'objekt', stats[s][0], 'punkter', stats[s][1], 'typ', stats[s][2])
