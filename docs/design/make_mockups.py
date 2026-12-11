from PIL import Image, ImageDraw, ImageFilter, ImageFont
import math, random

W, H = 1080, 2340
SERIF = r"C:\Windows\Fonts\NotoSerifSC-VF.ttf"
SANS = r"C:\Windows\Fonts\NotoSansSC-VF.ttf"
INK = (7, 12, 14)
MOON = (242, 233, 216)
MIST = (155, 176, 171)
GOLD = (214, 179, 106)
GOLD_LIGHT = (235, 211, 158)
GOLD_DIM = (138, 106, 31)
JADE = (79, 209, 193)
JADE_DIM = (41, 110, 103)
CINNABAR = (198, 83, 70)
CINNABAR_DARK = (122, 44, 39)


def font(path, size):
    return ImageFont.truetype(path, size)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def night_background(accent="jade"):
    img = Image.new("RGB", (W, H), INK)
    d = ImageDraw.Draw(img)
    stops = [(0.0, (4, 8, 11)), (0.38, (8, 17, 19)), (0.72, (12, 26, 29)), (1.0, (5, 10, 12))]
    for y in range(H):
        t = y / H
        for i in range(len(stops) - 1):
            if stops[i][0] <= t <= stops[i + 1][0]:
                k = (t - stops[i][0]) / (stops[i + 1][0] - stops[i][0])
                c = lerp(stops[i][1], stops[i + 1][1], k)
                d.line([(0, y), (W, y)], fill=c)
                break

    # 月光/灵光
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    color = (64, 180, 160, 62) if accent == "jade" else (214, 179, 106, 54)
    gd.ellipse((W/2 - 620, 380, W/2 + 620, 1620), fill=color)
    glow = glow.filter(ImageFilter.GaussianBlur(180))
    img = Image.alpha_composite(img.convert("RGBA"), glow).convert("RGB")

    # 星点
    random.seed(20261211)
    d = ImageDraw.Draw(img)
    for _ in range(110):
        x = random.randint(30, W - 30)
        y = random.randint(60, 1650)
        r = random.choice([1, 1, 1, 2])
        a = random.randint(20, 85)
        col = (170, 220, 208, a) if random.random() < 0.65 else (232, 204, 142, a)
        d.ellipse((x - r, y - r, x + r, y + r), fill=col)
    return img


def text(d, xy, s, f, fill, anchor="mm"):
    d.text(xy, s, font=f, fill=fill, anchor=anchor)


def outlined_round(d, box, radius, fill, outline, width=2):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def draw_coin(img, cx, cy, r, alpha=255, face=(201, 162, 39), dark=(110, 82, 16), hole=True):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    # 外发光
    for k in range(5, 0, -1):
        d.ellipse((cx-r-k*10, cy-r-k*10, cx+r+k*10, cy+r+k*10), fill=(79, 209, 193, max(0, 8-k)))
    d.ellipse((cx-r, cy-r, cx+r, cy+r), fill=(*dark, alpha))
    d.ellipse((cx-r*0.93, cy-r*0.93, cx+r*0.93, cy+r*0.93), fill=(*face, alpha))
    d.ellipse((cx-r*0.80, cy-r*0.80, cx+r*0.80, cy+r*0.80), outline=(*GOLD_LIGHT, min(alpha, 150)), width=max(2, int(r*0.035)))
    if hole:
        h = r*0.36
        d.rectangle((cx-h, cy-h, cx+h, cy+h), fill=(*INK, alpha))
        d.rectangle((cx-h, cy-h, cx+h, cy+h), outline=(*GOLD_LIGHT, min(alpha, 180)), width=max(2, int(r*0.03)))
    return Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB")


def draw_yao(d, cx, cy, width, height, yin, color, gap=None, glow=False):
    gap = gap if gap is not None else width * 0.18
    if yin:
        seg = (width - gap) / 2
        d.rounded_rectangle((cx - width/2, cy - height/2, cx - width/2 + seg, cy + height/2), radius=int(height/2), fill=color)
        d.rounded_rectangle((cx + width/2 - seg, cy - height/2, cx + width/2, cy + height/2), radius=int(height/2), fill=color)
    else:
        d.rounded_rectangle((cx - width/2, cy - height/2, cx + width/2, cy + height/2), radius=int(height/2), fill=color)


