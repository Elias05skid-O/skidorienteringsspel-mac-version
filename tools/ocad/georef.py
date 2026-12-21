import math
# Image: the PDF page rendered at K px per point, cut at (X0, Y0) to W x H pixels; 1.25 m per pixel.
MPP = 1.25
K = 15 * 25.4 / 72 / MPP           # px per PDF point (1 mm on paper = 15 m at 1:15000)
X0, Y0, W, H = 1232, 470, 4640, 2784
# PDF page = OCAD's map area with 0.5 mm margin: paper mm from page mm (OCAD y goes up).
def paper(px, py):
    mmx = (X0 + px) / K * 25.4 / 72
    mmy = (Y0 + py) / K * 25.4 / 72
    return mmx - 310.01, 169.65 - mmy
def utm(px, py):
    x, y = paper(px, py)
    return 583000 + x * 15, 6778000 + y * 15
def utm_to_latlon(E, N, zone=32):
    a = 6378137.0; f = 1 / 298.257222101; k0 = 0.9996
    e2 = f * (2 - f); n = f / (2 - f)
    A = a / (1 + n) * (1 + n**2 / 4 + n**4 / 64)
    b1 = n/2 - 2*n**2/3 + 37*n**3/96; b2 = n**2/48 + n**3/15; b3 = 17*n**3/480
    d1 = 2*n - 2*n**2/3 - 2*n**3; d2 = 7*n**2/3 - 8*n**3/5; d3 = 56*n**3/15
    xi = N / (k0 * A); eta = (E - 500000) / (k0 * A)
    xi_ = xi - sum(b * math.sin(2*j*xi) * math.cosh(2*j*eta) for j, b in ((1,b1),(2,b2),(3,b3)))
    eta_ = eta - sum(b * math.cos(2*j*xi) * math.sinh(2*j*eta) for j, b in ((1,b1),(2,b2),(3,b3)))
    chi = math.asin(math.sin(xi_) / math.cosh(eta_))
    lat = chi + sum(d * math.sin(2*j*chi) for j, d in ((1,d1),(2,d2),(3,d3)))
    lon0 = math.radians(zone * 6 - 183)
    lon = lon0 + math.atan(math.sinh(eta_) / math.cos(xi_))
    return math.degrees(lat), math.degrees(lon)
if __name__ == '__main__':
    E, N = utm(W / 2, H / 2)
    lat, lon = utm_to_latlon(E, N)
    # The image is grid-up: turned clockwise from true north by the meridian convergence.
    conv = math.degrees(math.atan(math.tan(math.radians(lon - 9)) * math.sin(math.radians(lat))))
    R = 6371000 * math.pi / 180
    half_h = H * MPP / 2 / R
    half_w = W * MPP / 2 / (R * math.cos(math.radians(lat)))
    print(f'center {lat:.6f} {lon:.6f} conv {conv:.3f} E {E:.1f} N {N:.1f}')
    # check: corners in lat/lon from true UTM vs from the box
    for (px, py) in ((0, 0), (W, H)):
        print('hörn', px, py, utm_to_latlon(*utm(px, py)))
    kml = f'''<?xml version="1.0" encoding="utf-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
  <Folder>
    <GroundOverlay>
      <name>Förberedelser Lillehammer VM</name>
      <Icon><href>files/map.png</href></Icon>
      <LatLonBox>
        <north>{lat + half_h:.10f}</north>
        <south>{lat - half_h:.10f}</south>
        <east>{lon + half_w:.10f}</east>
        <west>{lon - half_w:.10f}</west>
        <rotation>{-conv:.6f}</rotation>
      </LatLonBox>
    </GroundOverlay>
  </Folder>
</kml>
'''
    open('doc.kml', 'w').write(kml)
