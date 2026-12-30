#!/usr/bin/env python3
"""Callback-driven seek visual fix for exact published Nava 3.46/code 67.
Injects compiled, separately tested NavaSeekGuard helper (no media handling
except existing MediaPlayer.seekTo and seek completion listener), and
narrowly patches service/companion, player ticker and waveform. Preserves
actual positionMs() for stats/transport and all other UI methods.
No version bump, signing, deployment, or external fetch.
"""
from pathlib import Path
import re,sys

def one(s,old,new,reason):
    n=s.count(old)
    if n!=1:raise ValueError(f"{reason}: expected one exact anchor, found {n}")
    return s.replace(old,new,1)

def method(s,signature,change):
    pat=re.compile(r"(?m)^\.method [^\n]*"+re.escape(signature)+r"[^\n]*\n.*?^\.end method$",re.M|re.S)
    ms=list(pat.finditer(s))
    if len(ms)!=1:raise ValueError(f"{signature}: {len(ms)} matches")
    m=ms[0];return s[:m.start()]+change(m.group())+s[m.end():]

clear='    invoke-static {}, Lir/nava/music/NavaSeekGuard;->clear()V'

def companion(s):
    s=method(s,'seekTo(I)V',lambda m:one(m,
        '    invoke-virtual {v0, p1}, Landroid/media/MediaPlayer;->seekTo(I)V',
        '    invoke-static {v0, p1}, Lir/nava/music/NavaSeekGuard;->request(Landroid/media/MediaPlayer;I)V',
        'route existing actual seek through callback latch'))
    s=method(s,'removeLocal(Ljava/lang/String;)V',lambda m:one(m,
        '    invoke-virtual {v3}, Landroid/media/MediaPlayer;->release()V',
        clear+'\n\n    invoke-virtual {v3}, Landroid/media/MediaPlayer;->release()V',
        'clear pending seek before releasing removed current track'))
    # Separate UI-only access; do not alter positionMs used by listening stats.
    new='''
.method public final pendingSeekMs()I
    .locals 2

    invoke-virtual {p0}, Lir/nava/music/PlayerService$Companion;->getLoading()Z

    move-result v0

    if-nez v0, :nava_no_pending

    invoke-static {}, Lir/nava/music/PlayerService;->access$getInstance$cp()Lir/nava/music/PlayerService;

    move-result-object v0

    if-eqz v0, :nava_no_pending

    invoke-virtual {v0}, Lir/nava/music/PlayerService;->getPrepared()Z

    move-result v1

    if-eqz v1, :nava_no_pending

    invoke-static {v0}, Lir/nava/music/PlayerService;->access$getPlayer$p(Lir/nava/music/PlayerService;)Landroid/media/MediaPlayer;

    move-result-object v0

    invoke-static {v0}, Lir/nava/music/NavaSeekGuard;->pending(Landroid/media/MediaPlayer;)I

    move-result v0

    return v0

    :nava_no_pending
    const/4 v0, -0x1

    return v0
.end method

'''
    s=one(s,'\n.method public final positionMs()I',new+'\n.method public final positionMs()I','insert UI-only pending lookup')
    return s

def service(s):
    s=method(s,'playCurrent()V',lambda m:one(m,
        '    .locals 15\n\n    .line 252',
        '    .locals 15\n\n'+clear+'\n\n    .line 252',
        'new track clears pending target before player generation changes'))
    s=method(s,'playCurrent$lambda$13$lambda$12(Lir/nava/music/PlayerService;Lir/nava/music/Track;ILandroid/media/MediaPlayer;II)Z',
        lambda m:one(m,'    :cond_2\n    iput-boolean v1, p0, Lir/nava/music/PlayerService;->prepared:Z',
        '    :cond_2\n'+clear+'\n\n    iput-boolean v1, p0, Lir/nava/music/PlayerService;->prepared:Z',
        'clear on current-generation player error; old errors remain ignored'))
    s=method(s,'resume()V',lambda m:one(m,
        '    :goto_0\n    const/4 v3, 0x0\n\n    iput-object v3, p0, Lir/nava/music/PlayerService;->player:Landroid/media/MediaPlayer;',
        '    :goto_0\n'+clear+'\n\n    const/4 v3, 0x0\n\n    iput-object v3, p0, Lir/nava/music/PlayerService;->player:Landroid/media/MediaPlayer;',
        'clear on failed resume/release'))
    s=method(s,'onDestroy()V',lambda m:one(m,
        '    .locals 6\n\n    .line 513',
        '    .locals 6\n\n'+clear+'\n\n    .line 513',
        'clear on service destroy'))
    return s

