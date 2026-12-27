# One picture of a scripted run's: python tools/picture-sheet.py <run> <prefix> [<x0 y0 x1 y1 as shares>]
import sys, glob, os
from PIL import Image
run, pre = sys.argv[1:3]
box = [float(a) for a in sys.argv[3:7]] or [0.15, 0.1, 0.85, 0.95]
f = sorted(glob.glob(f'fabric-client/build/play-together/{run}/0/screenshots/{pre}*.png'))
ims = []
for p in f:
    i = Image.open(p).convert('RGB'); w, h = i.size
    i = i.crop((int(w*box[0]), int(h*box[1]), int(w*box[2]), int(h*box[3]))); i.thumbnail((640, 640)); ims.append(i)
w, h = ims[0].size; n = 3
s = Image.new('RGB', (w*n, h*((len(ims)+n-1)//n)))
for k, i in enumerate(ims): s.paste(i, (k % n*w, k//n*h))
import os; os.makedirs('out', exist_ok=True); o = f'out/{run}-{pre}.jpg'; s.save(o, quality=85); print(o, s.size)
