package wordecho;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;

record WebConfig(boolean enabled,String bind,int port,int singleplayerFallbackPort,int sessionMinutes,
 String initialAdminUsername,String initialAdminPassword,boolean registration,boolean shareGamePort,
 int historyDays,List<String> summaryFields,List<String> allowedApiBases){
 static final Gson G=new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
 static WebConfig defaults(){
  return new WebConfig(true,"0.0.0.0",-1,40001,720,"schoolserve","123456",true,true,30,
   List.of("版本","世界天数","难度","人数上限","维度","在线","服务器说明","历史统计"),
   List.of("https://api.deepseek.com","https://api.openai.com/v1"));
 }
 static WebConfig parse(JsonObject data){
  var d=G.toJsonTree(defaults()).getAsJsonObject();d.remove("initialAdminPassword");
  data.entrySet().forEach(e->d.add(e.getKey(),e.getValue()));
  var c=G.fromJson(d,WebConfig.class);
  Config.checkArg(c.bind!=null&&!c.bind.isBlank()&&(c.port==-1||c.port>0&&c.port<=65535)&&c.singleplayerFallbackPort>0&&c.singleplayerFallbackPort<=65535,"port");
  Config.checkArg(c.sessionMinutes>=1&&c.sessionMinutes<=10080&&c.historyDays>=1&&c.historyDays<=3650&&c.summaryFields!=null&&c.allowedApiBases!=null,"settings");
  Config.checkArg(WebUsers.valid(c.initialAdminUsername),"admin");
  for(String url:c.allowedApiBases)Config.checkArg(url.matches("https?://[^\\s?#@]+"),"url");
  return c;
 }
 static WebConfig load(Path dir)throws Exception{
  Files.createDirectories(dir);Path file=dir.resolve("web.json");
  if(!Files.exists(file)){
   var c=defaults();if(Files.exists(dir.resolve("web-users.json")))c=parse(c.view());c.save(dir);
  }
  return parse(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
 }
 JsonObject view(){var d=G.toJsonTree(this).getAsJsonObject();d.remove("initialAdminPassword");return d;}
 void save(Path dir)throws Exception{write(dir.resolve("web.json"),G.toJson(this));}
 static void write(Path file,String data)throws Exception{
  Files.createDirectories(file.getParent());var tmp=Files.createTempFile(file.getParent(),"wm-",".tmp");
  try{Files.writeString(tmp,data);try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
   catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}}
  finally{Files.deleteIfExists(tmp);}
 }
}
