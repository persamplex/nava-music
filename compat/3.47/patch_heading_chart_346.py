#!/usr/bin/env python3
"""Narrow visual patch for published Nava 3.46 (67), SHA 749511...58f1.
Touches only two precisely anchored methods in MainActivity.smali.
No version bump, signing, music/audio operation, or deploy.
"""
from pathlib import Path
import json, re, sys

def one(s,old,new,reason):
    n=s.count(old)
    if n!=1: raise ValueError(f"{reason}: expected one exact anchor, found {n}")
    return s.replace(old,new,1)

def method(s,signature,change):
    pat=re.compile(r"(?m)^\.method [^\n]*"+re.escape(signature)+r"[^\n]*\n.*?^\.end method$",re.M|re.S)
    ms=list(pat.finditer(s))
    if len(ms)!=1: raise ValueError(f"{signature}: {len(ms)} matches")
    m=ms[0];return s[:m.start()]+change(m.group())+s[m.end():]

def build_ui(s):
    # row(true) inherits CENTER_VERTICAL; pin the full-size main column to TOP.
    anchor='''    .local v13, "main":Landroid/widget/LinearLayout;
    const/4 v14, 0x0'''
    s=one(s,anchor,'''    .local v13, "main":Landroid/widget/LinearLayout;
    const/16 v0, 0x30

    invoke-virtual {v13, v0}, Landroid/widget/LinearLayout;->setGravity(I)V

    const/4 v14, 0x0''','main column top alignment')
    # The skeleton was WRAP_CONTENT and the only weighted view (list) became
    # GONE while loading, causing the whole column to re-center. Put both
    # into one match-parent, weight=1 frame so content transitions never affect
    # the height occupied by the main content or header/bottom navigation.
    # v34 is unused until the bottom navigation construction, where it is
    # explicitly overwritten; safe temporary for the shared frame.
    old='''    :cond_1a
    move-object v2, v0

    check-cast v2, Landroid/view/View;

    const/4 v3, -0x1

    const/4 v4, 0x0

    const/4 v5, 0x0

    const/16 v6, 0xc

    const/4 v7, 0x0

    move-object/from16 v0, p0

    move-object v1, v13

    invoke-static/range {v0 .. v7}, Lir/nava/music/MainActivity;->put$default(Lir/nava/music/MainActivity;Landroid/widget/LinearLayout;Landroid/view/View;IIFILjava/lang/Object;)V

    .line 3139
    new-instance v0, Lir/nava/music/MainActivity$buildUi$17;'''
    new='''    :cond_1a
    const/16 v3, 0x30

    invoke-virtual {v0, v3}, Landroid/widget/LinearLayout;->setGravity(I)V

    move-object v2, v0

    check-cast v2, Landroid/view/View;

    new-instance v1, Landroid/widget/FrameLayout;

    move-object v3, v10

    check-cast v3, Landroid/content/Context;

    invoke-direct {v1, v3}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V

    const/4 v3, -0x1

    invoke-virtual {v1, v2, v3, v3}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;II)V

    move-object/from16 v34, v1

    move-object v2, v1

    check-cast v2, Landroid/view/View;

    const/4 v4, 0x0

    const/high16 v5, 0x3f800000    # 1.0f

    const/16 v6, 0xc

    const/4 v7, 0x0

    move-object/from16 v0, p0

    move-object v1, v13

    invoke-direct/range {v0 .. v5}, Lir/nava/music/MainActivity;->put(Landroid/widget/LinearLayout;Landroid/view/View;IIF)V

    .line 3139
    new-instance v0, Lir/nava/music/MainActivity$buildUi$17;'''
    s=one(s,old,new,'always-present weighted content frame')
    old='''    iput-object v0, v10, Lir/nava/music/MainActivity;->list:Landroid/widget/ListView;

    .line 3192
    move-object v2, v0

    check-cast v2, Landroid/view/View;

    const/4 v3, -0x1

    const/4 v4, 0x0

    const/high16 v5, 0x3f800000    # 1.0f

    move-object/from16 v0, p0

    move-object v1, v13

    invoke-direct/range {v0 .. v5}, Lir/nava/music/MainActivity;->put(Landroid/widget/LinearLayout;Landroid/view/View;IIF)V'''
    new='''    iput-object v0, v10, Lir/nava/music/MainActivity;->list:Landroid/widget/ListView;

    .line 3192
    move-object v2, v0

    check-cast v2, Landroid/view/View;

    const/4 v3, -0x1

    const/4 v4, 0x0

    const/high16 v5, 0x3f800000    # 1.0f

    move-object/from16 v1, v34

    invoke-virtual {v1, v2, v3, v3}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;II)V'''
    s=one(s,old,new,'list occupies the same frame as loading skeleton')
    return s

def stats(s):
    # Preserve exact integer seconds/60 math; change only formatting for
    # durations below one hour. Latin digits and m make "1m" unambiguous.
    old='''    div-long v14, v2, v14

    long-to-int v14, v14

    invoke-direct {v10, v14}, Lir/nava/music/MainActivity;->faNum(I)Ljava/lang/String;

    move-result-object v14

    invoke-virtual {v1, v14}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v1

    const/16 v14, 0x62f'''
    new=old.replace('invoke-direct {v10, v14}, Lir/nava/music/MainActivity;->faNum(I)Ljava/lang/String;',
                    'invoke-static {v14}, Ljava/lang/String;->valueOf(I)Ljava/lang/String;').replace('0x62f','0x6d')
    s=one(s,old,new,'minute value Latin number + m, calculation untouched')
    before='    const-string v1, '+json.dumps('عدد بالای ستون: ساعت (یا دقیقه با «د»)',ensure_ascii=True)
    after='    const-string v1, '+json.dumps('عدد بالای ستون: ساعت؛ m یعنی دقیقه',ensure_ascii=True)
    return one(s,before,after,'chart legend')

def patch(base):
    base=Path(base)
    if (base/'smali/ir/nava/music').is_dir():base /= 'smali/ir/nava/music'
    p=base/'MainActivity.smali'
    text=p.read_text()
    updated=method(text,'buildUi()V',build_ui)
    updated=method(updated,'refreshStats()V',stats)
    p.write_text(updated)
    print('Patched only buildUi() and refreshStats(): fixed content slot, Latin minute label.')

if __name__=='__main__':
    if len(sys.argv)!=2:raise SystemExit('usage: patch_heading_chart_346.py APKTOOL_DIR_OR_SMALI_PACKAGE')
    patch(sys.argv[1])
