#!/usr/bin/env python3
"""
Генератор флагов 64x64 для Kill Counter: rubezh.png, egida.png, neutral.png.
  pip install pillow
  python tools/gen_flags.py [папка_вывода] [--preview]
По умолчанию пишет в src/main/resources/assets/killcounter/textures/flags/
Имена файлов = KillTeam.key. Заменить флаг можно любым своим PNG 64x64 с теми же именами.

Раскладка (общая для всех флагов, иначе ломается анимация захвата):
  древко  x 0..3, высота 0..63   |   полотнище x 4..63, y 6..45
"""
import math, os, sys
from PIL import Image, ImageDraw, ImageChops, ImageFilter

S = 64
CL = (4, 6, 63, 45)  # полотнище: x0, y0, x1, y1 (включительно)

PAL = {
    "rubezh": dict(base="#FF5A36", light="#FF8A63", dark="#C23A1F", deep="#7A1F12", out="#2A0E0A",
                   accent="#FFD34E", accent_dark="#B8861A"),
    "egida":  dict(base="#3CC8FF", light="#8BE3FF", dark="#1F8DC4", deep="#0F4F7A", out="#06182A",
                   accent="#F2FBFF", accent_dark="#9CCFE6", gold="#FFD34E"),
    "neutral": dict(base="#9AA0AC", light="#C6CBD4", dark="#6F7684", deep="#4A505C", out="#1A1D24",
                    accent="#E8EBF0", accent_dark="#B0B6C2"),
}
POLE = ["#FFFFFF", "#D8DCE4", "#D8DCE4", "#8E95A3"]   # блик, тело, тело, тень
GOLD, GOLD_HI, GOLD_SH = "#FFD34E", "#FFF0A8", "#B8861A"


def mask_for(kind):
    m = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(m)
    d.rectangle(CL, fill=255)
    if kind == "rubezh":                       # ласточкин хвост на свободном краю
        d.polygon([(64, 14), (64, 37), (49, 25)], fill=0)
    return m


