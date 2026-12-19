package wordecho;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import com.google.gson.*;
import static wordecho.Config.G;

final class WebUsers {
 record User(String id,String username,String role,String passwordHash,boolean active,String player,long createdAt){
  boolean admin(){return role.equals("admin");}
  boolean writable(){return !role.equals("readonly");}
  JsonObject view(){var o=G.toJsonTree(this).getAsJsonObject();o.remove("passwordHash");return o;}
 }
 final Path file;
 volatile List<User> list=List.of();
 static final SecureRandom random=new SecureRandom();
 static final Set<String> roles=Set.of("admin","user","readonly");
 WebUsers(Path dir)throws Exception{
  file=dir.resolve("web-users.json");
  if(Files.exists(file)){
   list=List.of(G.fromJson(Files.readString(file),User[].class));
   if(list.isEmpty()||list.stream().anyMatch(u->u.id==null||!u.id.matches("[a-f0-9-]{36}")))throw new IllegalStateException("web-users.json");
  }
 }
 static boolean valid(String n){return n!=null&&n.matches("[\\p{L}\\p{N}_-]{3,32}");}
 User find(String name){return list.stream().filter(u->u.username.equalsIgnoreCase(name)).findFirst().orElse(null);}
 User get(String id){return list.stream().filter(u->u.id.equals(id)).findFirst().orElse(null);}
 synchronized User create(String name,String role,String password)throws Exception{
  Config.checkArg(valid(name)&&find(name)==null&&roles.contains(role)&&password.length()>=8&&password.length()<=256,"account");
  User u=new User(UUID.randomUUID().toString(),name,role,hash(password),true,"",System.currentTimeMillis());
  change(null,u);return u;
 }
 synchronized void change(User before,User after)throws Exception{
  var next=new ArrayList<>(list);
  if(before!=null)Config.checkArg(next.remove(before),"stale");
  if(after!=null){
   Config.checkArg(roles.contains(after.role)&&(after.player.isEmpty()||after.player.matches("[\\p{L}\\p{N}_.-]{1,32}")&&next.stream().noneMatch(u->u.player.equalsIgnoreCase(after.player))),"binding");
   next.add(after);
  }
  Config.checkArg(next.stream().anyMatch(u->u.admin()&&u.active),"last admin");
  WebConfig.write(file,WebConfig.G.toJson(next));list=List.copyOf(next);
 }
 static String hash(String password)throws Exception{
  Config.checkArg(password.length()>=8&&password.length()<=256,"password");
  byte[] salt=new byte[16];random.nextBytes(salt);var encoder=Base64.getEncoder();
  return "600000$"+encoder.encodeToString(salt)+"$"+encoder.encodeToString(derive(password,salt,600000));
 }
 static boolean verify(String password,String hash)throws Exception{
  if(password.length()>256)return false;
  var parts=hash.split("\\$");var dec=Base64.getDecoder();
  return MessageDigest.isEqual(dec.decode(parts[2]),derive(password,dec.decode(parts[1]),Integer.parseInt(parts[0])));
 }
 static byte[] derive(String password,byte[] salt,int iterations)throws Exception{
  var spec=new PBEKeySpec(password.toCharArray(),salt,iterations,256);
  try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}
 }
}
