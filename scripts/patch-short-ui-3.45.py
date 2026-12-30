#!/usr/bin/env python3
"""Narrow UI-only smali patch for the published Nava 3.45-r2 APK (version code 66).
Given an apktool-decoded directory (or smali/ir/nava/music), changes only two
MainActivity files, verifies exact instruction/string anchors, does not sign or deploy.
Apply alongside other localized method patches without overwriting them.
"""
from pathlib import Path
import json, re, sys

def literal(s):
    return json.dumps(s, ensure_ascii=True)

def replace_once(text, old, new, reason):
    n = text.count(old)
    if n != 1:
        raise ValueError(f"{reason}: expected one exact anchor, found {n}")
    return text.replace(old,new,1)

def replace_str(text, register, before, after):
    return replace_once(text, f"    const-string {register}, {literal(before)}",
                        f"    const-string {register}, {literal(after)}", before)

def mutate_method(source, signature, change):
    q = re.compile(r"(?m)^\.method [^\n]*" + re.escape(signature) + r"[^\n]*\n.*?^\.end method$",re.S|re.M)
    matches = list(q.finditer(source))
    if len(matches) != 1: raise ValueError(f"{signature}: {len(matches)} matches")
    m = matches[0]
    return source[:m.start()] + change(m.group()) + source[m.end():]

def change_song_view(s):
    # The existing narrow-preview branch already builds artist-only text.
    # Make local tracks use that branch too, regardless of screen width.
    before = ("    invoke-virtual {v6}, Lir/nava/music/Track;->isPreview()Z\n\n"
              "    move-result v12\n\n"
              "    if-eqz v12, :cond_a")
    after = before.replace(":cond_a",":nava_local_artist_only")
    s = replace_once(s,before,after,"library artist-only conditional")
    before = ("    if-ge v12, v13, :cond_a\n\n"
              "    invoke-virtual {v6}, Lir/nava/music/Track;->getArtist()Ljava/lang/String;")
    after = before.replace("\n\n    invoke-virtual","\n\n    :nava_local_artist_only\n    invoke-virtual",1)
    s = replace_once(s,before,after,"artist-only branch target")
    # Duration and lookup-status share the metadata column. Hide that column
    # so the only row text is title and artist; preview rows already hid it.
    s = replace_once(s,
        "    :goto_9\n    invoke-virtual {v8, v9}, Landroid/widget/LinearLayout;->setVisibility(I)V",
        "    :goto_9\n    const/16 v9, 0x8\n\n    invoke-virtual {v8, v9}, Landroid/widget/LinearLayout;->setVisibility(I)V",
        "metadata box gone")
    s = replace_once(s,
        "    :goto_d\n    invoke-virtual {v9, v11}, Landroid/widget/TextView;->setVisibility(I)V",
        "    :goto_d\n    const/16 v11, 0x8\n\n    invoke-virtual {v9, v11}, Landroid/widget/TextView;->setVisibility(I)V",
        "lookup status gone")
    return s

def change_settings(s):
    pairs = [
        ("v4","فقط رفتار اکسپلور، سلیقه و خطاها برای بهتر شدن آپدیت‌ها فرستاده می‌شود؛ فایل صوتی یا مسیر آن ارسال نمی‌شود.",
         "رفتار اکسپلور، سلیقه و خطاها؛ بدون فایل صوتی یا مسیر آن."),
        ("v4","هدفون سیمی یا بلوتوثی جدا شود آهنگ فوری مکث می‌کند",""),
        ("v4","بدون ثبت‌نام؛ سلیقه، لایک‌ها و تنظیمات با شناسه دستگاه روی سرور نوا ذخیره می‌شود. مسیر فایل آهنگ‌ها فرستاده نمی‌شود.",
         "سلیقه، لایک‌ها و تنظیمات روی سرور؛ بدون مسیر آهنگ‌ها."),
        ("v3","برای عوض کردن بزن",""),
        ("v3","نمایش وضعیت دریافت اطلاعات در کتابخانه",""),
        ("v3","حداقل مدت برای بررسی آنلاین آهنگ","حداقل مدت بررسی آنلاین"),
        ("v3","فقط عنوان و نام هنرمند؛ انتخاب منابع آنلاین یا خاموش","فقط عنوان و نام هنرمند ارسال می‌شود."),
        ("v3","اندروید دسته جدا برای موسیقی ندارد؛ یک فایل MP3 را در فایل‌منیجر باز کن و نوا را با «همیشه» انتخاب کن. این دکمه تنظیمات «باز کردن به‌صورت پیش‌فرض» نوا را باز می‌کند.",
         "فایل آهنگ را باز کن و نوا را «همیشه» انتخاب کن."),
        ("v3","نسخه تازه نوا را همین حالا چک کن","")
    ]
    for reg,old,new in pairs:
        s = replace_str(s,reg,old,new)
    return s

