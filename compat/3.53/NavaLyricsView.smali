.class public final Lir/nava/music/NavaLyricsView;
.super Landroid/widget/TextView;

.field private static final cache:Landroid/util/LruCache;
.field private shown:Ljava/lang/String;

.method static constructor <clinit>()V
    .locals 2
    new-instance v0, Landroid/util/LruCache;
    const/16 v1, 0x18
    invoke-direct {v0, v1}, Landroid/util/LruCache;-><init>(I)V
    sput-object v0, Lir/nava/music/NavaLyricsView;->cache:Landroid/util/LruCache;
    return-void
.end method

.method public constructor <init>(Landroid/content/Context;)V
    .locals 4
    invoke-direct {p0,p1}, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
    const/16 v0, 8
    invoke-virtual {p0,v0}, Landroid/view/View;->setVisibility(I)V
    const/16 v0, 0x11
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setGravity(I)V
    const/4 v0, 1
    invoke-virtual {p0,v0}, Landroid/view/View;->setLayoutDirection(I)V
    const/4 v0, 4
    invoke-virtual {p0,v0}, Landroid/view/View;->setTextDirection(I)V
    const/high16 v0, 0x41880000 # 17sp
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setTextSize(F)V
    const/4 v0, -1
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setTextColor(I)V
    const/4 v0, 2
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setMaxLines(I)V
    sget-object v0, Landroid/text/TextUtils$TruncateAt;->END:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    const/4 v0, 0
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setIncludeFontPadding(Z)V
    invoke-virtual {p0,v0}, Landroid/view/View;->setClickable(Z)V
    invoke-virtual {p0,v0}, Landroid/view/View;->setFocusable(Z)V
    sget-object v0, Landroid/graphics/Typeface;->DEFAULT:Landroid/graphics/Typeface;
    const/4 v1, 1
    invoke-virtual {p0,v0,v1}, Landroid/widget/TextView;->setTypeface(Landroid/graphics/Typeface;I)V
    new-instance v0, Landroid/graphics/drawable/GradientDrawable;
    invoke-direct {v0}, Landroid/graphics/drawable/GradientDrawable;-><init>()V
    const v1, 0x80000000
    invoke-virtual {v0,v1}, Landroid/graphics/drawable/GradientDrawable;->setColor(I)V
    const/16 v1, 0xe
    invoke-direct {p0,v1}, Lir/nava/music/NavaLyricsView;->dp(I)I
    move-result v1
    int-to-float v1,v1
    invoke-virtual {v0,v1}, Landroid/graphics/drawable/GradientDrawable;->setCornerRadius(F)V
    invoke-virtual {p0,v0}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V
    const/16 v0, 0xc
    invoke-direct {p0,v0}, Lir/nava/music/NavaLyricsView;->dp(I)I
    move-result v0
    const/4 v1, 0x4
    invoke-direct {p0,v1}, Lir/nava/music/NavaLyricsView;->dp(I)I
    move-result v1
    invoke-virtual {p0,v0,v1,v0,v1}, Landroid/view/View;->setPadding(IIII)V
    return-void
.end method

.method private dp(I)I
    .locals 2
    invoke-virtual {p0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v0
    invoke-virtual {v0}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
    move-result-object v0
    iget v0,v0,Landroid/util/DisplayMetrics;->density:F
    int-to-float v1,p1
    mul-float/2addr v0,v1
    invoke-static {v0}, Ljava/lang/Math;->round(F)I
    move-result v0
    return v0
.end method

.method public static put(Ljava/lang/String;[I[Ljava/lang/String;)V
    .locals 5
    if-eqz p0,:done
    sget-object v0,Lir/nava/music/NavaLyricsView;->cache:Landroid/util/LruCache;
    if-eqz p1,:clear
    if-eqz p2,:clear
    array-length v1,p1
    array-length v2,p2
    if-ne v1,v2,:clear
    if-lez v1,:clear
    const/16 v3,0x1000
    if-gt v1,v3,:clear
    const/4 v1,2
    new-array v1,v1,[Ljava/lang/Object;
    invoke-virtual {p1}, [I->clone()Ljava/lang/Object;
    move-result-object v2
    const/4 v3,0
    aput-object v2,v1,v3
    invoke-virtual {p2}, [Ljava/lang/String;->clone()Ljava/lang/Object;
    move-result-object v2
    const/4 v3,1
    aput-object v2,v1,v3
    invoke-virtual {v0,p0,v1}, Landroid/util/LruCache;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    goto :done
    :clear
    invoke-virtual {v0,p0}, Landroid/util/LruCache;->remove(Ljava/lang/Object;)Ljava/lang/Object;
    :done
    return-void
.end method

.method public update(Ljava/lang/String;I)V
    .locals 10
    if-eqz p1,:hide
    sget-object v0,Lir/nava/music/NavaLyricsView;->cache:Landroid/util/LruCache;
    invoke-virtual {v0,p1}, Landroid/util/LruCache;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    if-eqz v0,:hide
    check-cast v0,[Ljava/lang/Object;
    const/4 v1,0
    aget-object v2,v0,v1
    check-cast v2,[I
    const/4 v3,1
    aget-object v0,v0,v3
    check-cast v0,[Ljava/lang/String;
    array-length v3,v2
    const/4 v4,-1
    const/4 v5,-1
    const/4 v6,-1
    const v7,0x7fffffff
    :loop
    if-ge v1,v3,:select
    aget v8,v2,v1
    if-ltz v8,:next
    if-gt v8,p2,:future
    if-lt v8,v5,:next
    move v5,v8
    move v4,v1
    goto :next
    :future
    if-ge v8,v7,:next
    move v7,v8
    move v6,v1
    :next
    add-int/lit8 v1,v1,1
    goto :loop
    :select
    if-ltz v4,:first
    goto :show
    :first
    move v4,v6
    if-ltz v4,:hide
    :gap
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I
    move-result v0
    const/4 v1,4
    if-eq v0,v1,:done
    invoke-virtual {p0,v1}, Landroid/view/View;->setVisibility(I)V
    const/4 v0,0
    iput-object v0,p0,Lir/nava/music/NavaLyricsView;->shown:Ljava/lang/String;
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    goto :done
    :show
    aget-object v1,v0,v4
    if-eqz v1,:gap
    invoke-virtual {v1}, Ljava/lang/String;->trim()Ljava/lang/String;
    move-result-object v0
    invoke-virtual {v0}, Ljava/lang/String;->isEmpty()Z
    move-result v0
    if-nez v0,:gap
    iget-object v0,p0,Lir/nava/music/NavaLyricsView;->shown:Ljava/lang/String;
    invoke-static {v0,v1}, Landroid/text/TextUtils;->equals(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z
    move-result v0
    if-nez v0,:visible
    iput-object v1,p0,Lir/nava/music/NavaLyricsView;->shown:Ljava/lang/String;
    invoke-virtual {p0,v1}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :visible
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I
    move-result v0
    if-eqz v0,:done
    const/4 v0,0
    invoke-virtual {p0,v0}, Landroid/view/View;->setVisibility(I)V
    goto :done
    :hide
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I
    move-result v0
    const/16 v1,8
    if-eq v0,v1,:done
    invoke-virtual {p0,v1}, Landroid/view/View;->setVisibility(I)V
    const/4 v0,0
    iput-object v0,p0,Lir/nava/music/NavaLyricsView;->shown:Ljava/lang/String;
    invoke-virtual {p0,v0}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :done
    return-void
.end method
