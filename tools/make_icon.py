#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""万维局浏览器图标生成：蓝渐变圆角方 + 地球经纬 + 放大镜 + 「万」字。
用法：python3 tools/make_icon.py   产出 app/res/mipmap-* 与 adaptive icon。
"""
from PIL import Image, ImageDraw, ImageFont
import os, glob

c = glob.glob('/usr/share/fonts/truetype/wqy/*.ttc') + glob.glob('/usr/share/fonts/**/*.ttc', recursive=True)
FONT = None
for x in c:
    try:
        ImageFont.truetype(x, 20)
        FONT = x
        break
    except Exception:
        pass


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


TOP, BOT = (16, 26, 64), (60, 116, 255)


def draw(N, fg=False):
    S = 4 * N
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    if not fg:
        grad = Image.new('RGBA', (S, S))
        gd = ImageDraw.Draw(grad)
        for y in range(S):
            gd.line([(0, y), (S, y)], fill=lerp(TOP, BOT, y / S) + (255,))
        mask = Image.new('L', (S, S), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
        im.paste(grad, (0, 0), mask)
        d = ImageDraw.Draw(im)
    cx = cy = S * 0.5
    r = S * (0.30 if fg else 0.335)
    W = max(3, int(S * 0.018))
    col = (255, 255, 255, 255) if fg else (255, 255, 255, 242)
    soft = (255, 255, 255, 150)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=col, width=W)
    d.ellipse([cx - r * 0.52, cy - r, cx + r * 0.52, cy + r], outline=soft, width=max(2, W - 2))
    d.ellipse([cx - r, cy - r * 0.46, cx + r, cy + r * 0.46], outline=soft, width=max(2, W - 2))
    d.line([(cx - r, cy), (cx + r, cy)], fill=soft, width=max(2, W - 2))
    mx, my = cx + r * 0.66, cy + r * 0.66
    mr = r * 0.40
    d.ellipse([mx - mr, my - mr, mx + mr, my + mr],
              fill=(20, 34, 84, 235) if not fg else (0, 0, 0, 0), outline=col, width=W)
    d.line([(mx + mr * 0.72, my + mr * 0.72), (mx + mr * 1.55, my + mr * 1.55)],
           fill=col, width=int(W * 1.5))
    if not fg and FONT:
        f = ImageFont.truetype(FONT, int(S * 0.31))
        t = '万'
        bb = d.textbbox((0, 0), t, font=f)
        tw, th = bb[2] - bb[0], bb[3] - bb[1]
        d.text((cx - tw / 2 - bb[0], cy - th / 2 - bb[1]), t, font=f, fill=(255, 255, 255, 238))
    return im.resize((N, N), Image.LANCZOS)


ADAPTIVE = ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@color/ic_launcher_bg"/>\n'
            '    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>\n'
            '</adaptive-icon>\n')

for dpi, n in {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}.items():
    d = 'app/res/mipmap-' + dpi
    os.makedirs(d, exist_ok=True)
    draw(n, False).save(d + '/ic_launcher.png')
    draw(n, False).save(d + '/ic_launcher_round.png')
    draw(int(n * 2.25), True).save(d + '/ic_launcher_foreground.png')

os.makedirs('app/res/mipmap-anydpi-v26', exist_ok=True)
for n in ('ic_launcher.xml', 'ic_launcher_round.xml'):
    open('app/res/mipmap-anydpi-v26/' + n, 'w', encoding='utf-8').write(ADAPTIVE)

os.makedirs('app/res/values', exist_ok=True)
open('app/res/values/colors.xml', 'w', encoding='utf-8').write(
    '<?xml version="1.0" encoding="utf-8"?>\n'
    '<resources><color name="ic_launcher_bg">#2F5AE0</color></resources>\n')

print('图标已生成（字体:', FONT or '未找到→纯几何', ')')
