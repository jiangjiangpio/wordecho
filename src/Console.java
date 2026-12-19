package wordecho;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.text.Text;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.util.*;
import java.io.*;

final class Console implements CommandOutput {
 final StringBuilder lines=new StringBuilder();
 Boolean success;
 int result;
 public void sendMessage(Text text){if(lines.length()<4096)lines.append(Brain.clip(text.getString(),4096)).append('\n');}
 public boolean shouldReceiveFeedback(){return true;}
 public boolean shouldTrackOutput(){return true;}
 public boolean shouldBroadcastConsoleToOps(){return false;}
 static String clean(String line){
  if(line.matches("(?is).*(password|passwd|authorization|api.?key|wmsession|bearer |access.?token|(?:^|[ /])(?:login|register) |sk-[a-z0-9_-]{8,}).*"))return "[敏感内容已隐藏]";
  return Brain.clip(line,4096);
 }
 static List<String> tail(){
  Path file=FabricLoader.getInstance().getGameDir().resolve("logs/latest.log");
  if(!Files.isRegularFile(file)||Files.isSymbolicLink(file))return List.of("暂无 logs/latest.log");
  try(var input=new RandomAccessFile(file.toFile(),"r")){
   long len=input.length();var data=new byte[(int)Math.min(65536,len)];input.seek(len-data.length);input.readFully(data);
   var rows=new String(data,java.nio.charset.StandardCharsets.UTF_8).lines().skip(len>data.length?1:0).toList();
   return rows.subList(Math.max(0,rows.size()-100),rows.size()).stream().map(Console::clean).toList();
  }catch(IOException e){return List.of("日志暂不可读");}
 }
 static Object run(MinecraftServer game,String user,String command,Journal log){
  Console out=new Console();String cmd=command.startsWith("/")?command.substring(1):command;
  var source=game.getCommandSource().withOutput(out).withReturnValueConsumer((ok,value)->{out.success=ok;out.result=value;});
  try{game.getCommandManager().parseAndExecute(source,cmd);}
  catch(Exception e){out.success=false;out.lines.append(e.getClass().getSimpleName());}
  String result=(out.success==null?"没有返回码":out.success?"成功 · "+out.result:"失败 · "+out.result)+"\n"+clean(out.lines.toString().strip());
  log.add("server","command",user+" > "+clean(cmd)+"\n"+result);
  return Map.of("result",result);
 }
}
