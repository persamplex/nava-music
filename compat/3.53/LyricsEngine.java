package ir.nava.music;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import org.json.*;
/** Default: only the user's local embedded metadata and accessible sidecars.
 * No automatic external lyric-provider content is enabled in this release. */
public final class LyricsEngine {
 private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nava-lyrics");t.setDaemon(true);return t;});
 private static final Object LOCK=new Object();
 private static List<Track> desired=Collections.emptyList();
 private static Context app;
 private static long generation;
 private static boolean worker;
 private static String signature="";
 private static final long NEGATIVE_TTL=10*60*1000L, POSITIVE_TTL=30L*24*3600*1000L;
 private static final int MAX_FILES=512;
 private static volatile Provider authorizedProvider=null;
 private LyricsEngine(){}
 /** Optional provider injection requires explicit user/rights-holder authorization.
  * No call site enables this; never install an unverified provider.
  */
 interface Provider { Candidate lookup(String title,String artist,long durationMs)throws Exception; }
 static final class Candidate {
   final String title,artist,text; final long duration;
   Candidate(String t,String a,long d,String x){title=t;artist=a;duration=d;text=x;}
 }
 static void configureAuthorizedProvider(Provider p,boolean authorized){if(p!=null&&!authorized)throw new SecurityException();authorizedProvider=p;}
 /** Generic direct HTTPS adapter, only constructed after rights authorization.
  * Contract: response JSON title/artist/durationMs/lyrics, no redirects.
  */
 static final class AuthorizedJsonProvider implements Provider {
   final URI endpoint;
   AuthorizedJsonProvider(URI u,boolean authorized){
     if(!authorized||u==null||!"https".equals(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||u.getRawQuery()!=null||u.getRawFragment()!=null)throw new SecurityException();
     endpoint=u;
   }
   public Candidate lookup(String title,String artist,long duration)throws Exception{
     String q="?title="+URLEncoder.encode(title,"UTF-8")+"&artist="+URLEncoder.encode(artist,"UTF-8")+"&durationMs="+duration;
     HttpURLConnection c=(HttpURLConnection)new URL(endpoint.toASCIIString()+q).openConnection();
     c.setInstanceFollowRedirects(false);c.setConnectTimeout(3000);c.setReadTimeout(4000);c.setRequestProperty("Accept","application/json");
     try{if(c.getResponseCode()!=200)return null;try(InputStream in=c.getInputStream()){
       JSONObject o=new JSONObject(new String(LyricsParsing.readBounded(in,LyricsParsing.MAX_TEXT),StandardCharsets.UTF_8));
       return new Candidate(o.optString("title"),o.optString("artist"),o.optLong("durationMs",-1),o.optString("lyrics"));}}
     finally{c.disconnect();}
   }
 }
 /** Called only at the service's current-track transition. The list is
  * captured as exactly current,next,previous; no library-wide traversal. */
 public static void requestQueue(Context context,Track current,List<Track> queue,int index){
   if(context==null||current==null)return;
   List<Track> next=plan(current,queue,index);
   synchronized(LOCK){
      StringBuilder sb=new StringBuilder();
      for(Track t:next)sb.append(fingerprint(t)).append('|');
      String sig=sb.toString();
      if(worker&&sig.equals(signature))return;
      app=context.getApplicationContext();if(app==null)app=context;
      desired=next;signature=sig;generation++;
      if(!worker){worker=true;IO.execute(LyricsEngine::drain);}
   }
 }
 static List<Track> plan(Track current,List<Track> queue,int index){
   if(current==null)return Collections.emptyList();
   ArrayList<Track> next=new ArrayList<>(3);next.add(current);
   if(queue!=null&&index>=0&&index<queue.size()){
     if(index+1<queue.size())next.add(queue.get(index+1));
     if(index>0)next.add(queue.get(index-1));
   }
   LinkedHashMap<String,Track> unique=new LinkedHashMap<>();for(Track t:next)if(t!=null&&!unique.containsKey(fingerprint(t)))unique.put(fingerprint(t),t);
   return new ArrayList<>(unique.values());
 }
 private static void drain(){
   long g=-1;int i=0;
   for(;;){
     Track t;Context c;
     synchronized(LOCK){
       if(g!=generation){g=generation;i=0;}
       if(i>=desired.size()){worker=false;return;}
       t=desired.get(i++);c=app;
     }
     LyricsParsing.Result result=load(c,t);
     synchronized(LOCK){
       // Late result may update persistent cache but never publish under a
       // different track key or displace the new priority queue.
       boolean stillWanted=false;for(Track wanted:desired)if(fingerprint(wanted).equals(fingerprint(t))){stillWanted=true;break;}
       if(stillWanted){
         try{NavaLyricsView.put(t.getKey(),result==null?new int[0]:result.times,result==null?new String[0]:result.lines);}catch(RuntimeException ignored){}
       }
     }
   }
 }
 private static String fingerprint(Track t){return t.getKey()+"|"+t.getDateModifiedSec()+"|"+t.getDurationMs()+"|"+t.getUri();}
 private static String hash(String raw)throws Exception{
   byte[] b=MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
   StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();
 }
 private static File dir(Context c){File d=new File(c.getNoBackupFilesDir(),"nava_lyrics_v1");d.mkdirs();return d;}
 private static final class Cache {final boolean hit;final LyricsParsing.Result result;Cache(boolean h,LyricsParsing.Result r){hit=h;result=r;}}
 private static Cache read(File f)throws Exception{
   if(!f.isFile()||f.length()>512*1024)return new Cache(false,null);
   try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
     long expires=in.readLong();if(expires<System.currentTimeMillis()){f.delete();return new Cache(false,null);}
     int n=in.readInt();if(n==0)return new Cache(true,null);if(n<0||n>LyricsParsing.MAX_LINES)return new Cache(false,null);
     int[] time=new int[n];String[] lines=new String[n];for(int i=0;i<n;i++){time[i]=in.readInt();lines[i]=in.readUTF();}
     return new Cache(true,new LyricsParsing.Result(time,lines));
   }
 }
 private static void write(File f,LyricsParsing.Result r)throws Exception{
   File tmp=new File(f.getParentFile(),f.getName()+".tmp");
   try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){
     out.writeLong(System.currentTimeMillis()+(r==null?NEGATIVE_TTL:POSITIVE_TTL));out.writeInt(r==null?0:r.lines.length);
     if(r!=null)for(int i=0;i<r.lines.length;i++){out.writeInt(r.times[i]);out.writeUTF(r.lines[i]);}
   }
   if(!tmp.renameTo(f)){tmp.delete();return;}
   File[] files=f.getParentFile().listFiles((x,n)->n.endsWith(".bin"));
   if(files!=null){Arrays.sort(files,Comparator.comparingLong(File::lastModified));long size=0;for(File x:files)size+=x.length();
     for(int i=0;i<files.length&&(files.length-i>MAX_FILES||size>16L*1024*1024);i++){long len=files[i].length();if(files[i].delete())size-=len;}}
 }
 private static LyricsParsing.Result load(Context c,Track t){
   long start=SystemClock.elapsedRealtime();String outcome="miss",source="none";LyricsParsing.Result result=null;File file=null;
   try{
     file=new File(dir(c),hash(fingerprint(t))+".bin");
     Cache cache;try{cache=read(file);}catch(Exception e){file.delete();cache=new Cache(false,null);}
     if(cache.hit){source="cache";outcome=cache.result==null?"negative_hit":"cache_hit";return cache.result;}
     if(!t.isPreview()){
       result=sidecar(c,t);if(result!=null)source="sidecar";
       if(result==null||!result.synced()){
         LyricsParsing.Result candidate=embedded(c,t);
         if(candidate!=null&&(result==null||candidate.synced())){result=candidate;source="embedded";}
       }
     }
     Provider provider=authorizedProvider;
     if(result==null&&provider!=null){
       result=authorizedLookup(provider,t);if(result!=null)source="authorized_provider";
     }
     outcome=result==null?"miss":result.synced()?"synced":"plain";
     try{write(file,result);}catch(Exception ignored){}
     return result;
   }catch(Exception e){outcome="error";return null;}
   finally{
     try{Telemetry.INSTANCE.log("lyrics_lookup",new JSONObject().put("outcome",outcome).put("source",source).put("ms",Math.max(0,SystemClock.elapsedRealtime()-start)));}catch(Exception ignored){}
   }
 }
 private static LyricsParsing.Result sidecar(Context c,Track t){
   try{
     Uri u=Uri.parse(t.getUri());String path=null;
     if("file".equals(u.getScheme()))path=u.getPath();
     else if("content".equals(u.getScheme())){
       try(Cursor cur=c.getContentResolver().query(u,new String[]{"_data"},null,null,null)){if(cur!=null&&cur.moveToFirst())path=cur.getString(0);}
     }
     if(path==null)return null;File audio=new File(path);File parent=audio.getParentFile();String filename=audio.getName();int dot=filename.lastIndexOf('.');if(parent==null||dot<=0)return null;
     String stem=filename.substring(0,dot);
     for(String ext:new String[]{".lrc",".LRC",".txt"}){
       File f=new File(parent,stem+ext);if(!f.isFile()||!f.canRead()||f.length()>LyricsParsing.MAX_TEXT)continue;
       try(InputStream in=new FileInputStream(f)){LyricsParsing.Result r=LyricsParsing.parse(LyricsParsing.decodeText(LyricsParsing.readBounded(in,LyricsParsing.MAX_TEXT)),t.getDurationMs());if(r!=null)return r;}
     }
   }catch(Exception ignored){}
   return null;
 }
 private static LyricsParsing.Result embedded(Context c,Track t){
   try{
     Uri u=Uri.parse(t.getUri());
     // Never open a remote URL, including previews or protected catalogue audio.
     if(!"content".equals(u.getScheme())&&!"file".equals(u.getScheme()))return null;
     try(InputStream in=c.getContentResolver().openInputStream(u)){if(in!=null)return LyricsParsing.embedded(in,t.getDurationMs());}
   }catch(Exception ignored){}
   return null;
 }
 private static LyricsParsing.Result authorizedLookup(Provider provider,Track t)throws Exception{
   LinkedHashSet<String> titles=new LinkedHashSet<>();titles.add(t.getTitle().trim());
   String roman=LyricsParsing.roman(t.getTitle()).trim();if(!roman.equals(t.getTitle()))titles.add(roman);
   LinkedHashSet<String> artists=new LinkedHashSet<>(ArtistNames.INSTANCE.portraitCatalogNames(t.getArtist()));artists.add(t.getArtist());
   ArrayList<String> titleList=new ArrayList<>(titles),artistList=new ArrayList<>(artists);
   if(titleList.isEmpty()||artistList.isEmpty())return null;
   ArrayList<String[]> variants=new ArrayList<>();variants.add(new String[]{titleList.get(0),artistList.get(0)});
   if(titleList.size()>1)variants.add(new String[]{titleList.get(1),artistList.get(0)});
   for(int i=1;i<artistList.size()&&variants.size()<3;i++)variants.add(new String[]{titleList.get(0),artistList.get(i)});
   for(String[] variant:variants){
     if(variant[0].isEmpty()||variant[1].isEmpty())continue;
     Candidate candidate=provider.lookup(variant[0],variant[1],t.getDurationMs());
     if(candidate!=null&&match(t,candidate)){LyricsParsing.Result r=LyricsParsing.parse(candidate.text,t.getDurationMs());if(r!=null)return r;}
   }return null;
 }
 static boolean match(Track t,Candidate c){
   String artist=LyricsParsing.normalize(t.getArtist());
   return t.getDurationMs()>0&&c.duration>0&&Math.abs(t.getDurationMs()-c.duration)<=2000L&&
      LyricsParsing.exactTitle(t.getTitle(),c.title)&&!Arrays.asList("","نامشخص","unknown","variousartists").contains(artist)&&
      ArtistNames.INSTANCE.credits(t.getArtist()).equals(ArtistNames.INSTANCE.credits(c.artist));
 }
}
