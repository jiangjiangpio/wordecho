package wordecho;
import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class Verify{
 public static void main(String[] argv)throws Exception{
  var dir=Files.createTempDirectory(Path.of("build"),"verify");
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  var requests=new LinkedBlockingQueue<JsonObject>();
  server.createContext("/",x->{
   var body=JsonParser.parseString(new String(x.getRequestBody().readAllBytes())).getAsJsonObject();
   requests.add(body);
   String out=x.getRequestURI().getPath().equals("/responses")?
    "{\"output\":[{\"content\":[{\"type\":\"output_text\",\"text\":\"你好\"}]}],\"usage\":{\"total_tokens\":81}}":
    "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"secret\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}],\"usage\":{\"total_tokens\":81}}\n\ndata: [DONE]\n";
   x.sendResponseHeaders(200,out.getBytes().length);
   x.getResponseBody().write(out.getBytes());x.close();
  });
  server.start();
  try{
   var file=dir.resolve("config.json");
   var cfg=JsonParser.parseString(Files.readString(Path.of("release/config.json"))).getAsJsonObject();
   for(String protocol:List.of("deepseek","responses","chat")){
    String id=protocol.equals("deepseek")?"DeepSeek":"OpenAI";
    cfg.addProperty("primary",id);
    var p=cfg.getAsJsonObject("providers").getAsJsonObject(id);
    p.addProperty("protocol",protocol);p.addProperty("stream",!protocol.equals("responses"));p.addProperty("web",true);p.addProperty("keyRef","");
    p.addProperty("baseUrl","http://127.0.0.1:"+server.getAddress().getPort());
    Files.writeString(file,cfg.toString());
    var c=Config.load(dir);
    assert c.called("小麦，今天下雨吗")&&c.called("wordecho?")&&!c.called("晚安");
    assert c.rules().stream().anyMatch(r->r.event().equals("chat")&&r.chance()==25&&r.enabled());
    var journal=new Journal(dir.resolve("history"));
    var brain=new Brain(dir,"server",journal);
    var stats=Files.createDirectories(dir.resolve("stats"));
    Files.writeString(stats.resolve("test.json"),"{\"stats\":{\"minecraft:custom\":{\"minecraft:deaths\":42}}}");
    brain.snapshot(new HashMap<>(),stats,true);
    var r=c.rules().stream().filter(a->a.event().equals("death")).findFirst().get();
    var reply=new CompletableFuture<String>();
    brain.submit(c,new Brain.Job(System.currentTimeMillis(),0,null,Map.of("player","Steve","detail","lava"),r,c.active(),false),List.of("test"),Map.of(),reply::complete);
    assert "你好".equals(reply.get(5,TimeUnit.SECONDS));
    JsonObject q=requests.remove();
    assert q.toString().contains("42");
    assert q.toString().contains("low")&&q.toString().contains("web_search");
    if(protocol.equals("deepseek"))assert q.has("thinking")&&q.has("max_tokens")&&q.toString().contains("deepseek_web_search");
    if(protocol.equals("responses"))assert q.has("reasoning")&&q.has("input");
    if(protocol.equals("chat"))assert q.has("messages")&&q.has("max_completion_tokens");
    brain.worker.shutdown();
    var again=new Brain(dir,"server",journal);assert again.state.tokens==again.state.notes.size()*81&&again.state.calls==again.state.notes.size();
    again.worker.shutdown();journal.close();
    System.out.println(protocol+" passed: "+again.stats);
   }
  }finally{server.stop(0);}
 }
}
