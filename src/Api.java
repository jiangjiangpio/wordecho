package wordecho;
import com.google.gson.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.io.*;
import static wordecho.Config.G;
final class Api {
 static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
 record Reply(String text,long usage,int status){}
 static String str(JsonObject o,String k){return o.has(k)&&o.get(k).isJsonPrimitive()?o.get(k).getAsString():"";}
 static Reply parse(String raw,boolean stream){
  var text=new StringBuilder();long tokens=0;
  for(String line:stream?raw.lines().filter(l->l.startsWith("data:")).map(l->l.substring(5).trim()).toList():List.of(raw)){
   if(line.isBlank()||line.equals("[DONE]"))continue;
   var j=JsonParser.parseString(line).getAsJsonObject();
   if(j.has("error")&&!j.get("error").isJsonNull())throw new IllegalArgumentException();
   if(str(j,"type").equals("response.output_text.delta")) text.append(str(j,"delta"));
   if(j.has("response")&&j.get("response").isJsonObject())j=j.getAsJsonObject("response");
   if(j.has("choices")&&!j.getAsJsonArray("choices").isEmpty()){
    var c=j.getAsJsonArray("choices").get(0).getAsJsonObject();
    if(c.has("delta")||c.has("message"))text.append(str(c.getAsJsonObject(c.has("delta")?"delta":"message"),"content"));
   }
   if(text.isEmpty()&&j.has("output"))for(var v:j.getAsJsonArray("output")){
    var o=v.getAsJsonObject();
    if(o.has("content"))for(var z:o.getAsJsonArray("content"))if(str(z.getAsJsonObject(),"type").equals("output_text"))text.append(str(z.getAsJsonObject(),"text"));
   }
   if(j.has("usage")&&j.get("usage").isJsonObject())tokens=j.getAsJsonObject("usage").get("total_tokens").getAsLong();
  }
  if(text.toString().isBlank())throw new IllegalArgumentException();
  return new Reply(text.toString().strip(),tokens,200);
 }
 static Reply send(Config.Provider p,String key,String system,String input)throws Exception{
  boolean resp=p.protocol().equals("responses");
  String endpoint=p.baseUrl().replaceAll("/+$","");
  if(!endpoint.endsWith("/responses")&&!endpoint.endsWith("/chat/completions"))endpoint+=resp?"/responses":"/chat/completions";
  var j=new JsonObject();
  j.addProperty("model",p.model());j.addProperty("stream",p.stream());
  if(p.temperature()>=0)j.addProperty("temperature",p.temperature());
  if(p.topP()>0)j.addProperty("top_p",p.topP());
  if(resp){j.addProperty("instructions",system);j.addProperty("input",input);j.addProperty("max_output_tokens",p.maxOutput());j.addProperty("store",false);}
  else{
   j.add("messages",G.toJsonTree(List.of(Map.of("role","system","content",system),Map.of("role","user","content",input))));
   j.addProperty(p.protocol().equals("deepseek")?"max_tokens":"max_completion_tokens",p.maxOutput());
   if(p.stream())j.add("stream_options",G.toJsonTree(Map.of("include_usage",true)));
  }
  boolean deep=p.protocol().equals("deepseek")||p.model().startsWith("deepseek");
  if(p.effort()!=null&&!p.effort().isBlank()){
   if(resp)j.add("reasoning",G.toJsonTree(Map.of("effort",p.effort())));
   else{
    if(deep)j.add("thinking",G.toJsonTree(Map.of("type",p.effort().equals("none")?"disabled":"enabled")));
    if(!deep||!p.effort().equals("none"))j.addProperty("reasoning_effort",p.effort());
   }
  }
  if(p.web()){
   if(deep||resp)j.add("tools",G.toJsonTree(List.of(Map.of("type",deep?"deepseek_web_search":"web_search"))));
   else j.add("web_search_options",new JsonObject());
  }
  p.extra().entrySet().forEach(e->{if(e.getValue().isJsonNull())j.remove(e.getKey());else j.add(e.getKey(),e.getValue());});
  var req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(p.timeout())).header("Content-Type","application/json");
  if(!key.isBlank())req.header("Authorization","Bearer "+key);
  p.headers().forEach((k,v)->req.setHeader(k,v.replace("{key}",key)));
  var result=HTTP.send(req.POST(HttpRequest.BodyPublishers.ofString(j.toString())).build(),HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8));
  int s=result.statusCode();
  if(s==429||s>=500)throw new IOException("HTTP "+s);
  if(s/100!=2)throw new IllegalStateException("HTTP "+s);
  try{
   var reply=parse(result.body(),p.stream());
   return new Reply(reply.text(),reply.usage(),s);
  }catch(RuntimeException ex){throw new IllegalArgumentException("HTTP "+s);}
 }
}
