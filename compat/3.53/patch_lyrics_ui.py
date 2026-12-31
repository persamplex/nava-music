from pathlib import Path
import re,sys,shutil
d=Path(sys.argv[1])/'smali/ir/nava/music'
p=d/'MainActivity.smali'; s=p.read_text()
def one(s,a,b):
 assert s.count(a)==1, a
 return s.replace(a,b)
s=one(s,'.field private npArt:Landroid/widget/ImageView;', '.field private npArt:Landroid/widget/ImageView;\n\n.field private lyricsView:Lir/nava/music/NavaLyricsView;')
a='''    invoke-direct/range {v0 .. v5}, Lir/nava/music/MainActivity;->put(Landroid/widget/LinearLayout;Landroid/view/View;IIF)V

    .line 3771'''
b='''    invoke-direct/range {v0 .. v5}, Lir/nava/music/MainActivity;->put(Landroid/widget/LinearLayout;Landroid/view/View;IIF)V

    new-instance v2, Lir/nava/music/NavaLyricsView;

    invoke-direct {v2, v8}, Lir/nava/music/NavaLyricsView;-><init>(Landroid/content/Context;)V

    iput-object v2, v8, Lir/nava/music/MainActivity;->lyricsView:Lir/nava/music/NavaLyricsView;

    move-object v0, v8

    move-object v1, v13

    check-cast v1, Landroid/widget/LinearLayout;

    const/4 v3, -0x1

    const/16 v4, 0x48

    const/4 v5, 0x0

    invoke-direct/range {v0 .. v5}, Lir/nava/music/MainActivity;->put(Landroid/widget/LinearLayout;Landroid/view/View;IIF)V

    .line 3771'''
s=one(s,a,b)
s=one(s,'.method private final refreshPlayerUi()V\n    .locals 19\n', '''.method private final refreshPlayerUi()V
    .locals 19

    move-object/from16 v0,p0

    invoke-direct {v0}, Lir/nava/music/MainActivity;->refreshLyricsImmediately()V
''')
s+=''' 
.method private final refreshLyricsImmediately()V
    .locals 2
    sget-object v0,Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;
    invoke-virtual {v0},Lir/nava/music/PlayerService$Companion;->pendingSeekMs()I
    move-result v1
    if-gez v1,:update
    invoke-virtual {v0},Lir/nava/music/PlayerService$Companion;->positionMs()I
    move-result v1
    :update
    invoke-virtual {p0,v1},Lir/nava/music/MainActivity;->updateLyrics(I)V
    return-void
.end method

.method public final updateLyrics(I)V
    .locals 3
    iget-object v0,p0,Lir/nava/music/MainActivity;->lyricsView:Lir/nava/music/NavaLyricsView;
    if-eqz v0,:done
    sget-object v1,Lir/nava/music/PlayerService;->Companion:Lir/nava/music/PlayerService$Companion;
    invoke-virtual {v1},Lir/nava/music/PlayerService$Companion;->getCurrent()Lir/nava/music/Track;
    move-result-object v1
    const/4 v2,0
    if-eqz v1,:update
    invoke-virtual {v1},Lir/nava/music/Track;->getKey()Ljava/lang/String;
    move-result-object v2
    :update
    invoke-virtual {v0,v2,p1},Lir/nava/music/NavaLyricsView;->update(Ljava/lang/String;I)V
    :done
    return-void
.end method
'''
p.write_text(s)
p=d/'MainActivity$tick$1.smali'; s=p.read_text()
a='''    .local v3, "pos":I
    iget-object v4, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;'''
b='''    .local v3, "pos":I
    iget-object v4, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;

    invoke-virtual {v4, v3}, Lir/nava/music/MainActivity;->updateLyrics(I)V

    iget-object v4, p0, Lir/nava/music/MainActivity$tick$1;->this$0:Lir/nava/music/MainActivity;'''
p.write_text(one(s,a,b))
shutil.copyfile(Path(__file__).with_name('NavaLyricsView.smali'),d/'NavaLyricsView.smali')
