#!/usr/bin/env python3
import sys,re
from pathlib import Path
root=Path(sys.argv[1])/'smali/ir/nava/music'
def patch_method(s,sig,callback):
    pat=re.compile(r'(?m)^\.method [^\n]* '+re.escape(sig)+r'[^\n]*\n.*?^\.end method$', re.S|re.M)
    matches=list(pat.finditer(s))
    assert len(matches)==1,(sig,len(matches))
    m=matches[0];return s[:m.start()]+callback(m.group())+s[m.end():]
def one(s,a,b):
    assert s.count(a)==1,(a,s.count(a))
    return s.replace(a,b,1)
def method(p,sig,callback):
    path=root/p;s=path.read_text();path.write_text(patch_method(s,sig,callback))
pointsp=root/'Points.smali'
subp=root/'Subscription.smali'
mainp=root/'MainActivity.smali'
tickp=root/'MainActivity$tick$1.smali'
newp=root/'VipCoins.smali'
assert not newp.exists()
# Parse ONLY accepted server response envelopes, never unverified purchase flags or a client-set balance.
# No persistence or synthetic coin grants.
method('Points.smali','parse(Landroid/content/Context;Lorg/json/JSONObject;)',lambda s:one(s,'    :cond_0\n    new-instance v2, Lir/nava/music/PointsState;', '''    :cond_0
    invoke-static {v0}, Lir/nava/music/VipCoins;->accept(Lorg/json/JSONObject;)V

    new-instance v2, Lir/nava/music/PointsState;'''))
method('Subscription.smali','parse(Lorg/json/JSONObject;)',lambda s:one(s,'    new-instance v1, Lir/nava/music/SubscriptionState;','''    invoke-static {p1}, Lir/nava/music/VipCoins;->accept(Lorg/json/JSONObject;)V

    new-instance v1, Lir/nava/music/SubscriptionState;'''))
main=mainp.read_text()
main=one(main,'.field private pointsBadge:Landroid/widget/TextView;','.field private vipBadgeShown:Z\n\n.field private pointsBadge:Landroid/widget/TextView;')
def refresh(s):
    s=one(s,'    .locals 6\n','''    .locals 6

    invoke-static {}, Lir/nava/music/VipCoins;->active()Z
    move-result v0
    iput-boolean v0, p0, Lir/nava/music/MainActivity;->vipBadgeShown:Z
''')
    s=one(s,'    :cond_1\n    const/16 v3, 0x3e7','''    :cond_1
    iget-boolean v3, p0, Lir/nava/music/MainActivity;->vipBadgeShown:Z
    if-eqz v3, :vip_finite_badge
    const-string v3, "\\u221e"
    goto :goto_1

    :vip_finite_badge
    const/16 v3, 0x3e7''')
    # preserve full normal finite balance and accessibility, only change actual coin display.
    s=one(s,'    invoke-direct {p0, v0}, Lir/nava/music/MainActivity;->faNum(I)Ljava/lang/String;\n\n    move-result-object v5','    invoke-direct {p0, v0}, Lir/nava/music/MainActivity;->vipCoinLabel(I)Ljava/lang/String;\n\n    move-result-object v5')
    s=one(s,'    invoke-direct {p0, v2}, Lir/nava/music/MainActivity;->faNum(I)Ljava/lang/String;\n\n    move-result-object v2','    invoke-direct {p0, v2}, Lir/nava/music/MainActivity;->vipCoinLabel(I)Ljava/lang/String;\n\n    move-result-object v2')
    return s
main=patch_method(main,'refreshPoints()V',refresh)
main=patch_method(main,'showDownload(Lir/nava/music/Track;)V',lambda s:one(s,'    const/4 v1, 0x0\n\n    if-eqz v0, :cond_0','''    const/4 v1, 0x0

    invoke-static {}, Lir/nava/music/VipCoins;->active()Z
    move-result v1
    if-nez v1, :cond_1

    if-eqz v0, :cond_0'''))
