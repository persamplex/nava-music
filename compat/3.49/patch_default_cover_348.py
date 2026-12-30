#!/usr/bin/env python3
"""Patch exact 3.48 full player art bind: use existing Nava default on cache miss."""
from pathlib import Path
import re, sys, difflib

p = Path(sys.argv[1]) / 'smali/ir/nava/music/MainActivity.smali'
s = p.read_text()
m = re.search(r'^\.method private final loadArt\(Lir/nava/music/Track;Landroid/widget/ImageView;ZI\)V\n.*?^\.end method', s, re.M | re.S)
assert m, 'loadArt method not found'
old = m.group()
# Exact cached real art and smaller cached art branches precede this branch.
# Preserve a same-generation displayed bitmap if cache was evicted meanwhile.
a = '''    invoke-virtual {p2, v7}, Landroid/widget/ImageView;->setTag(Ljava/lang/Object;)V'''
b = '''    invoke-virtual {p2}, Landroid/widget/ImageView;->getTag()Ljava/lang/Object;

    move-result-object v9

    invoke-static {v9, v7}, Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v9

    invoke-virtual {p2, v7}, Landroid/widget/ImageView;->setTag(Ljava/lang/Object;)V'''
c = '''    if-ne p2, v0, :cond_2

    const/4 v0, 0x0

    goto :goto_0

    :cond_2'''
d = '''    if-ne p2, v0, :cond_2

    # Never leave foreground empty while the resolver runs. Keep a matching
    # already displayed bitmap, otherwise draw Nava's existing default art.
    if-eqz v9, :cond_3

    invoke-virtual {p2}, Landroid/widget/ImageView;->getDrawable()Landroid/graphics/drawable/Drawable;

    move-result-object v0

    instance-of v1, v0, Landroid/graphics/drawable/BitmapDrawable;

    if-eqz v1, :cond_3

    check-cast v0, Landroid/graphics/drawable/BitmapDrawable;

    invoke-virtual {v0}, Landroid/graphics/drawable/BitmapDrawable;->getBitmap()Landroid/graphics/Bitmap;

    move-result-object v0

    if-eqz v0, :cond_3

    invoke-virtual {v0}, Landroid/graphics/Bitmap;->isRecycled()Z

    move-result v0

    if-nez v0, :cond_3

    goto :goto_1

    :cond_2'''
assert old.count(a)==old.count(c)==1, 'unexpected 3.48 loadArt structure'
new = old.replace(a,b).replace(c,d)
p.write_text(s[:m.start()] + new + s[m.end():])
print(''.join(difflib.unified_diff(old.splitlines(True),new.splitlines(True),fromfile='3.48 loadArt',tofile='default-cover loadArt')))
