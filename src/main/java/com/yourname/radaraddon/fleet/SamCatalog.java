package com.yourname.radaraddon.fleet;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Canonical server geometry cannot be changed by a client's resource pack. */
public final class SamCatalog {
 private static final Map<String,SamSpec> SPECS=load();
 private SamCatalog(){}
 private static Map<String,SamSpec> load(){
  try(InputStream in=SamCatalog.class.getResourceAsStream("/assets/radaraddon/sam_models/catalog.json")){
   if(in==null)throw new IOException("SAM launch geometry is missing");
   JsonObject j=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
   Map<String,SamSpec> out=new HashMap<>();j.entrySet().forEach(e->out.put(e.getKey(),new SamSpec(e.getValue().getAsJsonObject())));return Map.copyOf(out);
  }catch(IOException ex){throw new IllegalStateException("Cannot load SAM launch geometry",ex);}
 }
 public static SamSpec get(String id){return Objects.requireNonNull(SPECS.get(id),id);}
 public static SamSpec get(FleetLauncherKind kind){return get(kind.id);}
 public static String model(FleetRound round){return switch(round){
  case S400_40N6->"s400_missile_40n6";case S400_48N6->"s400_missile_48n6";case S400_9M96E2->"s400_missile_9m96e2";
  case PAC2->"patriot_missile_pac2";case PAC3_MSE->"patriot_missile_pac3_mse";
  default->throw new IllegalArgumentException("Not a SAM art model: "+round);
 };}
}