def shade(img, p):
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = CL
    d.rectangle(CL, fill=p["base"])
    wave = [0, 1, 1, 0]
    for y in range(y0, y1 + 1):                # складки ткани: волнистые вертикальные полосы
        off = wave[(y // 6) % 4]
        for x in range(x0, x1 + 1):
            ph = (x - x0 + off) % 20
            if ph < 2:
                img.putpixel((x, y), _rgb(p["light"]))
            elif 10 <= ph < 12:
                img.putpixel((x, y), _rgb(p["dark"]))
    d.rectangle((x0, y0, x1, y0 + 1), fill=p["light"])    # верхний блик
    d.rectangle((x0, y1 - 1, x1, y1), fill=p["dark"])     # нижняя тень


def _rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def star(d, cx, cy, ro, ri, fill):
    pts = []
    for i in range(10):
        a = -math.pi / 2 + i * math.pi / 5
        r = ro if i % 2 == 0 else ri
        pts.append((round(cx + r * math.cos(a)), round(cy + r * math.sin(a))))
    d.polygon(pts, fill=fill)


def emblem_rubezh(img, p, cx, cy):
    d = ImageDraw.Draw(img)
    for dx, dy, col in ((1, 1, p["out"]), (0, 0, p["accent"])):    # тень, затем золото
        star(d, cx + dx, cy - 9 + dy, 6, 2.6, col)
        for k in range(3):                                          # три рубежа-шеврона
            y = cy - 1 + k * 5 + dy
            d.line([(cx - 9 + dx, y + 5), (cx + dx, y), (cx + 9 + dx, y + 5)], fill=col, width=3)
    d.point((cx, cy - 11), fill="#FFF0A8")


def emblem_egida(img, p, cx, cy):
    d = ImageDraw.Draw(img)
    outer = [(cx - 9, cy - 11), (cx + 9, cy - 11), (cx + 9, cy + 1), (cx, cy + 12), (cx - 9, cy + 1)]
    d.polygon([(x + 1, y + 1) for x, y in outer], fill=p["out"])
    d.polygon(outer, fill=p["accent"], outline=p["out"])
    d.polygon([(cx - 7, cy - 9), (cx + 7, cy - 9), (cx + 7, cy), (cx, cy + 9), (cx - 7, cy)], fill=p["light"])
    d.polygon([(cx, cy - 9), (cx + 7, cy - 9), (cx + 7, cy), (cx, cy + 9)], fill=p["base"])
    d.ellipse((cx - 3, cy - 4, cx + 3, cy + 2), fill=p["gold"], outline=GOLD_SH)
    d.point((cx - 1, cy - 2), fill=GOLD_HI)


def emblem_neutral(img, p, cx, cy):
    d = ImageDraw.Draw(img)
    d.ellipse((cx - 7, cy - 7, cx + 7, cy + 7), outline=p["accent"], width=2)


def decorate(kind, img, p):
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = CL
    if kind == "rubezh":
        d.polygon([(4, 45), (22, 45), (64, 6), (46, 6)], fill=p["dark"])         # диагональная полоса
        d.line([(4, 45), (46, 6)], fill=p["accent"], width=1)
        d.line([(22, 45), (64, 6)], fill=p["accent"], width=1)
        for x in range(x0 + 2, x1 - 1, 8):                                        # кайма: золотые «шашки»
            d.rectangle((x, y0 + 2, x + 3, y0 + 3), fill=p["accent"])
            d.rectangle((x, y1 - 3, x + 3, y1 - 2), fill=p["accent"])
        emblem_rubezh(img, p, 34, 26)
    elif kind == "egida":
        d.rectangle((24, y0, 43, y1), fill=p["dark"])                             # вертикальная полоса
        d.line([(24, y0), (24, y1)], fill=p["accent"])
        d.line([(43, y0), (43, y1)], fill=p["accent"])
        d.rectangle((x0 + 3, y0 + 3, x1 - 3, y1 - 3), outline=p["accent"], width=2)   # белая кайма
        d.rectangle((x0 + 5, y0 + 5, x1 - 5, y1 - 5), outline=p["dark"], width=1)
        emblem_egida(img, p, 34, 26)
    else:
        d.rectangle((x0 + 3, y0 + 3, x1 - 3, y1 - 3), outline=p["accent"], width=1)
        emblem_neutral(img, p, 34, 26)


def pole(img):
    d = ImageDraw.Draw(img)
    for x, col in enumerate(POLE):
        d.line([(x, 4), (x, 63)], fill=col)
    d.line([(0, 4), (3, 4)], fill="#8E95A3")                                      # манжета под навершием
    for (x, y) in [(1, 0), (2, 0), (0, 1), (1, 1), (2, 1), (3, 1), (0, 2), (1, 2), (2, 2), (3, 2), (1, 3), (2, 3)]:
        img.putpixel((x, y), _rgb(GOLD))
    img.putpixel((1, 1), _rgb(GOLD_HI))
    for x in (0, 1, 2, 3):
        img.putpixel((x, 3), _rgb(GOLD_SH if x in (0, 3) else GOLD))
    d.rectangle((0, 61, 3, 63), fill="#4A505C")                                  # пятка древка


def build(kind):
    p = PAL[kind]
    cloth = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    shade(cloth, p)
    decorate(kind, cloth, p)
    mask = mask_for(kind)
    outline = ImageChops.subtract(mask, mask.filter(ImageFilter.MinFilter(3)))     # 1px контур
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    img.paste(cloth, (0, 0), mask)
    img.paste(Image.new("RGBA", (S, S), _rgb(p["out"])), (0, 0), outline)
    pole(img)
    return img


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    out = args[0] if args else "src/main/resources/assets/killcounter/textures/flags"
    os.makedirs(out, exist_ok=True)
    imgs = {}
    for kind in PAL:
        imgs[kind] = build(kind)
        imgs[kind].save(os.path.join(out, kind + ".png"))
        print("wrote", os.path.join(out, kind + ".png"))
    if "--preview" in sys.argv:                                                    # лист x6 на тёмном фоне
        sheet = Image.new("RGBA", (S * 6 * 3 + 40, S * 6 + 20), "#22262e")
        for i, k in enumerate(("rubezh", "egida", "neutral")):
            sheet.paste(imgs[k].resize((S * 6, S * 6), Image.NEAREST), (10 + i * (S * 6 + 10), 10), imgs[k].resize((S * 6, S * 6), Image.NEAREST))
        sheet.save(os.path.join(out, "_preview.png"))


if __name__ == "__main__":
    main()
