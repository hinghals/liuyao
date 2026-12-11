from PIL import Image, ImageDraw, ImageFilter

S = 9.4815  # 108 -> 1024
W = 1024

def pt(x, y):
    return (int(x * S), int(y * S))

def box(x0, y0, x1, y1):
    return (int(x0 * S), int(y0 * S), int(x1 * S), int(y1 * S))

img = Image.new("RGBA", (W, W), (18, 13, 7, 255))
d = ImageDraw.Draw(img)

# 深墨底：中心略暖，外圈更深
for r in range(52, 0, -1):
    t = r / 52.0
    col = (int(18 + 22 * (1 - t)), int(13 + 14 * (1 - t)), int(7 + 9 * (1 - t)), 255)
    d.ellipse((W/2 - r*S, W/2 - r*S, W/2 + r*S, W/2 + r*S), fill=col)

# 六爻：上三阴（断），下三阳（连）
gold_dark = (138, 106, 31, 255)
for y in (22.0, 29.0, 36.0):
    d.rectangle(box(31, y, 49, y + 2.6), fill=gold_dark)
    d.rectangle(box(59, y, 77, y + 2.6), fill=gold_dark)
for y in (69.4, 76.4, 83.4):
    d.rectangle(box(31, y, 77, y + 2.6), fill=gold_dark)

# 铜钱阴影
shadow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
sd = ImageDraw.Draw(shadow)
sd.ellipse(box(25, 28, 83, 86), fill=(0, 0, 0, 120))
shadow = shadow.filter(ImageFilter.GaussianBlur(18))
img.alpha_composite(shadow)
d = ImageDraw.Draw(img)

# 外缘 / 币面
d.ellipse(box(25, 25, 83, 83), fill=(110, 82, 16, 255))
d.ellipse(box(27, 27, 81, 81), fill=(201, 162, 39, 255))

# 币面高光：左上偏暖
hi = Image.new("RGBA", (W, W), (0, 0, 0, 0))
hd = ImageDraw.Draw(hi)
hd.ellipse(box(31, 31, 75, 75), fill=(240, 220, 166, 55))
hd.ellipse(box(35, 35, 71, 71), fill=(240, 220, 166, 60))
hi = hi.filter(ImageFilter.GaussianBlur(22))
img.alpha_composite(hi)
d = ImageDraw.Draw(img)

# 内圈
d.ellipse(box(31, 31, 77, 77), outline=(138, 106, 31, 255), width=max(2, int(1.2 * S)))

# 方孔 + 内壁倒角
d.rectangle(box(48.3, 48.3, 59.7, 59.7), fill=(18, 13, 7, 255))
d.rectangle(box(48.3, 48.3, 59.7, 59.7), outline=(240, 220, 166, 255), width=max(2, int(1.0 * S)))

# 圆角方形裁切
mask = Image.new("L", (W, W), 0)
md = ImageDraw.Draw(mask)
md.rounded_rectangle((0, 0, W, W), radius=224, fill=255)
out = Image.new("RGBA", (W, W), (0, 0, 0, 0))
out.paste(img, (0, 0), mask)

out.save("docs/icon-preview.png")
print("saved docs/icon-preview.png", out.size)