def draw_orb(img, center, progress_lines=0, recording=False):
    cx, cy = center
    overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)

    # 光晕
    for k in range(4):
        rr = 430 - k*28
        d.ellipse((cx-rr, cy-rr, cx+rr, cy+rr), outline=(79, 209, 193, 18 + k*10), width=2)

    # 外环与刻度（六爻位）
    for rr, col, wdt in [(400, (214, 179, 106, 70), 2), (360, (214, 179, 106, 40), 1), (300, (79, 209, 193, 35), 1)]:
        d.ellipse((cx-rr, cy-rr, cx+rr, cy+rr), outline=col, width=wdt)
    for i in range(6):
        ang = math.radians(-90 + i*60)
        x1, y1 = cx + math.cos(ang)*372, cy + math.sin(ang)*372
        x2, y2 = cx + math.cos(ang)*398, cy + math.sin(ang)*398
        active = i < progress_lines
        d.line([(x1, y1), (x2, y2)], fill=(235, 211, 158, 210 if active else 55), width=5 if active else 2)

    # 星轨 / 连线
    pts = []
    random.seed(7)
    for i in range(14):
        ang = math.radians(-90 + i*360/14 + 8)
        rr = 250 + random.randint(-40, 85)
        pts.append((cx + math.cos(ang)*rr, cy + math.sin(ang)*rr))
    for i in range(len(pts)-1):
        if i % 3 != 1:
            d.line([pts[i], pts[i+1]], fill=(79, 209, 193, 48), width=1)
    for p in pts:
        d.ellipse((p[0]-3, p[1]-3, p[0]+3, p[1]+3), fill=(168, 230, 218, 140))

    # 中央六爻水印
    for i in range(6):
        y = cy - 120 + i*48
        yin = i < 3
        draw_yao(d, cx, y, 190, 6, yin, (214, 179, 106, 24))

    # 铜钱三枚：静候时呈三角悬浮
    coins = [(-90, 190, 108), (30, 195, 100), (150, 195, 100)]
    for idx, (deg, rad, rr) in enumerate(coins):
        if recording and idx == 1:
            continue
        ang = math.radians(deg + (12 if recording else 0))
        x = cx + math.cos(ang)*rad
        y = cy + math.sin(ang)*rad
        if recording:
            # 运动残影
            for k in range(3, 0, -1):
                sx = x + math.cos(ang + k*0.18)*k*18
                sy = y + math.sin(ang + k*0.18)*k*18
                overlay = Image.alpha_composite(overlay, Image.new("RGBA", (W, H), (0, 0, 0, 0)))
                tmp = Image.new("RGBA", (W, H), (0, 0, 0, 0))
                td = ImageDraw.Draw(tmp)
                td.ellipse((sx-rr, sy-rr, sx+rr, sy+rr), fill=(201, 162, 39, 18))
                overlay = Image.alpha_composite(overlay, tmp)
                d = ImageDraw.Draw(overlay)
        # 用临时合成画币
        base = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
        base = draw_coin(base, int(x), int(y), rr, alpha=250)
        img = base
        overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        d = ImageDraw.Draw(overlay)

    # 粒子
    random.seed(11)
    for _ in range(55):
        ang = random.random()*math.tau
        rr = random.randint(120, 410)
        x = cx + math.cos(ang)*rr
        y = cy + math.sin(ang)*rr
        a = random.randint(25, 110)
        d.ellipse((x-2, y-2, x+2, y+2), fill=(235, 211, 158, a))

    return Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")


def seal_button(img, y, label, enabled=True, pulse=False):
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    box = (90, y, W-90, y+172)
    if pulse:
        for k in range(3):
            d.rounded_rectangle((box[0]-k*12, box[1]-k*12, box[2]+k*12, box[3]+k*12), radius=96, outline=(198, 83, 70, 18+k*10), width=2)
    # 印章底
    d.rounded_rectangle(box, radius=86, fill=(*CINNABAR_DARK, 235 if enabled else 120))
    d.rounded_rectangle((box[0]+3, box[1]+3, box[2]-3, box[3]-3), radius=83, fill=(*CINNABAR, 240 if enabled else 100))
    d.rounded_rectangle((box[0]+10, box[1]+10, box[2]-10, box[3]-10), radius=76, outline=(*GOLD_LIGHT, 120 if enabled else 50), width=2)
    # 顶部高光
    d.arc((box[0]+22, box[1]-40, box[2]-22, box[1]+90), 200, 340, fill=(255, 236, 200, 45), width=3)
    f = font(SERIF, 50)
    text(d, (W/2, y+86), label, f, (*MOON, 245 if enabled else 110))
    return Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB")