def tick_run(s):
    s=one(s,'    .locals 8','    .locals 9','one extra boolean register for pending snapshot')
    old='''    sget-object v3, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;

    invoke-virtual {v3}, Lir/nava/music/PlayerService$Companion;->positionMs()I

    move-result v3

    invoke-static {v3, v2}, Lkotlin/ranges/RangesKt;->coerceAtLeast(II)I'''
    new='''    sget-object v3, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;

    invoke-virtual {v3}, Lir/nava/music/PlayerService$Companion;->pendingSeekMs()I

    move-result v3

    const/4 v8, 0x0

    if-ltz v3, :nava_actual_position

    const/4 v8, 0x1

    goto :nava_visible_position

    :nava_actual_position
    sget-object v3, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;

    invoke-virtual {v3}, Lir/nava/music/PlayerService$Companion;->positionMs()I

    move-result v3

    :nava_visible_position
    invoke-static {v3, v2}, Lkotlin/ranges/RangesKt;->coerceAtLeast(II)I'''
    s=one(s,old,new,'choose confirmed actual position or pending target once per UI tick')
    s=one(s,'    :goto_0\n    invoke-virtual {v4, v6}, Lir/nava/music/WaveformView;->setProgress(F)V',
        '''    :goto_0
    if-eqz v8, :nava_live_progress

    invoke-virtual {v4, v6}, Lir/nava/music/WaveformView;->holdProgress(F)V

    goto :nava_progress_done

    :nava_live_progress
    invoke-virtual {v4, v6}, Lir/nava/music/WaveformView;->setProgress(F)V

    :nava_progress_done''',
        'freeze waveform prediction while target pending and preserve real play/paused state')
    return s

def wave(s):
    s=method(s,'onTouchEvent(Landroid/view/MotionEvent;)Z',lambda m:one(m,
        '    iput-wide v0, p0, Lir/nava/music/WaveformView;->lastReportAt:J',
        '''    iput-wide v0, p0, Lir/nava/music/WaveformView;->lastReportAt:J

    const/4 v1, 0x0

    iput v1, p0, Lir/nava/music/WaveformView;->rate:F

    iget v1, p0, Lir/nava/music/WaveformView;->target:F

    iput v1, p0, Lir/nava/music/WaveformView;->lastReportValue:F''',
        'clear stale extrapolation immediately on scrub release'))
    # While waiting for the real callback, every tick holds chosen position,
    # both target and display, without extrapolating or changing play state.
    hold='''
.method public final holdProgress(F)V
    .locals 3

    iget-boolean v0, p0, Lir/nava/music/WaveformView;->scrubbing:Z

    if-nez v0, :nava_done

    const/4 v0, 0x0

    const/high16 v1, 0x3f800000    # 1.0f

    invoke-static {p1, v0, v1}, Lkotlin/ranges/RangesKt;->coerceIn(FFF)F

    move-result v1

    iput v1, p0, Lir/nava/music/WaveformView;->target:F

    iput v1, p0, Lir/nava/music/WaveformView;->display:F

    iput v1, p0, Lir/nava/music/WaveformView;->lastReportValue:F

    iput v0, p0, Lir/nava/music/WaveformView;->rate:F

    const-wide/16 v1, 0x0

    iput-wide v1, p0, Lir/nava/music/WaveformView;->lastReportAt:J

    invoke-virtual {p0}, Lir/nava/music/WaveformView;->invalidate()V

    :nava_done
    return-void
.end method

'''
    s=one(s,'\n.method public final setProgress(F)V',hold+'\n.method public final setProgress(F)V',
        'insert hold-progress view method')
    return s

def patch(base):
    base=Path(base)
    if (base/'smali/ir/nava/music').is_dir():base/='smali/ir/nava/music'
    files={'PlayerService$Companion.smali':companion,'PlayerService.smali':service,
           'MainActivity$tick$1.smali':lambda s:method(s,'run()V',tick_run),'WaveformView.smali':wave}
    updates={base/f:change((base/f).read_text()) for f,change in files.items()}
    helper=Path(__file__).with_name('NavaSeekGuard.smali')
    target=base/helper.name
    if target.exists():raise ValueError('seek helper already exists; refusing duplicate patch')
    # Validate all anchors and helper existence before changing any file.
    helper_source=helper.read_text()
    if '.class public final Lir/nava/music/NavaSeekGuard;' not in helper_source:raise ValueError('wrong helper')
    for path,value in updates.items():path.write_text(value)
    target.write_text(helper_source)
    print('Patched callback seek latch, UI ticker and waveform; four existing classes + one new helper.')

if __name__=='__main__':
    if len(sys.argv)!=2:raise SystemExit('usage: patch_seek_346.py APKTOOL_DIR_OR_SMALI_PACKAGE')
    patch(sys.argv[1])
