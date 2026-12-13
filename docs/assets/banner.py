"""Regenerates the README banner and badges (light and dark).

Palette and type follow https://eduarddragu.dev and the app. The banner shows Home's Tide mark the way
the app draws it (ui/components/Tide.kt). GitHub can't load web fonts, so each SVG carries the fonts
it uses, cut to plain ASCII and fetched from Google Fonts while it's written.
Run: python3 docs/assets/banner.py
"""
import base64
import math
import re
import string
import urllib.parse
import urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent
# Each embedded face has its own family name, so a weight or a style never falls back onto another.
FACES = {
    "serif": ("Cormorant Garamond", "ital,wght@0,500"),
    "serifItalic": ("Cormorant Garamond", "ital,wght@1,500"),
    "sans": ("DM Sans", "wght@400"),
    "sansBold": ("DM Sans", "wght@600"),
    "mono": ("Geist Mono", "wght@500"),
}
SERIF = "'e-serif', 'Cormorant Garamond', Georgia, serif"
SERIF_ITALIC = "'e-serifItalic', 'Cormorant Garamond', Georgia, serif"
SANS = "'e-sans', 'DM Sans', -apple-system, 'Segoe UI', Helvetica, Arial, sans-serif"
SANS_BOLD = "'e-sansBold', 'DM Sans', -apple-system, 'Segoe UI', Helvetica, Arial, sans-serif"
MONO = "'e-mono', 'Geist Mono', ui-monospace, SFMono-Regular, Menlo, Consolas, monospace"

_faces = {}


def font_style(*keys):
    """A <style> with the given faces as data URLs (woff2, ASCII only)."""
    rules = []
    for key in keys:
        if key not in _faces:
            family, axes = FACES[key]
            text = urllib.parse.quote("".join(ch for ch in string.printable if ch.isprintable()))
            url = f"https://fonts.googleapis.com/css2?family={family.replace(' ', '+')}:{axes}&text={text}"
            # A modern User-Agent, or Google serves TTF instead of woff2.
            ua = {"User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"}
            css = urllib.request.urlopen(urllib.request.Request(url, headers=ua)).read().decode()
            src = re.search(r"url\((https:[^)]+)\)", css).group(1)
            data = base64.b64encode(urllib.request.urlopen(urllib.request.Request(src, headers=ua)).read()).decode()
            _faces[key] = f"@font-face{{font-family:'e-{key}';src:url(data:font/woff2;base64,{data}) format('woff2');}}"
        rules.append(_faces[key])
    return "<style>" + "".join(rules) + "</style>"


def badges(name, t, items, file):
    """A row of badges in the app's labels: the key on the accent, the value on the card colour."""
    h, pad, char, gap, size = 22, 7, 7.0, 6, 10
    x, parts = 0, []
    for key, value in items:
        kw = len(key) * char + 2 * pad
        vw = len(value) * char + 2 * pad if value else 0
        w = kw + vw
        parts.append(f'<rect x="{x + 0.5}" y="0.5" width="{w - 1}" height="{h - 1}" rx="6" fill="{t["cell"]}" stroke="{t["border"]}"/>')
        parts.append(
            f'<path d="M{x + 6},0.5 H{x + kw} V{h - 0.5} H{x + 6} A5.5,5.5 0 0 1 {x + 0.5},{h - 6} V6 A5.5,5.5 0 0 1 {x + 6},0.5 Z" fill="{t["accent"]}"/>'
            if vw
            else f'<rect x="{x + 0.5}" y="0.5" width="{w - 1}" height="{h - 1}" rx="6" fill="{t["accent"]}"/>'
        )
        parts.append(f'<text x="{x + pad}" y="15" font-family="{MONO}" font-size="{size}" letter-spacing="1" fill="{t["bg"]}">{key}</text>')
        if vw:
            parts.append(f'<text x="{x + kw + pad}" y="15" font-family="{MONO}" font-size="{size}" letter-spacing="1" fill="{t["fg"]}">{value}</text>')
        x += w + gap
    width = x - gap
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="{width:.0f}" height="{h}" viewBox="0 0 {width:.0f} {h}" role="img" aria-label="{", ".join(" ".join(filter(None, i)) for i in items)}">{font_style("mono")}{"".join(parts)}</svg>\n'
    (OUT / f"{file}-{name}.svg").write_text(svg)


THEMES = {
    "light": dict(bg="#faf8f5", border="#e2dbd2", fg="#1a1714", muted="#5a4e42", cell="#ece5db", accent="#b04619"),
    "dark": dict(bg="#1a1714", border="#342c26", fg="#faf8f5", muted="#b3a597", cell="#2a2420", accent="#e8743f"),
}

W, H = 1280, 360


