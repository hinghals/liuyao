from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools import subset
from fontTools.subset import Options
import sys
src=r"C:\Windows\Fonts\NotoSerifSC-VF.ttf"
text=open("docs/design/font-chars.txt",encoding="utf-8").read()
# 先实例化到 w600，避免 Android 26 对可变字体支持不一致
f=TTFont(src)
instantiateVariableFont(f, {"wght":600}, inplace=True)
opts=Options()
opts.layout_features=["*"]
opts.name_IDs=["*"]
opts.name_languages=["*"]
opts.notdef_outline=True
opts.recommended_glyphs=True
sub=subset.Subsetter(options=opts)
sub.populate(text=text)
sub.subset(f)
f.save("app/src/main/res/font/noto_serif_sc.ttf")
print("saved")
