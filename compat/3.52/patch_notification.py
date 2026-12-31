from pathlib import Path
p=Path('patched/smali/ir/nava/music')
def replace(s,a,b):
 assert s.count(a)==1,(a,s.count(a))
 return s.replace(a,b,1)
f=p/'PlayerService.smali';s=f.read_text()
start=s.index('    move-object v1, p0\n',s.index('.method private final buildNotification()'))
end=s.index('    .line 453',start)
s=s[:start]+'''    invoke-direct {p0}, Lir/nava/music/PlayerService;->playerOpenIntent()Landroid/app/PendingIntent;

    move-result-object v1

'''+s[end:]
# Shared PendingIntent for notification and Android MediaSession surfaces
helper='''
.method private final playerOpenIntent()Landroid/app/PendingIntent;
    .locals 4
    new-instance v0, Landroid/content/Intent;
    const-class v1, Lir/nava/music/MainActivity;
    invoke-direct {v0, p0, v1}, Landroid/content/Intent;-><init>(Landroid/content/Context;Ljava/lang/Class;)V
    const-string v1, "ir.nava.music.OPEN_CURRENT_PLAYER"
    invoke-virtual {v0, v1}, Landroid/content/Intent;->setAction(Ljava/lang/String;)Landroid/content/Intent;
    const v1, 0x24000000
    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;
    const/16 v1, 0x52
    const/high16 v2, 0xc000000
    invoke-static {p0, v1, v0, v2}, Landroid/app/PendingIntent;->getActivity(Landroid/content/Context;ILandroid/content/Intent;I)Landroid/app/PendingIntent;
    move-result-object v3
    return-object v3
.end method

.method public static syncAfterSeek(Landroid/media/MediaPlayer;)V
    .locals 2
    sget-object v0, Lir/nava/music/PlayerService;->instance:Lir/nava/music/PlayerService;
    if-eqz v0, :done
    iget-object v1, v0, Lir/nava/music/PlayerService;->player:Landroid/media/MediaPlayer;
    if-ne p0, v1, :done
    iget-boolean v1, v0, Lir/nava/music/PlayerService;->prepared:Z
    if-eqz v1, :done
    invoke-direct {v0}, Lir/nava/music/PlayerService;->publishPlaybackState()V
    :done
    return-void
.end method

.method private final publishPlaybackState()V
    .locals 8
    iget-object v0, p0, Lir/nava/music/PlayerService;->session:Landroid/media/session/MediaSession;
    if-eqz v0, :done
    new-instance v1, Landroid/media/session/PlaybackState$Builder;
    invoke-direct {v1}, Landroid/media/session/PlaybackState$Builder;-><init>()V
    sget-boolean v2, Lir/nava/music/PlayerService;->playing:Z
    if-eqz v2, :paused
    const/4 v2, 0x3
    const/high16 v5, 0x3f800000
    goto :position
    :paused
    const/4 v2, 0x2
    const/4 v5, 0x0
    :position
    sget-object v3, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;
    invoke-virtual {v3}, Lir/nava/music/PlayerService$Companion;->positionMs()I
    move-result v3
    int-to-long v3, v3
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v6
    invoke-virtual/range {v1 .. v7}, Landroid/media/session/PlaybackState$Builder;->setState(IJFJ)Landroid/media/session/PlaybackState$Builder;
    const-wide/16 v2, 0x136
    invoke-virtual {v1, v2, v3}, Landroid/media/session/PlaybackState$Builder;->setActions(J)Landroid/media/session/PlaybackState$Builder;
    invoke-virtual {v1}, Landroid/media/session/PlaybackState$Builder;->build()Landroid/media/session/PlaybackState;
    move-result-object v1
    invoke-virtual {v0, v1}, Landroid/media/session/MediaSession;->setPlaybackState(Landroid/media/session/PlaybackState;)V
    :done
    return-void
.end method

'''
s=replace(s,'.method private final buildNotification()',helper+'.method private final buildNotification()')
start=s.index('    iget-object v2, p0, Lir/nava/music/PlayerService;->session:',s.index('    :cond_6\n',s.index('.method private final update()V')))
end=s.index('    sget-object v0, Lir/nava/music/PlayerService;->listener:',start)
s=s[:start]+'''    invoke-direct {p0}, Lir/nava/music/PlayerService;->publishPlaybackState()V

'''+s[end:]
s=replace(s,'    invoke-virtual {v2, v4}, Landroid/media/session/MediaSession;->setCallback(Landroid/media/session/MediaSession$Callback;)V','''    invoke-virtual {v2, v4}, Landroid/media/session/MediaSession;->setCallback(Landroid/media/session/MediaSession$Callback;)V

    invoke-direct {p0}, Lir/nava/music/PlayerService;->playerOpenIntent()Landroid/app/PendingIntent;
    move-result-object v4
    invoke-virtual {v2, v4}, Landroid/media/session/MediaSession;->setSessionActivity(Landroid/app/PendingIntent;)V''')
f.write_text(s)
f=p/'NavaSeekGuard.smali';s=f.read_text()
# After final seek, refresh system state from the actual, current player. No early stale state from superseded seeks.
s=replace(s,'''    :cond_1
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V
    :try_end_0''','''    :cond_1
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V
    invoke-static {p1}, Lir/nava/music/PlayerService;->syncAfterSeek(Landroid/media/MediaPlayer;)V
    :try_end_0''')
# Preserve MediaPlayer reference on seek failure and publish actual position, not requested one.
s=replace(s,'.method private begin(Landroid/media/MediaPlayer;I)V\n    .locals 0','.method private begin(Landroid/media/MediaPlayer;I)V\n    .locals 1')
s=replace(s,'''    move-exception p1

    .line 61
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V''','''    move-exception v0

    .line 61
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V
    invoke-static {p1}, Lir/nava/music/PlayerService;->syncAfterSeek(Landroid/media/MediaPlayer;)V''')
f.write_text(s)
f=p/'MainActivity.smali';s=f.read_text()
# Route one-shot notification action through real activity cold and warm entrypoint.
s=replace(s,'''    .param p1, "intent"    # Landroid/content/Intent;

    .line 647''','''    .param p1, "intent"    # Landroid/content/Intent;

    if-eqz p1, :ordinary_audio_intent
    const-string v0, "ir.nava.music.OPEN_CURRENT_PLAYER"
    invoke-virtual {p1}, Landroid/content/Intent;->getAction()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :ordinary_audio_intent
    const/4 v0, 0x0
    invoke-virtual {p1, v0}, Landroid/content/Intent;->setAction(Ljava/lang/String;)Landroid/content/Intent;
    sget-object v0, Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;
    invoke-virtual {v0}, Lir/nava/music/PlayerService$Companion;->getCurrent()Lir/nava/music/Track;
    move-result-object v0
    if-eqz v0, :notification_done
    invoke-direct {p0}, Lir/nava/music/MainActivity;->bringPlayerFront()V
    const/4 v0, 0x1
    invoke-direct {p0, v0}, Lir/nava/music/MainActivity;->open(Z)V
    :notification_done
    return-void
    :ordinary_audio_intent

    .line 647''')
f.write_text(s)
