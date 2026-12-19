package wordecho;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.entity.event.v1.*;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.command.*;
import net.minecraft.registry.Registries;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.text.Text;
import com.mojang.brigadier.arguments.StringArgumentType;
import static net.minecraft.server.command.CommandManager.*;
import static wordecho.Config.*;
import wordecho.Brain.Job;
import java.nio.file.*;
import java.util.*;
public class WordEcho implements ModInitializer {
 public static volatile MinecraftServer server;
 static volatile WebServer web;
 static final Path dir=FabricLoader.getInstance().getConfigDir().resolve("wordecho");
 static final Path legacyDir=FabricLoader.getInstance().getConfigDir().resolve("worldmind");
 static Path stateDir;
 static Journal journal;
 static volatile WebConfig policy=WebConfig.defaults();
 static Mind main;
 static boolean mute,paused;
 static final Map<String,Mind> minds=new HashMap<>(),players=new HashMap<>();
 static Mind route(ServerPlayerEntity p){return p==null?main:players.getOrDefault(name(p).toLowerCase(Locale.ROOT),main);}
 public static void event(ServerPlayerEntity p,String type,String detail,int count){
  if(server==null||!server.isOnThread()||paused)return;
  Mind m=route(p);if(m!=null)m.event(p,type,detail,count);
 }
 static void remove(String id){
  Mind m=minds.remove(id);if(m==null)return;
  players.values().removeIf(v->v==m);m.close();if(main==m)main=null;
 }
 static Path folder(String id){return id.equals("server")?dir:dir.resolve("users").resolve(id);}
 static void apply(String id,String player,Config cfg,Map<String,String> keys)throws Exception{
  boolean global=id.equals("server");
  if(!global&&player.isEmpty()){remove(id);return;}
  var mind=minds.get(id);
  if(mind==null){mind=new Mind(id,global?stateDir:stateDir.resolve("users").resolve(id),journal);minds.put(id,mind);}
  if(global)main=mind;
  else {players.values().remove(mind);players.put(player.toLowerCase(Locale.ROOT),mind);}
  mind.apply(cfg,keys);
 }
 static Map<String,String> keys(Path root)throws Exception{
  Path file=root.resolve("keys.json");
  if(!Files.exists(file))Files.writeString(file,"{\"DEEPSEEK_API_KEY\":\"\",\"OPENAI_API_KEY\":\"\"}");
  Map<String,String> keys=G.fromJson(Files.readString(file),new com.google.gson.reflect.TypeToken<Map<String,String>>(){}.getType());return Map.copyOf(keys);
 }
 static String load(){
  try{
   migrate(dir,legacyDir);
   var cfg=Config.load(dir);apply("server","",cfg,keys(dir));paused=false;
   return "WordEcho 已加载 "+cfg.rules().size()+" 条规则";
  }catch(Exception e){return "WordEcho 加载失败，检查 config.json、keys.json 和 memory.json："+e.getClass().getSimpleName();}
 }
 public static String item(ItemStack s){return Registries.ITEM.getId(s.getItem()).toString();}
 static String dim(ServerPlayerEntity p){return p.getEntityWorld().getRegistryKey().getValue().toString();}
 static String name(ServerPlayerEntity p){return p.getGameProfile().name();}
 public void onInitialize(){
  ServerLifecycleEvents.SERVER_STARTED.register(s->{
   server=s;stateDir=s.isDedicated()?dir:s.getSavePath(WorldSavePath.ROOT).resolve("wordecho");
   migrate(stateDir,s.getSavePath(WorldSavePath.ROOT).resolve("worldmind"));
   migrate(dir,legacyDir);
   journal=new Journal(stateDir.resolve("history"));web=new WebServer(s);web.reloadSettings();System.out.println(load());web.start();
  });
  ServerLifecycleEvents.SERVER_STOPPING.register(s->{
   if(server!=s)return;
   if(web!=null)web.stop();web=null;server=null;
   minds.values().forEach(Mind::close);players.clear();minds.clear();main=null;mute=false;paused=false;journal.close();
  });
  ServerTickEvents.END_SERVER_TICK.register(s->{
   if(server!=s)return;
   if(s.getTicks()%20==0)web.tick();
   if(!paused)for(Mind m:minds.values())if(m.enabled)m.tick(s);
  });
  ServerPlayConnectionEvents.JOIN.register((h,b,s)->{if(main!=null)main.summarize();event(h.player,"join","",1);});
  ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{minds.values().forEach(m->m.samples.remove(h.player.getUuid()));event(h.player,"leave","",1);});
  ServerPlayerEvents.AFTER_RESPAWN.register((o,p,a)->{minds.values().forEach(m->m.samples.remove(p.getUuid()));event(p,"respawn","",1);});
  ServerLivingEntityEvents.AFTER_DEATH.register((v,d)->{
   if(v instanceof ServerPlayerEntity p)event(p,"death",d.getName()+" "+d.getDeathMessage(p).getString(),1);
   if(d.getAttacker() instanceof ServerPlayerEntity p)event(p,v instanceof ServerPlayerEntity?"pvp":"kill",v.getName().getString(),1);
  });
  ServerLivingEntityEvents.AFTER_DAMAGE.register((v,d,b,a,blocked)->{if(v instanceof ServerPlayerEntity p&&!blocked)event(p,"damage",d.getName(),Math.round(a));});
  ServerMessageEvents.CHAT_MESSAGE.register((msg,p,params)->{
   Mind m=route(p);if(m!=null&&!paused)m.chat(p,msg.getContent().getString());
  });
  PlayerBlockBreakEvents.AFTER.register((w,u,pos,state,e)->{if(u instanceof ServerPlayerEntity p)event(p,"break",Registries.BLOCK.getId(state.getBlock()).toString(),1);});
  UseItemCallback.EVENT.register((u,w,h)->{if(u instanceof ServerPlayerEntity p)event(p,"use",item(p.getStackInHand(h)),1);return ActionResult.PASS;});
  UseBlockCallback.EVENT.register((u,w,h,b)->{if(u instanceof ServerPlayerEntity p)event(p,"interact",Registries.BLOCK.getId(w.getBlockState(b.getBlockPos()).getBlock()).toString(),1);return ActionResult.PASS;});
  UseEntityCallback.EVENT.register((u,w,h,v,b)->{if(u instanceof ServerPlayerEntity p)event(p,"entity",v.getName().getString(),1);return ActionResult.PASS;});
  AttackEntityCallback.EVENT.register((u,w,h,v,b)->{if(u instanceof ServerPlayerEntity p)event(p,"attack",v.getName().getString(),1);return ActionResult.PASS;});
  CommandRegistrationCallback.EVENT.register((d,a,e)->{
   var cmd=literal("wm").executes(x->admin(x.getSource(),"help")).then(literal("help").executes(x->admin(x.getSource(),"help")))
    .then(literal("talk").then(argument("内容",StringArgumentType.greedyString()).executes(x->{
     var player=x.getSource().getPlayerOrThrow();var mind=route(player);
     if(paused||mind==null||!mind.enabled)return say(x.getSource(),"AI 未启用");
     event(player,"talk",Brain.clip(StringArgumentType.getString(x,"内容"),500),1);return 1;
    })));
   for(String op:"status reload enable disable mute unmute events stats memory forget test".split(" "))
    cmd.then(literal(op).requires(WordEcho::canManage).executes(x->admin(x.getSource(),op)));
   d.register(cmd);
   d.register(literal("wordecho").redirect(cmd.build()));
  });
 }
 static void migrate(Path target,Path legacy){
  try{
   if(!Files.isDirectory(legacy)||Files.isSymbolicLink(legacy))return;
   Files.createDirectories(target);
   try(var paths=Files.walk(legacy)){
    for(Path source:paths.filter(Files::isRegularFile).toList()){
     Path relative=legacy.relativize(source),destination=target.resolve(relative);
     if(!Files.exists(destination)){
      Files.createDirectories(destination.getParent());
      Files.copy(source,destination);
     }
    }
   }
   System.out.println("[WordEcho] 已兼容旧版 WorldMind 配置："+legacy);
  }catch(Exception e){System.err.println("[WordEcho] 旧版配置迁移失败："+e.getClass().getSimpleName());}
 }
 static boolean canManage(ServerCommandSource s){
  if(CommandManager.<ServerCommandSource>requirePermissionLevel(GAMEMASTERS_CHECK).test(s))return true;
  var current=s.getServer();
  if(current==null||current.isDedicated())return false;
  var host=current.getHostProfile();
  var player=s.getPlayer();
  return host!=null&&player!=null&&host.id().equals(player.getUuid());
 }
 static int say(ServerCommandSource s,String msg){s.sendFeedback(()->Text.literal(msg),false);return 1;}
 static int admin(ServerCommandSource s,String op){
  if(op.equals("help"))return say(s,"/wm talk <内容> | status reload enable disable mute unmute events stats memory forget test");
  if(op.equals("reload")){web.reloadSettings();String r=load();web.reloadMinds();web.restartSoon();return say(s,r+" · Web 将重新加载");}
  if(main==null)return say(s,"请检查配置并 reload");
  var cfg=main.cfg;var brain=main.brain;var history=main.history;var keys=main.keys;
  boolean enabled=main.enabled&&!paused;
  switch(op){
   case "enable","disable"->{paused=op.equals("disable");main.enabled=!paused;enabled=!paused;for(var m:minds.values()){m.queue.clear();m.pending.clear();}}
   case "mute","unmute"->mute=op.equals("mute");
   case "forget"->{history.clear();brain.clear();return say(s,"已安排清空记忆");}
   case "events"->{return say(s,String.join("\n",history.reversed().stream().limit(6).toList()));}
   case "test"->{
    if(!enabled||brain.busy)return say(s,"未启用或正在请求");
    var r=new Rule("test","test",true,100,100,0,"","self","ai","只回复 OK",false,null);
    brain.submit(cfg,new Job(System.currentTimeMillis(),100,null,Map.of("player","Server"),r,cfg.active(),true),List.of(),keys,v->{
     if(server==s.getServer())s.getServer().execute(()->{
      if(server==s.getServer())say(s,v==null?"测试失败：检查密钥、预算和日志":"API 正常："+v);
     });
    });
    return say(s,"正在测试 API");
   }
  }
  return say(s,"WordEcho enabled="+enabled+" mute="+mute+" queue="+main.queue.size()+" | "+brain.stats);
 }
}
