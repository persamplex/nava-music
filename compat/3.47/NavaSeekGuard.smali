.class public final Lir/nava/music/NavaSeekGuard;
.super Ljava/lang/Object;
.source "NavaSeekGuard.java"

# interfaces
.implements Landroid/media/MediaPlayer$OnSeekCompleteListener;


# static fields
.field private static final INSTANCE:Lir/nava/music/NavaSeekGuard;


# instance fields
.field private active:I

.field private latest:I

.field private owner:Landroid/media/MediaPlayer;


# direct methods
.method static constructor <clinit>()V
    .locals 1

    .line 12
    new-instance v0, Lir/nava/music/NavaSeekGuard;

    invoke-direct {v0}, Lir/nava/music/NavaSeekGuard;-><init>()V

    sput-object v0, Lir/nava/music/NavaSeekGuard;->INSTANCE:Lir/nava/music/NavaSeekGuard;

    return-void
.end method

.method private constructor <init>()V
    .locals 1

    .line 17
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    .line 14
    const/4 v0, -0x1

    iput v0, p0, Lir/nava/music/NavaSeekGuard;->active:I

    .line 15
    iput v0, p0, Lir/nava/music/NavaSeekGuard;->latest:I

    .line 17
    return-void
.end method

.method private begin(Landroid/media/MediaPlayer;I)V
    .locals 0

    .line 56
    iput p2, p0, Lir/nava/music/NavaSeekGuard;->active:I

    .line 58
    :try_start_0
    invoke-virtual {p1, p0}, Landroid/media/MediaPlayer;->setOnSeekCompleteListener(Landroid/media/MediaPlayer$OnSeekCompleteListener;)V

    .line 59
    invoke-virtual {p1, p2}, Landroid/media/MediaPlayer;->seekTo(I)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 62
    goto :goto_0

    .line 60
    :catch_0
    move-exception p1

    .line 61
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V

    .line 63
    :goto_0
    return-void
.end method

.method public static clear()V
    .locals 1

    .line 29
    sget-object v0, Lir/nava/music/NavaSeekGuard;->INSTANCE:Lir/nava/music/NavaSeekGuard;

    invoke-direct {v0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V

    .line 30
    return-void
.end method

.method private declared-synchronized clearInternal()V
    .locals 1

    monitor-enter p0

    .line 37
    const/4 v0, 0x0

    :try_start_0
    iput-object v0, p0, Lir/nava/music/NavaSeekGuard;->owner:Landroid/media/MediaPlayer;

    .line 38
    const/4 v0, -0x1

    iput v0, p0, Lir/nava/music/NavaSeekGuard;->active:I

    .line 39
    iput v0, p0, Lir/nava/music/NavaSeekGuard;->latest:I
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 40
    monitor-exit p0

    return-void

    .line 36
    :catchall_0
    move-exception v0

    monitor-exit p0

    throw v0
.end method

.method public static pending(Landroid/media/MediaPlayer;)I
    .locals 1

    .line 25
    sget-object v0, Lir/nava/music/NavaSeekGuard;->INSTANCE:Lir/nava/music/NavaSeekGuard;

    invoke-direct {v0, p0}, Lir/nava/music/NavaSeekGuard;->pendingInternal(Landroid/media/MediaPlayer;)I

    move-result p0

    return p0
.end method

.method private declared-synchronized pendingInternal(Landroid/media/MediaPlayer;)I
    .locals 1

    monitor-enter p0

    .line 33
    if-eqz p1, :cond_0

    :try_start_0
    iget-object v0, p0, Lir/nava/music/NavaSeekGuard;->owner:Landroid/media/MediaPlayer;

    if-ne p1, v0, :cond_0

    iget p1, p0, Lir/nava/music/NavaSeekGuard;->latest:I
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    goto :goto_0

    .line 33
    :catchall_0
    move-exception p1

    monitor-exit p0

    throw p1

    .line 33
    :cond_0
    const/4 p1, -0x1

    :goto_0
    monitor-exit p0

    return p1
.end method

.method public static request(Landroid/media/MediaPlayer;I)V
    .locals 2

    .line 20
    sget-object v0, Lir/nava/music/NavaSeekGuard;->INSTANCE:Lir/nava/music/NavaSeekGuard;

    const/4 v1, 0x0

    invoke-static {v1, p1}, Ljava/lang/Math;->max(II)I

    move-result p1

    invoke-direct {v0, p0, p1}, Lir/nava/music/NavaSeekGuard;->requestInternal(Landroid/media/MediaPlayer;I)V

    .line 21
    return-void
.end method

.method private declared-synchronized requestInternal(Landroid/media/MediaPlayer;I)V
    .locals 1

    monitor-enter p0

    .line 43
    if-nez p1, :cond_0

    monitor-exit p0

    return-void

    .line 44
    :cond_0
    :try_start_0
    iget-object v0, p0, Lir/nava/music/NavaSeekGuard;->owner:Landroid/media/MediaPlayer;

    if-ne v0, p1, :cond_1

    iget v0, p0, Lir/nava/music/NavaSeekGuard;->active:I

    if-ltz v0, :cond_1

    .line 45
    iput p2, p0, Lir/nava/music/NavaSeekGuard;->latest:I
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 46
    monitor-exit p0

    return-void

    .line 48
    :cond_1
    :try_start_1
    iput-object p1, p0, Lir/nava/music/NavaSeekGuard;->owner:Landroid/media/MediaPlayer;

    .line 49
    iput p2, p0, Lir/nava/music/NavaSeekGuard;->latest:I

    .line 50
    invoke-direct {p0, p1, p2}, Lir/nava/music/NavaSeekGuard;->begin(Landroid/media/MediaPlayer;I)V
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    .line 51
    monitor-exit p0

    return-void

    .line 42
    :catchall_0
    move-exception p1

    monitor-exit p0

    throw p1
.end method


# virtual methods
.method public declared-synchronized onSeekComplete(Landroid/media/MediaPlayer;)V
    .locals 2

    monitor-enter p0

    .line 67
    :try_start_0
    iget-object v0, p0, Lir/nava/music/NavaSeekGuard;->owner:Landroid/media/MediaPlayer;

    if-ne p1, v0, :cond_2

    iget v0, p0, Lir/nava/music/NavaSeekGuard;->active:I

    if-gez v0, :cond_0

    goto :goto_1

    .line 68
    :cond_0
    iget v1, p0, Lir/nava/music/NavaSeekGuard;->latest:I

    if-eq v1, v0, :cond_1

    .line 71
    invoke-direct {p0, p1, v1}, Lir/nava/music/NavaSeekGuard;->begin(Landroid/media/MediaPlayer;I)V

    goto :goto_0

    .line 73
    :cond_1
    invoke-direct {p0}, Lir/nava/music/NavaSeekGuard;->clearInternal()V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 75
    :goto_0
    monitor-exit p0

    return-void

    .line 67
    :cond_2
    :goto_1
    monitor-exit p0

    return-void

    .line 66
    :catchall_0
    move-exception p1

    monitor-exit p0

    throw p1
.end method