main=patch_method(main,'buildSubscriptionPage()',lambda s:one(s,'    const-string v1, "\\u2022 \\u0627\\u06a9\\u0633','    const-string v1, "\\u2022 \\u0633\\u06a9\\u0647\\u200c\\u0647\\u0627\\u06cc \\u0646\\u0627\\u0645\\u062d\\u062f\\u0648\\u062f (\\u221e)\\n\\u2022 \\u0627\\u06a9\\u0633'))
# Keep purchase UI semantics existing; verified purchase/restore and subscription GET callback refresh badge immediately.
main=patch_method(main,'refreshSubscription()V',lambda s:one(s,'    .locals 7\n','''    .locals 7

    invoke-direct {p0}, Lir/nava/music/MainActivity;->refreshPoints()V
'''))
# Refresh verified entitlement when returning to already initialized app, without a redundant startup fetch for initial null state.
main=patch_method(main,'onResume()V',lambda s:one(s,'    invoke-direct {p0}, Lir/nava/music/MainActivity;->refreshPoints()V\n','''    invoke-direct {p0}, Lir/nava/music/MainActivity;->refreshPoints()V

    sget-object v1, Lir/nava/music/Points;->INSTANCE:Lir/nava/music/Points;
    invoke-virtual {v1}, Lir/nava/music/Points;->getState()Lir/nava/music/PointsState;
    move-result-object v2
    if-eqz v2, :vip_resume_done
    new-instance v3, Lir/nava/music/MainActivity$buildUi$25;
    invoke-direct {v3, p0}, Lir/nava/music/MainActivity$buildUi$25;-><init>(Lir/nava/music/MainActivity;)V
    invoke-virtual {v1, p0, v3}, Lir/nava/music/Points;->fetch(Landroid/content/Context;Lkotlin/jvm/functions/Function1;)V
    :vip_resume_done
'''))
main+='''

# Only user-facing formatting uses infinity. Ledger always uses real integer balance.
.method private final vipCoinLabel(I)Ljava/lang/String;
    .locals 1
    iget-boolean v0, p0, Lir/nava/music/MainActivity;->vipBadgeShown:Z
    if-eqz v0, :finite
    const-string v0, "\\u221e"
    return-object v0
    :finite
    invoke-direct {p0, p1}, Lir/nava/music/MainActivity;->faNum(I)Ljava/lang/String;
    move-result-object v0
    return-object v0
.end method

# Existing foreground tick performs only a boolean comparison; actual views rebind only on a transition.
.method public final refreshVipBadgeIfChanged()V
    .locals 2
    invoke-static {}, Lir/nava/music/VipCoins;->active()Z
    move-result v0
    iget-boolean v1, p0, Lir/nava/music/MainActivity;->vipBadgeShown:Z
    if-eq v0, v1, :done
    invoke-direct {p0}, Lir/nava/music/MainActivity;->refreshPoints()V
    :done
    return-void
.end method
'''
mainp.write_text(main)
method('MainActivity$tick$1.smali','run()V',lambda s:one(s,'    .line 603\n    iget-object v0, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;','''    .line 603
    iget-object v0, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;
    invoke-virtual {v0}, Lir/nava/music/MainActivity;->refreshVipBadgeIfChanged()V

    iget-object v0, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;'''))
newp.write_text(r'''.class public final Lir/nava/music/VipCoins;
.super Ljava/lang/Object;

# This deadline is a local UI hint ONLY. Every actual transfer still calls the authoritative server ledger.
# Monotonic elapsed time prevents changing the device's wall clock from prolonging a cached entitlement.
.field private static volatile deadline:J
.field private static lastServerTime:J

.method public static declared-synchronized accept(Lorg/json/JSONObject;)V
    .locals 10
    const-class v0, Lir/nava/music/VipCoins;
    monitor-enter v0
    :try_start
    if-eqz p0, :done
    const-string v1, "unlimitedCoins"
    invoke-virtual {p0, v1}, Lorg/json/JSONObject;->has(Ljava/lang/String;)Z
    move-result v2
    if-eqz v2, :done
    const-string v2, "serverTime"
    invoke-virtual {p0, v2}, Lorg/json/JSONObject;->optLong(Ljava/lang/String;)J
    move-result-wide v2
    const-wide/16 v4, 0x0
    cmp-long v6, v2, v4
    if-lez v6, :done
    sget-wide v4, Lir/nava/music/VipCoins;->lastServerTime:J
    cmp-long v6, v2, v4
    if-ltz v6, :done

    invoke-virtual {p0, v1}, Lorg/json/JSONObject;->optBoolean(Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :check_expiry
    # Inactive wins for equal timestamps. Valid active replies must advance serverTime.
    sput-wide v2, Lir/nava/music/VipCoins;->lastServerTime:J
    const-wide/16 v4, 0x0
    sput-wide v4, Lir/nava/music/VipCoins;->deadline:J
    goto :done

    :check_expiry
    if-eqz v6, :done
    const-string v1, "premiumExpiresAt"
    invoke-virtual {p0, v1}, Lorg/json/JSONObject;->has(Ljava/lang/String;)Z
    move-result v4
    if-nez v4, :read_expiry
    const-string v1, "expiresAt"
    :read_expiry
    invoke-virtual {p0, v1}, Lorg/json/JSONObject;->optLong(Ljava/lang/String;)J
    move-result-wide v4
    cmp-long v6, v4, v2
    if-lez v6, :record_inactive
    sub-long/2addr v4, v2
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v7
    add-long/2addr v4, v7
    cmp-long v6, v4, v7
    if-lez v6, :record_inactive
    sput-wide v2, Lir/nava/music/VipCoins;->lastServerTime:J
    sput-wide v4, Lir/nava/music/VipCoins;->deadline:J
    goto :done

    :record_inactive
    sput-wide v2, Lir/nava/music/VipCoins;->lastServerTime:J
    const-wide/16 v4, 0x0
    sput-wide v4, Lir/nava/music/VipCoins;->deadline:J

    :done
    monitor-exit v0
    :try_end
    .catchall {:try_start .. :try_end} :catchall
    return-void
    :catchall
    move-exception v1
    monitor-exit v0
    throw v1
.end method

.method public static active()Z
    .locals 5
    sget-wide v0, Lir/nava/music/VipCoins;->deadline:J
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v2
    cmp-long v4, v0, v2
    if-lez v4, :inactive
    const/4 v0, 0x1
    return v0
    :inactive
    const/4 v0, 0x0
    return v0
.end method
''')
print('VIP client patched: shared server-confirmed expiry, balance labels, zero-balance precheck, subscription description, resume and expiry refresh; all ledger calls retained.')
