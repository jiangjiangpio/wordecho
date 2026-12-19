package wordecho;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.gson.*;
import static wordecho.Config.G;

/** Only the writer thread touches the append path. Readers use bounded reverse pages. */
final class Journal implements AutoCloseable {
 final Path root;
 final ExecutorService writer=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("WordEcho-history").factory());
 volatile int days=30;
 volatile LocalDate cleaned;
 record Recent(String owner,String types){}
 final Map<Recent,List<JsonObject>> recent=Collections.synchronizedMap(new LinkedHashMap<>(128,.75f,true){
  protected boolean removeEldestEntry(Map.Entry<Recent,List<JsonObject>> e){return size()>128;}
 });
 final java.util.concurrent.atomic.AtomicLong changes=new java.util.concurrent.atomic.AtomicLong();
 void invalidate(String id,String type){
  changes.incrementAndGet();
  synchronized(recent){recent.keySet().removeIf(k->k.owner.equals(id)&&(type==null||k.types.isEmpty()||Arrays.asList(k.types.split(",")).contains(type)));}
 }
 Journal(Path path){root=path;}
 void prune(){
  LocalDate now=LocalDate.now();if(now.equals(cleaned))return;cleaned=now;
  writer.execute(()->{
   if(!Files.isDirectory(root))return;
   try(var paths=Files.walk(root,2)){
    for(Path p:paths.filter(f->f.getFileName().toString().matches("[0-9-]{10}\\.jsonl")).toList())
     if(p.getFileName().toString().compareTo(now.minusDays(days-1).toString())<0)Files.deleteIfExists(p);
   }catch(IOException e){System.err.println("[WordEcho] 清理历史失败 "+e.getClass().getSimpleName());}
   finally{changes.incrementAndGet();recent.clear();}
  });
 }
 void add(String id,String type,String detail){write(id,type,detail,new JsonObject());}
 void call(String id,String persona,String model,long start,int status,long tokens,String reason){
  JsonObject row=new JsonObject();row.addProperty("model",model);row.addProperty("persona",persona);row.addProperty("start",start);
  row.addProperty("ms",System.currentTimeMillis()-start);row.addProperty("http",status);row.addProperty("tokens",tokens);row.addProperty("success",reason.isEmpty());
  write(id,"call",reason.isEmpty()?"成功":reason,row);
 }
 void write(String id,String type,String detail,JsonObject row){
  long at=System.currentTimeMillis();if(writer.isShutdown())return;
  writer.execute(()->{
   try{
    row.addProperty("at",at);row.addProperty("user",id);row.addProperty("type",type);row.addProperty("detail",Brain.clip(detail,4096));
    Path d=Files.createDirectories(root.resolve(id));String date=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toString();
    Files.writeString(d.resolve(date+".jsonl"),G.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    invalidate(id,type);
   }catch(Exception e){System.err.println("[WordEcho] 历史写入失败 "+e.getClass().getSimpleName());}
  });
 }
 List<Path> files(String id,String date)throws IOException{
  Path d=root.resolve(id);if(!Files.isDirectory(d))return List.of();
  try(var fs=Files.list(d)){return fs.filter(p->p.getFileName().toString().matches("[0-9-]{10}\\.jsonl")&&(date.isEmpty()||p.getFileName().toString().equals(date+".jsonl")))
   .sorted(Comparator.reverseOrder()).toList();}
 }
 void delete(String id,String date)throws Exception{
  writer.submit(()->{for(Path file:files(id,date))Files.deleteIfExists(file);invalidate(id,null);return true;}).get(10,TimeUnit.SECONDS);
 }
 List<JsonObject> read(String id,String date,String types,String query,int page)throws IOException{
  if(!date.isBlank()||!query.isBlank()||page!=0)return scan(id,date,types,query,page);
  var key=new Recent(id,types);var cached=recent.get(key);if(cached!=null)return cached;
  long before=changes.get();var rows=scan(id,date,types,query,page);
  synchronized(recent){if(changes.get()==before)recent.put(key,rows);}
  return rows;
 }
 List<JsonObject> scan(String id,String date,String types,String query,int page)throws IOException{
  var out=new ArrayList<JsonObject>();int skip=page*30;
  var filter=Arrays.asList(types.split(","));
  for(Path f:files(id,date))try(var file=new RandomAccessFile(f.toFile(),"r")){
   byte[] buf=new byte[65536];long end=file.length();var line=new ByteArrayOutputStream();
   while(end>0){int size=(int)Math.min(end,buf.length);end-=size;file.seek(end);file.readFully(buf,0,size);
    for(int i=size-1;i>=0;i--){
     if(buf[i]!='\n'&&line.size()<131072)line.write(buf[i]);
     if(buf[i]!='\n'&&end+i>0||line.size()==0)continue;
     byte[] data=line.toByteArray();line.reset();
     for(int l=0,r=data.length-1;l<r;l++,r--){byte b=data[l];data[l]=data[r];data[r]=b;}
     String text=new String(data,java.nio.charset.StandardCharsets.UTF_8);
     if(!query.isEmpty()&&!text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
     try{JsonObject o=JsonParser.parseString(text).getAsJsonObject();if(!types.isEmpty()&&!filter.contains(o.get("type").getAsString()))continue;
      if(skip-->0)continue;out.add(o);if(out.size()>30)return out;
     }catch(RuntimeException ignored){}
    }
   }
  }
  return out;
 }
 public void close(){writer.shutdown();try{writer.awaitTermination(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
}
