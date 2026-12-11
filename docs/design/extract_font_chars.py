import re, glob, os
chars=set()
for root in ['app/src/main/java','core/src/main/kotlin']:
    for p in glob.glob(root+'/**/*.kt', recursive=True):
        s=open(p,encoding='utf-8').read()
        for ch in s:
            if ord(ch)>127:
                chars.add(ch)
# UI punctuation/digits/letters likely needed
chars.update('0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz ·—…、。！？：；（）《》「」“”‘’/+-#%.')
text=''.join(sorted(chars))
open('docs/design/font-chars.txt','w',encoding='utf-8').write(text)
print(len(chars), text[:80])
