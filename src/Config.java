package wordecho;
import java.util.*;
import java.nio.file.*;
import com.google.gson.*;
record Config(int schemaVersion,boolean enabled,String prefix,boolean observeChat,boolean coordinates,String blocked,String primary,String fallback,String active,int cooldown,int playerCooldown,int moveDistance,int sampleTicks,int idleSeconds,int mergeSeconds,int queue,int expiry,int context,int history,int keepDays,int memoryLimit,int maxChars,int dailyCalls,long dailyTokens,boolean debug,Map<String,Provider> providers,Map<String,Persona> personas,List<Rule> rules,String keywords,boolean serverSummary,String serverNotes){
 static final Gson G=new GsonBuilder().disableHtmlEscaping().create();
 record Provider(String protocol,String baseUrl,String model,int window,String keyRef,boolean stream,int timeout,int retries,int maxOutput,double temperature,double topP,Map<String,String> headers,JsonObject extra,String effort,boolean web){}
 boolean called(String msg){
  String line=msg.toLowerCase(Locale.ROOT);
  return Arrays.stream((active+","+keywords).split("[,，]")).map(String::strip).anyMatch(k->!k.isBlank()&&line.contains(k.toLowerCase(Locale.ROOT)));
 }
 record Persona(String prompt,String provider,int chance){}
 record Rule(String name,String event,boolean enabled,int priority,int chance,int cooldown,String persona,String scope,String action,String text,boolean remember,Condition when){}
 record Condition(String field,String op,String value,List<Condition> children){
  boolean test(Map<String,String> data){
   String v=data.getOrDefault(field==null?"":field,"");
   return switch(op){
    case "and"->children.stream().allMatch(c->c.test(data));
    case "or"->children.stream().anyMatch(c->c.test(data));
    case "not"->!children.getFirst().test(data);
    case "eq"->v.equalsIgnoreCase(value);
    case "ne"->!v.equalsIgnoreCase(value);
    case "contains"->v.toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT));
    case "gte","lte"-> {try{yield op.equals("gte")?Double.parseDouble(v)>=Double.parseDouble(value):Double.parseDouble(v)<=Double.parseDouble(value);}catch(Exception e){yield false;}}
    default->false;
   };
  }
  void check(int n){
   checkArg(n<16,"when depth");
   if(Set.of("and","or","not").contains(op)){checkArg(!op.equals("not")||children.size()==1,"not");children.forEach(c->c.check(n+1));}
   else checkArg(field!=null&&value!=null&&Set.of("eq","ne","contains","gte","lte").contains(op),"condition");
  }
 }
 static void checkArg(boolean ok,String s){if(!ok)throw new IllegalArgumentException(s);}
 static Config load(Path dir)throws Exception{
  Files.createDirectories(dir);
  Path file=dir.resolve("config.json");
  if(!Files.exists(file))try(var in=Config.class.getResourceAsStream("/default.json")){Files.copy(in,file);}
  return parse(Files.readString(file));
 }
 static Config parse(String json){
  Config c=G.fromJson(json,Config.class);
  checkArg(!c.rules.isEmpty()&&c.rules.size()<=500&&c.personas.size()<=100&&c.providers.size()<=50,"size");
  checkArg(c.keywords!=null&&c.serverNotes!=null,"keywords / serverNotes");
  checkArg(c.schemaVersion==1&&c.providers.containsKey(c.primary)&&(c.fallback.isEmpty()||c.providers.containsKey(c.fallback))&&c.personas.containsKey(c.active),"schema / primary / fallback / active");
  checkArg(!c.prefix.isBlank()&&c.blocked!=null&&c.queue>0&&c.queue<=1000&&c.expiry>0&&c.context>=512&&c.context<=2000000&&c.sampleTicks>=5&&c.moveDistance>0&&c.maxChars>0&&c.maxChars<=2000&&c.history>=0&&c.history<=5000&&c.memoryLimit>=0&&c.memoryLimit<=50000&&c.keepDays>=0&&c.dailyCalls>0&&c.dailyTokens>0&&c.mergeSeconds>=0&&c.cooldown>=0&&c.playerCooldown>=0&&c.idleSeconds>=0,"limits");
  c.providers.forEach((k,p)->checkArg(!k.isBlank()&&Set.of("chat","responses","deepseek").contains(p.protocol)&&p.baseUrl.matches("https?://\\S+")&&!p.model.isBlank()&&p.window>=1024&&p.maxOutput>0&&p.maxOutput<=p.window-512&&p.timeout>0&&p.timeout<=600&&p.retries>=0&&p.retries<=4&&p.headers!=null&&p.extra!=null&&p.keyRef!=null,k));
  c.personas.forEach((k,p)->checkArg(!k.isBlank()&&!p.prompt.isBlank()&&p.chance>=0&&p.chance<=100&&(p.provider.isEmpty()||c.providers.containsKey(p.provider)),k));
  for(Rule r:c.rules){
   checkArg(!r.event.isBlank()&&r.text!=null&&r.chance>=0&&r.chance<=100&&r.cooldown>=0&&(r.persona.isEmpty()||c.personas.containsKey(r.persona))&&Set.of("all","self","world").contains(r.scope)&&Set.of("ai","template","silent").contains(r.action),r.name);
   r.when.check(0);
  }
  c.rules.sort(Comparator.comparingInt(Rule::priority).reversed());
  return c;
 }
}
