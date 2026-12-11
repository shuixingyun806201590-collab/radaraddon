package com.yourname.radaraddon.client.hmd;
import java.util.List;
import com.yourname.radaraddon.network.AirbornePylonSnap;
public final class StoresVisuals {
  public record Group(int id){}
  public static int groupCalls;
  public static List<Group> group(List<AirbornePylonSnap> pylons){groupCalls++;return pylons==null?List.of():pylons.stream().map(p->new Group(p.id())).toList();}
}
