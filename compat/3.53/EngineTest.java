package ir.nava.music;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
public class EngineTest {
 static void ck(boolean x){if(!x)throw new AssertionError();}
 static byte[] id3(String frame,byte[] body)throws Exception{
   ByteArrayOutputStream f=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(f);
   d.write(frame.getBytes(StandardCharsets.US_ASCII));d.writeInt(body.length);d.writeShort(0);d.write(body);
   ByteArrayOutputStream all=new ByteArrayOutputStream();all.write(new byte[]{'I','D','3',3,0,0});int size=f.size();
   all.write(new byte[]{(byte)(size>>21&127),(byte)(size>>14&127),(byte)(size>>7&127),(byte)(size&127)});all.write(f.toByteArray());return all.toByteArray();
 }
 static Track t(String key,String title,String artist,long ms){return new Track(){
   public String getKey(){return key;} public String getUri(){return "file:///synthetic/"+key;}
   public String getTitle(){return title;}public String getArtist(){return artist;}public long getDurationMs(){return ms;}
 };}
 public static void main(String[] args)throws Exception{
   LyricsParsing.Result r=LyricsParsing.parse("[ar:Test]\n[offset:-500]\n[00:01.00]alpha\n[00:02.00]\n[00:03.50][00:05.00]beta",10000);
   ck(r.synced()&&Arrays.equals(r.times,new int[]{500,1500,3000,4500}));
   ck(Arrays.equals(r.lines,new String[]{"alpha","","beta","beta"}));
   r=LyricsParsing.parse("[offset:+250]\n[00:01]a\n[00:02.5]b",10000);ck(Arrays.equals(r.times,new int[]{1250,2750}));
   r=LyricsParsing.parse("[00:00.2]a\n[offset:-500]",10000);ck(r.times[0]==0);
   r=LyricsParsing.parse("two lines\nuntimed",10000);ck(!r.synced()&&Arrays.equals(r.times,new int[]{-1,-1}));
   r=LyricsParsing.parse("[00:02]b\n[00:01]a",10000);ck(r.times[0]==1000&&r.lines[0].equals("a"));
   ByteArrayOutputStream body=new ByteArrayOutputStream();body.write(new byte[]{3,'e','n','g',0});body.write("synthetic plain".getBytes(StandardCharsets.UTF_8));
   r=LyricsParsing.embedded(new ByteArrayInputStream(id3("USLT",body.toByteArray())),10000);ck(!r.synced()&&r.lines[0].equals("synthetic plain"));
   body.reset();DataOutputStream sy=new DataOutputStream(body);sy.write(new byte[]{3,'e','n','g',2,1,0});sy.write("a".getBytes(StandardCharsets.UTF_8));sy.writeByte(0);sy.writeInt(1000);sy.writeByte(0);sy.writeInt(2000);
   r=LyricsParsing.embedded(new ByteArrayInputStream(id3("SYLT",body.toByteArray())),10000);ck(r.synced()&&r.times[1]==2000&&r.lines[1].isEmpty());
   ck(LyricsParsing.exactTitle("کلام ۱۲","كلام 12"));ck(!LyricsParsing.exactTitle("Song","Song Remix"));
   Track a=t("a","Title","Artist",120000),b=t("b","Second","B",100000),c=t("c","Third","C",100000),d=t("d","Fourth","D",100000);
   ck(LyricsEngine.match(a,new LyricsEngine.Candidate("title","ARTIST",121000,"synthetic")));
   ck(!LyricsEngine.match(a,new LyricsEngine.Candidate("title","Other",120000,"synthetic")));
   ck(!LyricsEngine.match(a,new LyricsEngine.Candidate("title","Artist",125000,"synthetic")));
   ck(!LyricsEngine.match(a,new LyricsEngine.Candidate("title remix","Artist",120000,"synthetic")));
   ck(LyricsEngine.plan(b,Arrays.asList(a,b,c,d),1).equals(Arrays.asList(b,c,a)));
   ck(LyricsEngine.plan(d,Arrays.asList(a,b,c,d),3).equals(Arrays.asList(d,c)));
   ck(LyricsEngine.plan(a,Arrays.asList(a,a,c),0).equals(Arrays.asList(a)));
   try{new LyricsEngine.AuthorizedJsonProvider(new java.net.URI("https://example.com/lyrics"),false);throw new AssertionError();}catch(SecurityException expected){}
   System.out.println("PASS 18 parser/identity/priority/authorization checks with synthetic fixtures; no provider requests");
 }
}
