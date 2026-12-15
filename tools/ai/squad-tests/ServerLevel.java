package net.minecraft.server.level;
import java.util.*;
public class ServerLevel {
 public long tick=1;
 public final Map<UUID,Object> all=new HashMap<>();
 public Object getEntity(UUID id){return all.get(id);}
 public long getGameTime(){return tick;}
}
