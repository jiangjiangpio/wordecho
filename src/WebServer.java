package wordecho;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;
import wordecho.WebUsers.User;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static wordecho.Config.G;
import static wordecho.WordEcho.*;

final class WebServer {
 static final int LIMIT=524288;
 final MinecraftServer game;
 final Journal history=journal;
 volatile WebConfig config;
 volatile WebUsers users;
 volatile boolean shared,running;
 volatile int actualPort;
 volatile InetAddress bound;
 volatile long restartAt;
 volatile int gamePort;
 HttpServer http;
 volatile ExecutorService pool;
 record Session(String id,long until){}
 final Map<String,Session> sessions=new ConcurrentHashMap<>();
 final Map<InetAddress,Integer> attempts=new ConcurrentHashMap<>();
 long reset;
 WebServer(MinecraftServer game){this.game=game;}
 void reloadSettings(){
  try{
   var next=WebConfig.load(dir);var accounts=new WebUsers(dir);
   if(accounts.list.isEmpty()&&(next.initialAdminPassword()==null||next.initialAdminPassword().isBlank()))throw new IllegalArgumentException("initialAdminPassword");
   if(!accounts.list.isEmpty()&&next.initialAdminPassword()!=null){next=WebConfig.parse(next.view());next.save(dir);}
   users=accounts;setPolicy(next);
  }catch(Exception e){System.err.println("[WordEcho] Web 配置或账号文件无效，保留原设置："+e.getClass().getSimpleName());}
 }
 void setPolicy(WebConfig next){
  config=next;policy=next;history.days=next.historyDays();history.cleaned=null;history.prune();
 }
 void start(){
  if(config==null)return;
  reloadMinds();
  listen();
 }
 void reloadMinds(){
  if(config==null)return;
  for(var id:new ArrayList<>(minds.keySet()))if(!id.equals("server")&&users.get(id)==null)remove(id);
  for(var u:users.list)activate(u);
 }
 void activate(User u){
  if(!u.active()||u.player().isEmpty()){remove(u.id());return;}
  try{var root=folder(u.id());var cfg=Config.load(root);allowed(cfg);apply(u.id(),u.player(),cfg,keys(root));}
  catch(Exception e){remove(u.id());history.add(u.id(),"action","个人配置加载失败，请检查接口许可或配置文件");}
 }
 void allowed(Config cfg){
  for(var p:cfg.providers().values()){
   if(!config.allowedApiBases().contains(p.baseUrl())&&!p.baseUrl().equals("https://example.invalid/v1"))throw fail(400,"此接口地址未获管理员许可：请在 Web 设置中添加完整 Base URL");
  }
 }
 void listen(){
  gamePort=game.getServerPort();if(!config.enabled())return;
  boolean share=config.port()==-1&&gamePort>0&&config.shareGamePort();
  actualPort=config.port()>0?config.port():gamePort>0?gamePort+(share?0:1):config.singleplayerFallbackPort();
  try{
   bound=InetAddress.getByName(config.bind());
   if(!share){
    if(actualPort==gamePort)throw new BindException("与游戏端口重复，请使用 -1 共用");
    http=HttpServer.create(new InetSocketAddress(bound,actualPort),32);
   }
   pool=new ThreadPoolExecutor(4,8,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),Thread.ofPlatform().daemon().name("WordEcho-Web-",0).factory());
   if(http!=null){http.createContext("/",ex->{
    try(ex){
     byte[] data=ex.getRequestBody().readNBytes(LIMIT+1);
     var h=ex.getRequestHeaders();
     var res=data.length>LIMIT?reply(413,Map.of("error","请求过大")):handle(new Request(ex.getRequestMethod(),ex.getRequestURI(),h.getFirst("Cookie"),h.getFirst("X-WordEcho"),ex.getRemoteAddress().getAddress(),new String(data,StandardCharsets.UTF_8)));
     res.headers.forEach(ex.getResponseHeaders()::set);ex.sendResponseHeaders(res.status,res.bytes.length);ex.getResponseBody().write(res.bytes);
    }
   });http.setExecutor(pool);http.start();}
   running=true;shared=share;
   System.out.println("[WordEcho] Web "+(share?"共用游戏端口":"独立监听")+" http://"+config.bind()+":"+actualPort);
  }catch(Exception e){stop();System.err.println("[WordEcho] Web 启动失败 "+config.bind()+":"+actualPort+" · "+(e instanceof BindException?"端口冲突":"监听配置错误")+" "+e.getMessage());}
 }
 void stop(){
  running=false;shared=false;if(http!=null){http.stop(0);http=null;}if(pool!=null)pool.shutdownNow();sessions.clear();
 }
 void restartSoon(){restartAt=System.currentTimeMillis()+850;}
 void tick(){
  if(config==null)return;
  long now=System.currentTimeMillis();
  if(now>reset){attempts.clear();reset=now+60000;sessions.values().removeIf(s->s.until<now);history.prune();}
  if(restartAt>0&&now>=restartAt){restartAt=0;stop();listen();}
  else if(config.port()==-1&&game.getServerPort()!=gamePort){stop();listen();}
 }
 record Request(String method,URI uri,String cookie,String marker,InetAddress remote,String text){
  String token(){if(cookie!=null)for(String kv:cookie.split(";"))if(kv.strip().startsWith("WMSESSION="))return kv.strip().substring(10);return "";}
  String param(String key){String q=uri.getRawQuery();if(q!=null)for(String part:q.split("&"))if(part.startsWith(key+"="))return URLDecoder.decode(part.substring(key.length()+1),StandardCharsets.UTF_8);return "";}
  JsonObject body(){return text.isBlank()?new JsonObject():JsonParser.parseString(text).getAsJsonObject();}
 }
 record Reply(int status,byte[] bytes,Map<String,String> headers){}
 Reply reply(int code,Object obj){
  boolean html=obj instanceof String;var headers=new HashMap<String,String>();
  headers.put("Content-Type",(html?"text/html":"application/json")+"; charset=utf-8");headers.put("Cache-Control","no-store");headers.put("X-Content-Type-Options","nosniff");
  headers.put("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; img-src data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
  return new Reply(code,(html?(String)obj:G.toJson(obj)).getBytes(StandardCharsets.UTF_8),headers);
 }
 static class Problem extends RuntimeException{int code;Problem(int code,String msg){super(msg);this.code=code;}}
 static Problem fail(int code,String msg){return new Problem(code,msg);}
 static String str(JsonObject o,String key){return o.has(key)&&o.get(key).isJsonPrimitive()?o.get(key).getAsString():"";}
 static void require(boolean ok){if(!ok)throw fail(403,"没有该操作权限");}
 <T>T onGame(Callable<T> action)throws Exception{
  var job=new FutureTask<>(()->{if(server!=game||!running)throw fail(503,"服务器已停止");return action.call();});game.execute(job);
  try{return job.get(12,TimeUnit.SECONDS);}catch(TimeoutException e){job.cancel(false);throw fail(504,"游戏线程繁忙，请检查历史后再操作");}
  catch(ExecutionException e){if(e.getCause() instanceof Exception cause)throw cause;throw e;}
 }
 User current(Request req){var s=sessions.get(req.token());if(s==null||s.until<System.currentTimeMillis())return null;var u=users.get(s.id);return u!=null&&u.active()?u:null;}
 Reply handle(Request req){
  try{
   if(!running)throw fail(503,"Web 正在重启");
   String path=req.uri.getPath();var actor=current(req);
   if(path.equals("/")||path.equals("/index.html")){
    try(var in=getClass().getResourceAsStream(actor==null?"/login.html":"/web.html")){return reply(200,new String(in.readAllBytes(),StandardCharsets.UTF_8));}
   }
   if(!path.startsWith("/api/"))throw fail(404,"页面不存在");
   require("1".equals(req.marker));String op=path.substring(5);
   if(op.equals("login")||op.equals("register"))return auth(req,op);
   if(actor==null)throw fail(401,"登录已过期");
   if(op.equals("logout")){sessions.remove(req.token());var r=reply(200,Map.of("ok",true));r.headers.put("Set-Cookie","WMSESSION=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict");return r;}
   return reply(200,api(req,actor,op));
  }catch(Problem e){return reply(e.code,Map.of("error",e.getMessage()));}
  catch(IllegalArgumentException|JsonParseException|NullPointerException|IllegalStateException|StackOverflowError e){return reply(400,Map.of("error","格式、范围或引用错误，请检查设置"));}
  catch(Exception e){System.err.println("[WordEcho] Web 请求失败："+e.getClass().getSimpleName());return reply(500,Map.of("error","操作失败，请检查文件权限和服务日志"));}
 }
 synchronized Reply auth(Request req,String op)throws Exception{
  require(req.method.equals("POST"));
  if(attempts.merge(req.remote,1,Integer::sum)>15)throw fail(429,"请求过于频繁，请一分钟后重试");
  var b=req.body();String name=str(b,"username").strip(),password=str(b,"password");
  if(op.equals("register")){
   if(!config.registration()||users.list.isEmpty())throw fail(403,"注册未开放或管理员尚未初始化");
   if(users.list.size()>=500)throw fail(403,"用户数已达上限");
   User created=users.create(name,"user",password);history.add(created.id(),"account",name+" 注册账号");return reply(200,created.view());
  }
  User u=users.find(name);
  if(users.list.isEmpty()&&name.equalsIgnoreCase(config.initialAdminUsername())&&password.equals(config.initialAdminPassword())){
   if(password.equals("123456")&&!req.remote.isLoopbackAddress())throw fail(403,"默认密码仅限服务器本机首次登录；远程部署请先在 web.json 自定义初始密码");
   String next=str(b,"change");
   if(next.length()<8||next.equals(password))throw fail(409,"首次登录需设置不同的新密码（至少 8 位）");
   u=users.create(config.initialAdminUsername(),"admin",next);
   var cleared=WebConfig.parse(config.view());cleared.save(dir);setPolicy(cleared);
  }else if(u==null||!u.active()||!WebUsers.verify(password,u.passwordHash()))throw fail(401,"用户名或密码错误，或账号已停用");
  String token=UUID.randomUUID().toString();sessions.remove(req.token());sessions.put(token,new Session(u.id(),System.currentTimeMillis()+config.sessionMinutes()*60000L));
  var r=reply(200,u.view());r.headers.put("Set-Cookie","WMSESSION="+token+"; Path=/; HttpOnly; SameSite=Strict");history.add(u.id(),"account",name+" 登录");return r;
 }
 String target(Request req,User actor){
  String id=req.param("owner");if(id.isEmpty())id=actor.admin()?"server":actor.id();
  require(actor.admin()||id.equals(actor.id()));if(!id.equals("server")&&users.get(id)==null)throw fail(404,"工作区不存在");return id;
 }
 Object api(Request req,User actor,String op)throws Exception{
  String id=target(req,actor);boolean global=id.equals("server"),get=req.method.equals("GET");
  var b=req.body();
  if(op.equals("me"))return actor.view();
  if(op.equals("password")){
   require(req.method.equals("POST")&&WebUsers.verify(str(b,"old"),actor.passwordHash()));
   String hash=WebUsers.hash(str(b,"password"));
   users.change(actor,new User(actor.id(),actor.username(),actor.role(),hash,true,actor.player(),actor.createdAt()));
   sessions.values().removeIf(s->s.id.equals(actor.id()));return Map.of("ok",true);
  }
  if(!get)require(actor.writable());
  switch(op){
   case "state":return onGame(()->{
    var m=minds.get(id);var data=new JsonObject();data.addProperty("port",actualPort);data.addProperty("shared",shared);
    data.addProperty("player",global?"服务器":users.get(id).player());data.addProperty("enabled",m!=null&&m.enabled&&!paused);
    data.addProperty("busy",m!=null&&m.brain.busy);data.addProperty("queue",m==null?0:m.queue.size()+m.pending.size());
    data.addProperty("stats",m==null?"尚未绑定玩家":m.brain.stats);
    if(actor.admin()){
     data.add("players",G.toJsonTree(game.getPlayerManager().getPlayerList().stream().map(WordEcho::name).toList()));
     data.addProperty("day",1+game.getOverworld().getTimeOfDay()/24000);data.addProperty("weather",game.getOverworld().isThundering()?"雷暴":game.getOverworld().isRaining()?"下雨":"晴");
     data.addProperty("summary",main==null?"":main.brain.summary);
     data.add("tasks",G.toJsonTree(minds.values().stream().map(x->Map.of("id",x.owner,"busy",x.brain.busy,"queue",x.queue.size()+x.pending.size(),"stats",x.brain.stats)).toList()));
    }return data;
   });
   case "config":return workspace(req,actor,id,b);
   case "history":{
    String date=req.param("date");if(!date.isEmpty())LocalDate.parse(date);
    if(get){int page=req.param("page").isEmpty()?0:Integer.parseInt(req.param("page"));Config.checkArg(page>=0&&page<=1000000,"page");
     return history.read(id,date,req.param("types"),req.param("q"),page);}
    require(req.method.equals("DELETE"));history.delete(id,date);history.add("server","audit",actor.username()+" 清除 "+id+" 的记录 "+date);return Map.of("ok",true);
   }
   case "users":{
    require(actor.admin());if(get)return users.list.stream().map(User::view).toList();require(req.method.equals("POST"));
    String action=str(b,"action");
    if(action.equals("create")){
     var u=users.create(str(b,"username").strip(),str(b,"role"),str(b,"password"));history.add("server","audit",actor.username()+" 创建 "+u.username());return u.view();
    }
    return onGame(()->{
     require(current(req)==actor&&actor.admin());var old=users.get(str(b,"id"));require(old!=null);
     boolean delete=action.equals("delete");require(delete||action.equals("update"));
     User next=delete?null:new User(old.id(),old.username(),str(b,"role"),old.passwordHash(),b.get("active").getAsBoolean(),str(b,"player").strip(),old.createdAt());
     require(old!=actor||!delete&&next.admin()&&next.active());
     users.change(old,next);if(old!=actor)sessions.values().removeIf(s->s.id.equals(old.id()));
     remove(old.id());if(!delete)activate(next);
     history.add("server","audit",actor.username()+" · "+action+" · "+old.username());return Map.of("ok",true);
    });
   }
   case "web":{
    require(actor.admin());if(get)return config.view();require(req.method.equals("PUT"));
    b.remove("initialAdminPassword");b.addProperty("initialAdminUsername",config.initialAdminUsername());WebConfig next=WebConfig.parse(b);
    return onGame(()->{
     require(current(req)==actor);var old=config;boolean restart=next.port()!=old.port()||!next.bind().equals(old.bind())||next.singleplayerFallbackPort()!=old.singleplayerFallbackPort()||next.shareGamePort()!=old.shareGamePort()||next.enabled()!=old.enabled();
     next.save(dir);setPolicy(next);if(main!=null)main.summarize();
     if(!old.allowedApiBases().equals(next.allowedApiBases()))for(User u:users.list)activate(u);
     sessions.replaceAll((k,s)->new Session(s.id,Math.min(s.until,System.currentTimeMillis()+next.sessionMinutes()*60000L)));
     history.add("server","audit",actor.username()+" 修改 Web 设置");if(restart||b.has("restart"))restartSoon();return Map.of("restart",restart||b.has("restart"));
    });
   }
   case "terminal":{
    require(actor.admin());
    if(get)return Map.of("logs",Console.tail(),"commands",history.read("server","","command","",0),"calls",history.read(id,"","call","",0));
    require(req.method.equals("POST"));String cmd=str(b,"command").strip();
    Config.checkArg(!cmd.isBlank()&&cmd.length()<=2048&&cmd.lines().count()==1,"command");
    return onGame(()->{require(actor==current(req));return Console.run(game,actor.username(),cmd,history);});
   }
   default:throw fail(404,"未知接口");
  }
 }
 static boolean confidential(String key){return key.toLowerCase(Locale.ROOT).matches(".*(authorization|api[-_]?key|secret|password|cookie|access[-_]?token|credential).*" );}
 static void mask(JsonElement e){
  if(e.isJsonArray()){e.getAsJsonArray().forEach(WebServer::mask);return;}
  if(!e.isJsonObject())return;
  for(var entry:e.getAsJsonObject().entrySet()){
   if(confidential(entry.getKey())&&!entry.getValue().toString().contains("{key}"))entry.setValue(new JsonPrimitive("••••••••"));
   else mask(entry.getValue());
  }
 }
 static void restore(JsonElement current,JsonElement previous){
  if(current==null||previous==null)return;
  if(current.isJsonArray()&&previous.isJsonArray()){
   for(int i=0;i<Math.min(current.getAsJsonArray().size(),previous.getAsJsonArray().size());i++)restore(current.getAsJsonArray().get(i),previous.getAsJsonArray().get(i));
  }
  if(!current.isJsonObject()||!previous.isJsonObject())return;
  for(var entry:current.getAsJsonObject().entrySet()){
   var old=previous.getAsJsonObject().get(entry.getKey());
   if(old!=null&&entry.getValue().isJsonPrimitive()&&entry.getValue().getAsString().equals("••••••••"))entry.setValue(old.deepCopy());
   else restore(entry.getValue(),old);
  }
 }
 synchronized Object workspace(Request req,User actor,String id,JsonObject payload)throws Exception{
  boolean global=id.equals("server");Path root=folder(id);Path file=root.resolve("config.json"),keyfile=root.resolve("keys.json");
  if(!Files.exists(file))Config.load(root);
  String original=Files.readString(file);var previous=JsonParser.parseString(original).getAsJsonObject();
  var secrets=new HashMap<>(keys(root));String revision=UUID.nameUUIDFromBytes(original.getBytes(StandardCharsets.UTF_8)).toString();
  if(req.method.equals("GET")){
   var data=G.toJsonTree(Config.parse(original)).getAsJsonObject();var refs=new HashSet<String>();
   if(!global){data.addProperty("coordinates",false);data.addProperty("serverSummary",false);}
   for(var e:data.getAsJsonObject("providers").entrySet()){
    var p=e.getValue().getAsJsonObject();String ref=str(p,"keyRef");
    if(!secrets.getOrDefault(ref,"").isBlank()||global&&ref.matches("[A-Za-z_][A-Za-z0-9_]*")&&System.getenv(ref)!=null)refs.add(ref);
    for(var h:p.getAsJsonObject("headers").entrySet())if(!h.getValue().getAsString().matches("(?i)(Bearer )?\\{key}"))h.setValue(new JsonPrimitive("••••••••"));
    mask(p.get("extra"));
    String url=str(p,"baseUrl");if(url.contains("?")||url.contains("@"))p.addProperty("baseUrl","••••••••");
   }
   // The editor never receives resolved key material, including legacy literal header values.
   return Map.of("config",data,"keys",refs,"revision",revision);
  }
  require(req.method.equals("PUT")&&current(req)==actor);
  if(!revision.equals(str(payload,"revision")))throw fail(409,"配置已变更，请刷新页面再编辑");
  var data=payload.getAsJsonObject("config");restore(data,previous);
  Config cfg=Config.parse(G.toJson(data));
  if(!global){allowed(cfg);if(cfg.serverSummary()||cfg.coordinates())throw fail(400,"个人 AI 不能读取服务器摘要或坐标");}
  for(var p:cfg.providers().values())if(p.baseUrl().matches(".*[?@#].*"))throw fail(400,"请将鉴权参数放在密钥文件，不要放进 URL");
  if(payload.has("keys"))for(var entry:payload.getAsJsonObject("keys").entrySet()){
   String value=entry.getValue().getAsString();if(value.isBlank())continue;
   Config.checkArg(cfg.providers().values().stream().anyMatch(p->p.keyRef().equals(entry.getKey()))&&value.length()<=4096,"key");secrets.put(entry.getKey(),value);
  }
  String next=WebConfig.G.toJson(cfg),oldKeys=Files.readString(keyfile);
  return onGame(()->{
   require(current(req)==actor);if(!Files.readString(file).equals(original)||!Files.readString(keyfile).equals(oldKeys))throw fail(409,"配置已变更，请刷新后再编辑");
   var u=global?null:users.get(id);if(!global){require(u!=null);allowed(cfg);}
   try{
    WebConfig.write(keyfile,WebConfig.G.toJson(secrets));WebConfig.write(file,next);
    apply(id,global||!u.active()?"":u.player(),cfg,Map.copyOf(secrets));
   }catch(Exception e){WebConfig.write(file,original);WebConfig.write(keyfile,oldKeys);throw e;}
   history.add(id,"config",actor.username()+" 保存 AI 配置");return Map.of("ok",true);
  });
 }
}
