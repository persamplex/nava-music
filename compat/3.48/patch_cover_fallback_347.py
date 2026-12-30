#!/usr/bin/env python3
"""Minimal opaque/default-art fallback for public Nava 3.47 (code 68).
Exact base SHA fb0b6ea9fa4a89647be92fa02531aa88d46f727e7d8be2255a76efd5936522f0.
Only MainActivity background construction/open and cover result UI methods.
No transport, media fetch, version bump, signing or deployment."""
from pathlib import Path
import re,sys

def one(s,old,new,reason):
    n=s.count(old)
    if n!=1:raise ValueError(f"{reason}: expected one exact anchor; got {n}")
    return s.replace(old,new,1)

def method(s,signature,change):
    pat=re.compile(r"(?m)^\.method [^\n]*"+re.escape(signature)+r"[^\n]*\n.*?^\.end method$",re.M|re.S)
    ms=list(pat.finditer(s))
    if len(ms)!=1:raise ValueError(f"{signature}: {len(ms)} matches")
    m=ms[0];return s[:m.start()]+change(m.group())+s[m.end():]

def opaque_bg(s):
    old='    invoke-virtual {v1, v3}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V'
    new=old+'''

    iget v3, p0, Lir/nava/music/MainActivity;->bg:I

    invoke-virtual {v1, v3}, Landroid/widget/ImageView;->setBackgroundColor(I)V'''
    return one(s,old,new,'persistent opaque neutral base behind optional blurred image')

def open_player(s):
    old='''    :cond_d
    invoke-virtual {v5, v11}, Landroid/widget/ImageView;->setAlpha(F)V'''
    new='''    :cond_d
    invoke-virtual {v5}, Landroid/widget/ImageView;->getDrawable()Landroid/graphics/drawable/Drawable;

    move-result-object v7

    if-nez v7, :nava_fade_real_background

    const/high16 v7, 0x3f800000    # 1.0f

    invoke-virtual {v5, v7}, Landroid/widget/ImageView;->setAlpha(F)V

    goto :nava_background_visible

    :nava_fade_real_background
    invoke-virtual {v5, v11}, Landroid/widget/ImageView;->setAlpha(F)V

    :nava_background_visible'''
    return one(s,old,new,'no-image neutral layer opaque immediately, existing real-art fade unchanged')

def load_art(s):
    # The early npArt miss remains neutral/blank until resolution is known.
    # If this key is already missing (or is in flight), settle against all
    # current real cached sizes, otherwise do nothing until a callback.
    return one(s,'''    .line 4070
    :cond_6
    :goto_2
    return-void''','''    .line 4070
    :cond_6
    :goto_2
    iget-object v0, p0, Lir/nava/music/MainActivity;->npArt:Landroid/widget/ImageView;

    if-ne p2, v0, :nava_art_return

    invoke-direct {p0, v7}, Lir/nava/music/MainActivity;->settleCurrentArtwork(Ljava/lang/String;)V

    :nava_art_return
    return-void''','known missing or in-flight player art settles without placeholder flash')

def miss_callback(s):
    old='    invoke-interface {v0, p1}, Ljava/util/Set;->remove(Ljava/lang/Object;)Z'
    return one(s,old,old+'''

    invoke-direct {p0, p1}, Lir/nava/music/MainActivity;->settleCurrentArtwork(Ljava/lang/String;)V''',
    'on UI-thread failure, immediately settle current cover after pending set updated')

def success_callback(s):
    old='    invoke-direct {p0, p5, v0}, Lir/nava/music/MainActivity;->paintNpBackground(Lir/nava/music/Track;Landroid/graphics/Bitmap;)V'
    return one(s,old,old+'''

    invoke-direct {p0, p2}, Lir/nava/music/MainActivity;->settleCurrentArtwork(Ljava/lang/String;)V''',
    'on current real success, promote available correct smaller art if high-res missing')