def hide_blank_description(s):
    # Non-empty description rows (including drawer actions) are unchanged.
    # For settings rows whose descriptions are now empty, avoid an empty line.
    before = "    invoke-virtual {v1, v3}, Landroid/widget/TextView;->setMaxLines(I)V"
    after = before + """

    move-object/from16 v3, p2

    invoke-virtual {v3}, Ljava/lang/String;->isEmpty()Z

    move-result v3

    if-eqz v3, :nava_show_description

    const/16 v3, 0x8

    invoke-virtual {v1, v3}, Landroid/widget/TextView;->setVisibility(I)V

    :nava_show_description"""
    return replace_once(s,before,after,"collapse only empty description")

def change_status(s):
    s = replace_str(s,"v2","در حال بررسی آهنگ‌ها…","در حال بررسی…")
    s = replace_str(s,"v2","برای دسترسی به آهنگ‌ها پایین بکش","برای دسترسی پایین بکش")
    s = replace_str(s,"v2","هنوز آهنگی اینجا نیست","هنوز آهنگی نیست")
    # Replace the completed catalog branch's dynamic count + text with a
    # concise constant, still gated by enabled, complete and not retrying.
    anchor = "    const-string v3, " + literal(" آهنگ · بررسی انجام شد")
    a = s.find(anchor)
    if a < 0 or s.count(anchor) != 1: raise ValueError("completed status anchor")
    start = s.rfind("    new-instance v2, Ljava/lang/StringBuilder;",0,a)
    end = s.index("    goto :goto_1",a)
    if start < 0 or "access$" in s[start:end] or "->faNum(I)" not in s[start:end]:
        raise ValueError("unexpected complete status implementation")
    s = s[:start] + ("    const-string v2, " + literal("تشخیص داده شد") +
                    "\n\n    check-cast v2, Ljava/lang/CharSequence;\n\n") + s[end:]
    return s

def change_progress(s):
    # Keep real percent, scan/retry behavior, accessibility descriptions,
    # automatic retries and progress visibility exactly as published.
    s = replace_str(s,"v7"," · بازبینی خودکار"," · بازبینی")
    s = replace_str(s,"v7"," · تشخیص سبک"," · تشخیص")
    return s

def patch(base):
    base = Path(base)
    if (base/"smali/ir/nava/music").is_dir(): base /= "smali/ir/nava/music"
    m = base/"MainActivity.smali"
    songs = base/"MainActivity$Songs.smali"
    oldm,olds=m.read_text(),songs.read_text()
    newm=mutate_method(oldm,"buildSettingsPage()Landroid/widget/FrameLayout;",change_settings)
    newm=mutate_method(newm,"toggleRow(Ljava/lang/String;Ljava/lang/String;",hide_blank_description)
    newm=mutate_method(newm,"actionRow(Ljava/lang/String;Ljava/lang/String;",hide_blank_description)
    newm=mutate_method(newm,"status()V",change_status)
    newm=mutate_method(newm,"updateClassificationProgress(Lir/nava/music/CatalogProgress;)V",change_progress)
    news=mutate_method(olds,"getView(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;",change_song_view)
    # All validations above happen first: failed anchors leave both files untouched.
    m.write_text(newm); songs.write_text(news)
    print("Patched 6 localized methods in MainActivity and Songs; no other files modified.")

if __name__ == "__main__":
    if len(sys.argv)!=2:raise SystemExit("usage: patch_short_ui.py APKTOOL_DIR_OR_SMALI_PACKAGE")
    patch(sys.argv[1])