def top_bar(img, status="静"):
    d = ImageDraw.Draw(img)
    text(d, (72, 112), "六爻", font(SERIF, 58), MOON, "lm")
    d.line([(72, 165), (300, 165)], fill=(*GOLD, 80), width=1)
    text(d, (72, 205), "月 下 问 爻", font(SANS, 22), MIST, "lm")
    # 状态胶囊
    outlined_round(d, (830, 92, 1006, 148), 28, (10, 21, 23), (*GOLD, 60), 1)
    d.ellipse((858, 113, 870, 125), fill=(*JADE, 220))
    text(d, (892, 120), status, font(SANS, 22), MIST, "lm")
    return img


def progress(img, filled, active_index=None):
    d = ImageDraw.Draw(img)
    cx = W/2
    top = 1465
    text(d, (cx, top-40), f"第 {min(filled+1, 6)} 爻 / 6", font(SANS, 22), (*GOLD, 190))
    for i in range(6):
        y = top + i*34
        on = i < filled
        active = i == active_index
        col = (*GOLD_LIGHT, 230) if on else (*GOLD, 40 if not active else 90)
        draw_yao(d, cx, y, 250, 11, i % 2 == 0, col)
    return img


def main_home():
    img = night_background("jade")
    top_bar(img, "静")
    img = draw_orb(img, (W/2, 935), progress_lines=0, recording=False)
    img = progress(img, 0)
    d = ImageDraw.Draw(img)
    text(d, (W/2, 1770), "凝神，静候一卦", font(SERIF, 50), MOON)
    text(d, (W/2, 1832), "轻摇手机，听铜钱落定", font(SANS, 25), MIST)
    img = seal_button(img, 2040, "开 始 摇 卦", True)
    d = ImageDraw.Draw(img)
    text(d, (W/2, 2260), "六爻 · 月下问爻", font(SANS, 18), (150, 168, 162, 170))
    img.save("docs/design/01-home-idle.png")


def main_recording():
    img = night_background("jade")
    top_bar(img, "听")
    img = draw_orb(img, (W/2, 935), progress_lines=2, recording=True)
    img = progress(img, 2, active_index=2)
    d = ImageDraw.Draw(img)
    text(d, (W/2, 1725), "正在听卦", font(SERIF, 52), GOLD_LIGHT)
    text(d, (W/2, 1788), "松手前，保持摇动", font(SANS, 25), MIST)
    text(d, (W/2, 1848), "03.2 s", font(SANS, 30), (*JADE, 230))
    img = seal_button(img, 2040, "凝 神 勿 动", False, pulse=True)
    d = ImageDraw.Draw(img)
    text(d, (W/2, 2260), "勿触屏幕 · 让它自己停下", font(SANS, 18), (150, 168, 162, 170))
    img.save("docs/design/02-recording.png")


