from PIL import Image, ImageDraw, ImageFilter
import math, random

W = 1024
img = Image.new("RGB", (W, W), (7, 12, 14))
d = ImageDraw.Draw(img)

# 深潭底：中心偏青，四角更暗
for r in range(720, 0, -4):
    t = r / 720
    col = (int(7 + 18*(1-t)), int(12 + 30*(1-t)), int(14 + 30*(1-t)))
    d.ellipse((W/2-r, W/2-r, W/2+r, W/2+r), fill=col)

glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
gd.ellipse((W/2-430, W/2-430, W/2+430, W/2+430), fill=(79, 209, 193, 45))
glow = glow.filter(ImageFilter.GaussianBlur(90))
img = Image.alpha_composite(img.convert("RGBA"), glow).convert("RGB")
d = ImageDraw.Draw(img)

# 星点
random.seed(42)
for _ in range(90):
    x, y = random.randint(70, W-70), random.randint(70, W-70)
    r = random.choice([1, 1, 2])
    a = random.randint(30, 110)
    d.ellipse((x-r, y-r, x+r, y+r), fill=(170, 220, 208, a))

# 月轮：右上，半透
moon = Image.new("RGBA", (W, W), (0, 0, 0, 0))
md = ImageDraw.Draw(moon)
md.ellipse((655, 130, 955, 430), fill=(242, 233, 216, 42))
moon = moon.filter(ImageFilter.GaussianBlur(4))
img = Image.alpha_composite(img.convert("RGBA"), moon).convert("RGB")
d = ImageDraw.Draw(img)
d.arc((655, 130, 955, 430), 200, 340, fill=(242, 233, 216, 150), width=4)

# 六爻：上三阴、下三阳，从铜钱后方露出
gold_dark = (138, 106, 31)
for y in (236, 306, 376):
    d.rounded_rectangle((202, y, 440, y+24), radius=12, fill=gold_dark)
    d.rounded_rectangle((584, y, 822, y+24), radius=12, fill=gold_dark)
for y in (648, 718, 788):
    d.rounded_rectangle((202, y, 822, y+24), radius=12, fill=gold_dark)

# 铜钱阴影
shadow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
sd = ImageDraw.Draw(shadow)
sd.ellipse((262, 300, 762, 800), fill=(0, 0, 0, 150))
shadow = shadow.filter(ImageFilter.GaussianBlur(34))
img = Image.alpha_composite(img.convert("RGBA"), shadow).convert("RGB")
d = ImageDraw.Draw(img)

# 外缘 / 币面
d.ellipse((250, 280, 774, 804), fill=(110, 82, 16))
d.ellipse((272, 302, 752, 782), fill=(201, 162, 39))

# 高光
hi = Image.new("RGBA", (W, W), (0, 0, 0, 0))
hd = ImageDraw.Draw(hi)
hd.ellipse((320, 340, 640, 660), fill=(240, 220, 166, 55))
hi = hi.filter(ImageFilter.GaussianBlur(28))
img = Image.alpha_composite(img.convert("RGBA"), hi).convert("RGB")
d = ImageDraw.Draw(img)

# 内圈
d.ellipse((330, 360, 694, 724), outline=(138, 106, 31), width=5)

# 方孔
d.rectangle((450, 480, 574, 604), fill=(7, 12, 14))
d.rectangle((450, 480, 574, 604), outline=(240, 220, 166), width=4)

# 青玉描边 + 圆角裁切
d.arc((238, 268, 786, 816), 200, 340, fill=(79, 209, 193, 110), width=3)
mask = Image.new("L", (W, W), 0)
md = ImageDraw.Draw(mask)
md.rounded_rectangle((0, 0, W, W), radius=224, fill=255)
out = Image.new("RGBA", (W, W), (0, 0, 0, 0))
out.paste(img, (0, 0), mask)
out.save("docs/design/icon-refined.png")
print("saved icon")
