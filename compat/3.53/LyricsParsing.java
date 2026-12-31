package ir.nava.music;
import java.util.*;
import java.util.regex.*;
import java.io.*;
import java.nio.charset.*;
import java.text.Normalizer;
final class LyricsParsing {
 static final int MAX_TEXT=131072, MAX_TAG=524288, MAX_LINES=2000;
 static final class Result {
   final int[] times; final String[] lines;
   Result(int[] t,String[] l){times=t;lines=l;}
   boolean synced(){return times.length>0&&times[0]>=0;}
 }
 static final Pattern TIMED=Pattern.compile("\\[(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?:[.,](\\d{1,3}))?\\]");
 static final Pattern OFFSET=Pattern.compile("(?i)\\[offset:([+-]?\\d+)\\]");
 static final Pattern META=Pattern.compile("(?i)^\\[(?:ar|al|ti|au|by|offset|length|re|ve|la):.*\\]$");
 static Result parse(String input,long duration) {
   if(input==null||input.isEmpty()||input.length()>MAX_TEXT)return null;
   String text=input.replace("\uFEFF","").replace("\r","");
   int offset=0; Matcher off=OFFSET.matcher(text); if(off.find())try{offset=Integer.parseInt(off.group(1));}catch(Exception ignored){}
   ArrayList<String> plain=new ArrayList<>(); TreeMap<Integer,List<String>> timed=new TreeMap<>();
   int count=0;
   for(String row:text.split("\n",-1)){
     if(row.length()>4096)continue;
     Matcher m=TIMED.matcher(row); ArrayList<Integer> stamps=new ArrayList<>(); int last=0;
     while(m.find()){
       try{
         int h=m.group(1)==null?0:Integer.parseInt(m.group(1));int min=Integer.parseInt(m.group(2));int sec=Integer.parseInt(m.group(3));
         if(sec>=60||h>10)continue;
         String frac=m.group(4);int ms=frac==null?0:Integer.parseInt((frac+"000").substring(0,3));
         long t=Math.max(0L,((long)h*3600+min*60+sec)*1000+ms+offset);
         if(t<=Integer.MAX_VALUE && (duration<=0||t<=duration+5000L))stamps.add((int)t);
         last=m.end();
       }catch(Exception ignored){}
     }
     if(!stamps.isEmpty()){
       String line=row.substring(last).trim();
       for(int t:stamps){if(++count>MAX_LINES)break;timed.computeIfAbsent(t,k->new ArrayList<>()).add(line);}
     }else if(last==0&&!row.trim().isEmpty()&&!META.matcher(row.trim()).matches()&&plain.size()<MAX_LINES){
       plain.add(row.trim());
     }
   }
   if(!timed.isEmpty()){
      ArrayList<Integer> t=new ArrayList<>();ArrayList<String> l=new ArrayList<>();
      for(Map.Entry<Integer,List<String>> e:timed.entrySet())for(String line:e.getValue()){t.add(e.getKey());l.add(line);}
      int[] ts=new int[t.size()];for(int i=0;i<ts.length;i++)ts[i]=t.get(i);
      return new Result(ts,l.toArray(new String[0]));
   }
   if(plain.isEmpty())return null;
   int[] ts=new int[plain.size()];Arrays.fill(ts,-1);
   return new Result(ts,plain.toArray(new String[0]));
 }
 static String decodeText(byte[] b) throws IOException {
   if(b.length>MAX_TEXT)throw new IOException("large text");
   if(b.length>=2&&((b[0]&255)==255&&(b[1]&255)==254||(b[0]&255)==254&&(b[1]&255)==255))return new String(b,StandardCharsets.UTF_16);
   return new String(b,StandardCharsets.UTF_8);
 }
 static byte[] readBounded(InputStream in,int limit)throws IOException{
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
   while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("limit");out.write(buf,0,n);}return out.toByteArray();
 }
 static byte[] readExact(InputStream in,int size)throws IOException{
   if(size<0||size>MAX_TAG)throw new IOException("size");byte[] b=new byte[size];int p=0;while(p<size){int n=in.read(b,p,size-p);if(n<0)throw new EOFException();p+=n;}return b;
 }
 static int syncsafe(byte[] b,int p){int x=0;for(int i=0;i<4;i++){if((b[p+i]&0x80)!=0)return -1;x=x<<7|(b[p+i]&127);}return x;}
 static int be(byte[] b,int p){return (b[p]&255)<<24|(b[p+1]&255)<<16|(b[p+2]&255)<<8|(b[p+3]&255);}
 static int le(byte[] b,int p){return (b[p]&255)|(b[p+1]&255)<<8|(b[p+2]&255)<<16|(b[p+3]&255)<<24;}
 static int endText(byte[] b,int start,int end,int enc){
   if(enc==1||enc==2){for(int p=start;p+1<end;p+=2)if(b[p]==0&&b[p+1]==0)return p;return -1;}
   for(int p=start;p<end;p++)if(b[p]==0)return p;return -1;
 }
 static Charset charset(int enc){return enc==0?StandardCharsets.ISO_8859_1:enc==1?StandardCharsets.UTF_16:enc==2?StandardCharsets.UTF_16BE:StandardCharsets.UTF_8;}
 static String field(byte[] b,int a,int z,int enc){return new String(b,a,z-a,charset(enc)).replace("\uFEFF","").trim();}
 static Result embedded(InputStream in,long duration)throws IOException{
   byte[] first=readExact(in,4);
   if(first[0]=='f'&&first[1]=='L'&&first[2]=='a'&&first[3]=='C')return flac(in,duration);
   if(first[0]!='I'||first[1]!='D'||first[2]!='3')return null;
   int ver=first[3]&255;if(ver!=3&&ver!=4)return null;
   byte[] hdr=readExact(in,6);int flags=hdr[1]&255;
   // Do not interpret compressed/unsynchronized metadata or encrypted frames.
   if((flags&0xC0)!=0)return null;
   int size=syncsafe(hdr,2);if(size<=0||size>MAX_TAG)return null;
   byte[] b=readExact(in,size);Result plain=null;
   for(int p=0;p+10<=b.length;){
     String id=new String(b,p,4,StandardCharsets.US_ASCII);
     if(!id.matches("[A-Z0-9]{4}"))break;
     int n=ver==4?syncsafe(b,p+4):be(b,p+4);int frameFlags=b[p+9]&255;
     p+=10;if(n<0||n>b.length-p)break;int end=p+n;
     if(n<4||frameFlags!=0){p=end;continue;}
     int enc=b[p]&255;if(enc>3){p=end;continue;}int terminator=(enc==1||enc==2)?2:1;
     if(id.equals("USLT")){
       int desc=endText(b,p+4,end,enc);
       if(desc>=0){Result r=parse(field(b,desc+terminator,end,enc),duration);if(r!=null&&r.synced())return r;if(r!=null)plain=r;}
     }else if(id.equals("SYLT")&&n>=7&&(b[p+4]&255)==2){ // milliseconds only
       int desc=endText(b,p+6,end,enc); if(desc>=0){
         int q=desc+terminator; StringBuilder lrc=new StringBuilder();
         while(q<end&&lrc.length()<MAX_TEXT){
           int a=endText(b,q,end,enc);if(a<0||a+terminator+4>end)break;
           String line=field(b,q,a,enc);q=a+terminator;int ts=be(b,q);q+=4;
           if(ts>=0)lrc.append(String.format(Locale.ROOT,"[%d:%02d.%03d]%s\n",ts/60000,ts/1000%60,ts%1000,line.replace('\n',' ')));
         }
         Result r=parse(lrc.toString(),duration);if(r!=null&&r.synced())return r;
       }
     }
     p=end;
   }
   return plain;
 }
 static Result flac(InputStream in,long duration)throws IOException{
   int remaining=MAX_TAG;Result plain=null;
   while(remaining>=4){
     byte[] hdr=readExact(in,4);remaining-=4;int n=(hdr[1]&255)<<16|(hdr[2]&255)<<8|(hdr[3]&255);
     if(n>remaining)return plain;byte[] b=readExact(in,n);remaining-=n;
     if((hdr[0]&127)==4&&n>=8){
       int vendor=le(b,0);if(vendor<0||vendor>n-8)return plain;
       int p=4+vendor,c=le(b,p);p+=4;
       for(int i=0;i<c&&i<10000&&p+4<=n;i++){
         int len=le(b,p);p+=4;if(len<0||len>n-p)break;
         if(len<=MAX_TEXT){
           String v=new String(b,p,len,StandardCharsets.UTF_8);int eq=v.indexOf('=');
           if(eq>0&&Arrays.asList("LYRICS","SYNCEDLYRICS","UNSYNCEDLYRICS").contains(v.substring(0,eq).toUpperCase(Locale.ROOT))){
             Result r=parse(v.substring(eq+1),duration);if(r!=null&&r.synced())return r;if(r!=null)plain=r;
           }
         }p+=len;
       }
     }
     if((hdr[0]&128)!=0)break;
   }
   return plain;
 }
 static String normalize(String s){
    if(s==null)return "";
    s=Normalizer.normalize(s,Normalizer.Form.NFKD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replace('ي','ی').replace('ى','ی').replace('ك','ک').replace('آ','ا');
    StringBuilder b=new StringBuilder();for(char ch:s.toCharArray()){int digit=Character.digit(ch,10);if(digit>=0)b.append(digit);else if(Character.isLetter(ch))b.append(ch);}
    return b.toString();
 }
 static String roman(String s){
   String fa="ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی";String[] en={"a","b","p","t","s","j","ch","h","kh","d","z","r","z","zh","s","sh","s","z","t","z","a","gh","f","gh","k","g","l","m","n","v","h","i"};
   StringBuilder b=new StringBuilder();for(char c:s.replace('آ','ا').replace('ي','ی').replace('ك','ک').toCharArray()){int i=fa.indexOf(c);b.append(i>=0?en[i]:String.valueOf(c));}return b.toString();
 }
 static boolean exactTitle(String local,String remote){
    String a=normalize(local),b=normalize(remote);if(a.isEmpty()||b.isEmpty())return false;
    if(a.equals(b))return true;
    if(local.matches(".*[\\p{InArabic}].*")&&!remote.matches(".*[\\p{InArabic}].*"))return normalize(roman(local)).equals(b);
    if(remote.matches(".*[\\p{InArabic}].*")&&!local.matches(".*[\\p{InArabic}].*"))return normalize(roman(remote)).equals(a);
    return false;
 }
}