def result_card():
    img = night_background("gold")
    # 压暗
    dim = Image.new("RGBA", (W, H), (4, 8, 10, 150))
    img = Image.alpha_composite(img.convert("RGBA"), dim).convert("RGB")
    d = ImageDraw.Draw(img)
    # 卡片阴影
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle((58, 292, W-58, 1930), radius=54, fill=(0, 0, 0, 180))
    shadow = shadow.filter(ImageFilter.GaussianBlur(35))
    img = Image.alpha_composite(img.convert("RGBA"), shadow).convert("RGB")
    d = ImageDraw.Draw(img)
    outlined_round(d, (70, 280, W-70, 1920), 48, (10, 20, 21), (*GOLD, 70), 2)
    # 顶部细线
    d.line([(120, 360), (W-120, 360)], fill=(*GOLD, 70), width=1)
    text(d, (W/2, 450), "卦 成", font(SERIF, 76), GOLD_LIGHT)
    text(d, (W/2, 525), "六爻已定 · 心有所问", font(SANS, 24), MIST)
    # 六爻
    lines = [(False, "上九"), (True, "六五"), (False, "九四"), (False, "九三"), (True, "六二"), (False, "初九")]
    top = 690
    for i, (yin, label) in enumerate(lines):
        y = top + i*92
        draw_yao(d, W/2, y, 300, 18, yin, (*GOLD_LIGHT, 235))
        text(d, (W/2 - 230, y), label, font(SERIF, 24), (*MIST, 210), "rm")
    text(d, (W/2, 1280), "本 卦", font(SERIF, 30), (*GOLD, 190))
    text(d, (W/2, 1345), "静观其变，不必急于求解", font(SANS, 23), (170, 185, 178, 210))
    # 小铜钱
    img2 = draw_coin(img, W/2, 1485, 58, alpha=220)
    img = img2
    d = ImageDraw.Draw(img)
    # 主按钮
    box = (150, 1620, W-150, 1762)
    d.rounded_rectangle(box, radius=71, fill=(*CINNABAR_DARK, 235))
    d.rounded_rectangle((box[0]+3, box[1]+3, box[2]-3, box[3]-3), radius=68, fill=(*CINNABAR, 240))
    d.rounded_rectangle((box[0]+10, box[1]+10, box[2]-10, box[3]-10), radius=61, outline=(*GOLD_LIGHT, 110), width=2)
    text(d, (W/2, 1691), "再 问 一 卦", font(SERIF, 42), MOON)
    text(d, (W/2, 1845), "重开会清空当前六爻", font(SANS, 18), (160, 175, 168, 160))
    img.save("docs/design/03-result.png")


def style_board():
    img = night_background("gold")
    d = ImageDraw.Draw(img)
    text(d, (72, 110), "月下问爻", font(SERIF, 72), MOON, "lm")
    text(d, (72, 180), "六爻 · 视觉方向 / v0.1", font(SANS, 24), MIST, "lm")
    # 图标展示
    icon = Image.new("RGB", (560, 560), (8, 17, 19))
    idd = ImageDraw.Draw(icon)
    idd.rounded_rectangle((0, 0, 560, 560), radius=128, fill=(8, 17, 19))
    idd.ellipse((70, 70, 490, 490), outline=(79, 209, 193, 50), width=2)
    icon = draw_coin(icon, 280, 300, 160, alpha=255)
    idd = ImageDraw.Draw(icon)
    for i in range(6):
        y = 165 + i*44
        yin = i < 3
        draw_yao(idd, 280, y, 220, 8, yin, (*GOLD_DIM, 170))
    text(idd, (280, 500), "六 爻", font(SERIF, 30), (*GOLD_LIGHT, 210))
    img.paste(icon, (72, 280))
    # 调色板
    swatches = [("#070B0E", "墨夜"), ("#0C1A1D", "深潭"), ("#2E6E67", "青玉"), ("#4FD1C1", "灵光"), ("#D6B36A", "古金"), ("#C65346", "朱砂"), ("#F2E9D8", "月光")]
    x = 700
    for i, (hexv, name) in enumerate(swatches):
        y = 300 + i*92
        rgb = tuple(int(hexv[j:j+2], 16) for j in (1, 3, 5))
        d.rounded_rectangle((x, y, x+80, y+80), radius=20, fill=rgb, outline=(*MOON, 30), width=1)
        text(d, (x+104, y+24), name, font(SANS, 24), MOON, "lm")
        text(d, (x+104, y+58), hexv, font(SANS, 18), MIST, "lm")
    # 字体与关键词
    text(d, (72, 980), "字 体", font(SERIF, 34), GOLD_LIGHT, "lm")
    text(d, (72, 1045), "思源宋体 · 标题 / 卦象", font(SERIF, 36), MOON, "lm")
    text(d, (72, 1110), "思源黑体 · 状态 / 按钮", font(SANS, 28), MIST, "lm")
    text(d, (72, 1240), "关 键 词", font(SERIF, 34), GOLD_LIGHT, "lm")
    text(d, (72, 1310), "静 · 灵 · 古 · 轻", font(SERIF, 50), MOON, "lm")
    text(d, (72, 1410), "夜观星象 / 铜钱落定 / 月光与灵光", font(SANS, 24), MIST, "lm")
    img.crop((0, 0, W, 1500)).save("docs/design/04-style-board.png")


if __name__ == "__main__":
    main_home()
    main_recording()
    result_card()
    style_board()
    print("mockups written")