def tide(name, t, cx, cy, r, level=0.66):
    """Home's Tide mark: an outline coin filling from the bottom with swaying water and a rising rim."""
    clip_id = f"tide-clip-{name}"
    inner = r - 4
    top = cy + inner - 2 * inner * level
    amp = 6.5
    pts = []
    x0, x1 = cx - inner - 4, cx + inner + 4
    steps = 48
    for i in range(steps + 1):
        px = x0 + (x1 - x0) * i / steps
        py = top + amp * math.sin((i / steps) * 2 * math.pi * 1.4 + 0.6)
        pts.append(f"{px:.1f},{py:.1f}")
    wave_path = f"M{x0:.1f},{cy + inner + 8:.1f} L" + " L".join(pts) + f" L{x1:.1f},{cy + inner + 8:.1f} Z"

    # Arc rising symmetrically from 6 o'clock up both sides at the water's level.
    half_angle = math.pi * level
    # 90 deg is bottom in SVG coordinates (y downwards); go from 90 - 180*level to 90 + 180*level.
    a1 = math.radians(90 - 180 * level)
    a2 = math.radians(90 + 180 * level)
    sx, sy = cx + r * math.cos(a1), cy + r * math.sin(a1)
    ex, ey = cx + r * math.cos(a2), cy + r * math.sin(a2)
    large_arc = 1 if level > 0.5 else 0

    # Three stacked allocation/cashflow bars subtly echoing the dashboard underneath.
    bar_y = cy + r + 24
    parts = [
        f'<defs><clipPath id="{clip_id}"><circle cx="{cx}" cy="{cy}" r="{inner:.1f}"/></clipPath></defs>',
        f'<circle cx="{cx}" cy="{cy}" r="{r + 22}" fill="none" stroke="{t["accent"]}" stroke-opacity="0.16" stroke-width="2"/>',
        f'<path d="{wave_path}" fill="{t["accent"]}" fill-opacity="0.18" clip-path="url(#{clip_id})"/>',
        f'<circle cx="{cx}" cy="{cy}" r="{r - 1.5:.1f}" fill="none" stroke="{t["fg"]}" stroke-opacity="0.32" stroke-width="2.5"/>',
        f'<path d="M{sx:.1f},{sy:.1f} A{r},{r} 0 {large_arc} 1 {ex:.1f},{ey:.1f}" fill="none" stroke="{t["accent"]}" stroke-width="6" stroke-linecap="round"/>',
        f'<text x="{cx}" y="{cy + 6}" text-anchor="middle" font-family="{SANS_BOLD}" font-size="48" font-weight="600" letter-spacing="-1" fill="{t["fg"]}">70%</text>',
        f'<text x="{cx}" y="{cy + 30}" text-anchor="middle" font-family="{MONO}" font-size="12" letter-spacing="2.4" fill="{t["accent"]}">KEPT</text>',
        f'<rect x="{cx - 72}" y="{bar_y}" width="84" height="6" rx="3" fill="{t["accent"]}"/>',
        f'<rect x="{cx + 16}" y="{bar_y}" width="36" height="6" rx="3" fill="{t["fg"]}" fill-opacity="0.65"/>',
        f'<rect x="{cx + 56}" y="{bar_y}" width="16" height="6" rx="3" fill="{t["muted"]}" fill-opacity="0.45"/>',
    ]
    return "\n  ".join(parts)


def banner(name, t):
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-label="(Another) Ledger">
  {font_style("serif", "serifItalic", "sans", "sansBold", "mono")}
  <rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="18" fill="{t["bg"]}" stroke="{t["border"]}" stroke-width="2"/>
  <text x="72" y="92" font-family="{MONO}" font-size="15" letter-spacing="4" fill="{t["accent"]}">A PERSONAL LEDGER FOR ONE</text>
  <text x="68" y="150" font-family="{SERIF_ITALIC}" font-size="52" font-style="italic" font-weight="500" fill="{t["accent"]}">(Another)</text>
  <text x="66" y="232" font-family="{SERIF}" font-size="92" font-weight="500" letter-spacing="-2" fill="{t["fg"]}">Ledger</text>
  <text x="72" y="278" font-family="{SANS}" font-size="22" fill="{t["muted"]}">One screen for what's left this month.</text>
  <text x="72" y="308" font-family="{SANS}" font-size="22" fill="{t["muted"]}">Investments, pots and Trade Republic, on the phone.</text>
  {tide(name, t, 1030, 168, 102)}
</svg>
'''
    (OUT / f"banner-{name}.svg").write_text(svg)


BADGES = [("KOTLIN", "2.4"), ("UI", "JETPACK COMPOSE"), ("ANDROID", "14+"), ("ACCOUNTS", "NONE"), ("LICENSE", "GPL V3")]

for name, t in THEMES.items():
    banner(name, t)
    badges(name, t, BADGES, "badges")
    badges(name, t, [("BY", "EDUARDDRAGU.DEV")], "badge-by")
print("written:", ", ".join(sorted(p.name for p in OUT.glob("*.svg"))))
