package org.vox.vad;
import java.util.*;
class RulesTest {
 static void check(boolean test){if(!test)throw new AssertionError();}
 public static void main(String[] a) throws Exception {
  check(!Rules.disableRestriction("eSTREAM4K/SEI400TV/SEI400TV:12/SC/1272:user/release-keys").isEmpty());
  check(Rules.disableRestriction("eSTREAM4K/SEI400TV/SEI400TV:12/SC/1273:user/release-keys").isEmpty());
  check(Rules.disableRestriction(null).isEmpty());
  check(Rules.packageName("android"));check(Rules.packageName("com.vendor.app_2"));check(!Rules.packageName("com.x; reboot"));check(!Rules.packageName("com..x"));
  check(Rules.packages("package:android\r\npackage:com.foo\npackage:com.bad;cmd\nnoise\npackage:com.foo").equals(new TreeSet<>(Arrays.asList("android","com.foo"))));
  check(Rules.sameLan("192.168.1.3",24,"192.168.1.99"));check(!Rules.sameLan("192.168.1.3",24,"192.168.2.99"));check(!Rules.sameLan("192.168.1.3",24,"192.168.1.255"));check(!Rules.sameLan("192.168.1.3",24,"192.168.1.0"));check(!Rules.sameLan("192.168.1.3",24,"192.168.1.3"));check(!Rules.sameLan("100.70.1.3",24,"100.70.1.4"));check(Rules.sameLan("172.16.0.3",23,"172.16.1.99"));check(!Rules.sameLan("172.32.0.3",24,"172.32.0.4"));
  check(Rules.canDisable("com.vendor.promo",true,true,"Recommended",Collections.emptySet()));check(!Rules.canDisable("com.vendor.promo",false,true,"Recommended",Collections.emptySet()));check(!Rules.canDisable("com.vendor.promo",true,false,"Recommended",Collections.emptySet()));check(!Rules.canDisable("com.vendor.promo",true,true,"Unsafe",Collections.emptySet()));check(!Rules.canDisable("com.vendor.promo",true,true,"Recommended",Collections.singleton("com.vendor.promo")));check(!Rules.canDisable("com.android.systemui",true,true,"Recommended",Collections.emptySet()));check(!Rules.canDisable("com.google.android.gms",true,true,"Recommended",Collections.emptySet()));check(!Rules.canDisable("android",true,true,"Recommended",Collections.emptySet()));
  check(Rules.port("5555")==5555);try{Rules.port("65536");throw new AssertionError();}catch(IllegalArgumentException expected){}try{Rules.ipv4("192.168.1.999");throw new AssertionError();}catch(IllegalArgumentException expected){}
  List<String> nearby=Rules.legacyTargets("192.168.1.203",24);
  check(nearby.size()==253&&nearby.contains("192.168.1.106")&&!nearby.contains("192.168.1.203"));
  check(Rules.legacyTargets("192.168.1.203",23).equals(nearby));
  check(Rules.legacyTargets("192.168.1.1",30).equals(Collections.singletonList("192.168.1.2")));
  check(Rules.legacyTargets("192.168.1.1",31).isEmpty());
  check(Rules.legacyTargets("100.89.1.2",24).isEmpty());
  check(Storage.capacity("/dev/block/dm-53 10167132 383328 9636348 4% /data/user/0").startsWith("9.19 GiB"));
  check(Storage.capacity("disk 2048 1024 1024 50% /data").startsWith("1.00 MiB"));
  String tivo=Storage.capacity("/dev/block/data 4363156 2953544 393224 89% /data/user/0");
  check(tivo.startsWith("384.01 MiB available to apps"));
  check(tivo.contains("Data partition: 4.16 GiB total")&&tivo.contains("Used: 2.82 GiB"));
  check(tivo.contains("Reserved / unavailable: 992.57 MiB"));
  check(Storage.capacity("disk 2048 1024 1024 50% /data").contains("Reserved / unavailable: 0.00 B"));
  for(String bad:new String[]{"disk 2048 -1 1024 50% /data","disk 2048 1024 -1 50% /data","disk 2048 1024 2048 50% /data","disk 0 0 0 0% /data"}){
   try{Storage.capacity(bad);throw new AssertionError();}catch(IllegalArgumentException expected){}
  }
  try{Storage.capacity("bad");throw new AssertionError();}catch(IllegalArgumentException expected){}
  check(Storage.caches("Package Names: [\"com.one\",\"com.two\"]\nApp Cache Sizes: [300,500]").get("com.two")==500L);
  check(Storage.caches("Package Names: [\"com.one\"]\nApp Cache Sizes: [300,500]").isEmpty());
  check(Storage.caches("Package Names: [\"com.one\",\"com.two\"]\nCache Sizes: [0,500]\nApp Cache Size: 500").get("com.two")==500L);
  check(Storage.caches("Package Names: [\"com.one\"]\nCache Sizes: [0]").containsKey("com.one"));
  check(Storage.caches("Package Names: [\"com.one\"]\nCache Sizes: [-1]").isEmpty());
  check(Storage.settingsCommand("com.example").endsWith("package:com.example"));
  try{Storage.settingsCommand("com.bad;cmd");throw new AssertionError();}catch(IllegalArgumentException expected){}
  String token="VAD_EXIT_123456";
  String payload="model\r\n"+token+"0\r\n";
  for(int chunk=1;chunk<=payload.length();chunk++){
   final int limit=chunk;
   java.io.ByteArrayInputStream input=new java.io.ByteArrayInputStream(payload.getBytes("UTF-8"));
   check(ShellReply.read(buf->{
    if(input.available()==0)throw new AssertionError("Waited for EOF");
    return input.read(buf,0,limit);
   },token).equals("model"));
  }
  for(String invalid:new String[]{"model\n","model\n"+token+"0","model\n"+token+"1\n","model\n"+token+"z\n"}){
   try{ShellReply.read(new java.io.ByteArrayInputStream(invalid.getBytes("UTF-8"))::read,token);throw new AssertionError();}
   catch(java.io.IOException expected){}
  }
  System.out.println("All policy/parser checks passed");
 }
}