# Uses only main-thread cache state and existing Cover.placeholder art.
# It checks exact current cache identity (track key + artwork URL hash + size)
# and relevant completion key; no stale result can replace new-track art.
settle='''
.method private final settleCurrentArtwork(Ljava/lang/String;)V
    .locals 12
    .param p1, "completedCacheKey"    # Ljava/lang/String;

    invoke-virtual {p0}, Lir/nava/music/MainActivity;->isDestroyed()Z

    move-result v0

    if-nez v0, :nava_cover_done

    iget-object v0, p0, Lir/nava/music/MainActivity;->npArt:Landroid/widget/ImageView;

    if-eqz v0, :nava_cover_done

    invoke-virtual {v0}, Landroid/widget/ImageView;->getTag()Ljava/lang/Object;

    move-result-object v1

    instance-of v2, v1, Ljava/lang/String;

    if-eqz v2, :nava_cover_done

    check-cast v1, Ljava/lang/String;

    sget-object v2, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;

    invoke-virtual {v2}, Lir/nava/music/PlayerService$Companion;->getCurrent()Lir/nava/music/Track;

    move-result-object v2

    if-eqz v2, :nava_cover_done

    const/16 v3, 0x40

    invoke-virtual {v1, v3}, Ljava/lang/String;->lastIndexOf(I)I

    move-result v3

    if-ltz v3, :nava_cover_done

    add-int/lit8 v3, v3, 0x1

    :try_start_nava_size
    invoke-virtual {v1, v3}, Ljava/lang/String;->substring(I)Ljava/lang/String;

    move-result-object v4

    invoke-static {v4}, Ljava/lang/Integer;->parseInt(Ljava/lang/String;)I

    move-result v3
    :try_end_nava_size
    .catch Ljava/lang/RuntimeException; {:try_start_nava_size .. :try_end_nava_size} :catch_nava_size

    if-lez v3, :nava_cover_done

    invoke-direct {p0, v2, v3}, Lir/nava/music/MainActivity;->coverCacheKey(Lir/nava/music/Track;I)Ljava/lang/String;

    move-result-object v4

    invoke-static {v4, v1}, Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v3

    if-eqz v3, :nava_cover_done

    const/16 v3, 0xa8

    invoke-direct {p0, v3}, Lir/nava/music/MainActivity;->dp(I)I

    move-result v3

    invoke-direct {p0, v2, v3}, Lir/nava/music/MainActivity;->coverCacheKey(Lir/nava/music/Track;I)Ljava/lang/String;

    move-result-object v5

    const/16 v3, 0x90

    invoke-direct {p0, v3}, Lir/nava/music/MainActivity;->dp(I)I

    move-result v3

    invoke-direct {p0, v2, v3}, Lir/nava/music/MainActivity;->coverCacheKey(Lir/nava/music/Track;I)Ljava/lang/String;

    move-result-object v6

    invoke-static {p1, v1}, Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v3

    if-nez v3, :nava_relevant_result

    invoke-static {p1, v5}, Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v3

    if-nez v3, :nava_relevant_result

    invoke-static {p1, v6}, Lkotlin/jvm/internal/Intrinsics;->areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v3

    if-eqz v3, :nava_cover_done

    :nava_relevant_result
    iget-object v7, p0, Lir/nava/music/MainActivity;->artCache:Lir/nava/music/MainActivity$artCache$1;

    invoke-virtual {v7, v1}, Lir/nava/music/MainActivity$artCache$1;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Landroid/graphics/Bitmap;

    if-nez v8, :nava_real_cover

    invoke-virtual {v7, v5}, Lir/nava/music/MainActivity$artCache$1;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Landroid/graphics/Bitmap;

    if-nez v8, :nava_real_cover

    invoke-virtual {v7, v6}, Lir/nava/music/MainActivity$artCache$1;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Landroid/graphics/Bitmap;

    if-nez v8, :nava_real_cover

    # No real cached artwork. Do not show default until the actual
    # full-player resolver has already reported a miss and any requested
    # lower-resolution cover has finished. Preserve an existing real drawable.
    iget-object v9, p0, Lir/nava/music/MainActivity;->missing:Ljava/util/Set;

    invoke-interface {v9, v1}, Ljava/util/Set;->contains(Ljava/lang/Object;)Z

    move-result v3

    if-eqz v3, :nava_cover_done

    iget-object v9, p0, Lir/nava/music/MainActivity;->coverInFlight:Ljava/util/Set;

    invoke-interface {v9, v5}, Ljava/util/Set;->contains(Ljava/lang/Object;)Z

    move-result v3

    if-nez v3, :nava_cover_done

    invoke-interface {v9, v6}, Ljava/util/Set;->contains(Ljava/lang/Object;)Z

    move-result v3

    if-nez v3, :nava_cover_done

    invoke-virtual {v0}, Landroid/widget/ImageView;->getDrawable()Landroid/graphics/drawable/Drawable;

    move-result-object v9

    if-nez v9, :nava_cover_done

    sget-object v7, Lir/nava/music/Cover;->INSTANCE:Lir/nava/music/Cover;

    invoke-virtual {v2}, Lir/nava/music/Track;->getTitle()Ljava/lang/String;

    move-result-object v8

    invoke-virtual {v2}, Lir/nava/music/Track;->getArtist()Ljava/lang/String;

    move-result-object v9

    const/16 v10, 0xc0

    invoke-virtual {v7, v8, v9, v10}, Lir/nava/music/Cover;->placeholder(Ljava/lang/String;Ljava/lang/String;I)Landroid/graphics/Bitmap;

    move-result-object v8

    :nava_real_cover
    invoke-virtual {v0, v8}, Landroid/widget/ImageView;->setImageBitmap(Landroid/graphics/Bitmap;)V

    :nava_cover_done
    return-void

    :catch_nava_size
    move-exception v3

    goto :nava_cover_done
.end method

'''

def patch(base):
    base=Path(base)
    if (base/'smali/ir/nava/music').is_dir():base/='smali/ir/nava/music'
    p=base/'MainActivity.smali';s=p.read_text()
    if 'settleCurrentArtwork(Ljava/lang/String;)V' in s:raise ValueError('already patched')
    s=method(s,'buildUi$bgLayer(Lir/nava/music/MainActivity;)Landroid/widget/ImageView;',opaque_bg)
    s=method(s,'open(Z)V',open_player)
    s=method(s,'loadArt(Lir/nava/music/Track;Landroid/widget/ImageView;ZI)V',load_art)
    s=method(s,'loadArt$lambda$561$lambda$558(Lir/nava/music/MainActivity;Ljava/lang/String;)V',miss_callback)
    s=method(s,'loadArt$lambda$561$lambda$560(Lir/nava/music/MainActivity;Landroid/widget/ImageView;Ljava/lang/String;Lkotlin/jvm/internal/Ref$ObjectRef;ZLir/nava/music/Track;)V',success_callback)
    s=one(s,'\n.method private final loadArt(Lir/nava/music/Track;Landroid/widget/ImageView;ZI)V',
          settle+'\n.method private final loadArt(Lir/nava/music/Track;Landroid/widget/ImageView;ZI)V','new guarded result settlement')
    p.write_text(s)
    print('Patched opaque player fallback and current-tag missing-cover settling; existing real blur generation untouched.')

if __name__=='__main__':
    if len(sys.argv)!=2:raise SystemExit('usage: patch_cover_fallback_347.py APKTOOL_DIR_OR_SMALI_PACKAGE')
    patch(sys.argv[1])
