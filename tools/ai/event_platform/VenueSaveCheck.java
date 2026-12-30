package com.yourname.radaraddon.campaign;
import net.minecraft.nbt.CompoundTag;
import com.yourname.radaraddon.campaign.city.CityLandmarks;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
public class VenueSaveCheck {
  public static void main(String[] args) throws Exception {
    for(boolean coastal:new boolean[]{false,true}) {
      for(int x:new int[]{-19992,8,359992}) {
        var plan=CityLandmarks.standalone(x,8,64,coastal);
        int[] counts={0,0,0};
        plan.forEach((i,y,j,id)->{
          if(Math.abs(i-x)>5 || Math.abs(j-8)>5 || y<63 || y>122)throw new AssertionError("footprint");
          if(y==63)counts[0]++;
          if(id.contains("door"))counts[1]++;
          if(!id.endsWith("air"))counts[2]++;
        });
        if(counts[0]<40 || counts[1]!=2 || counts[2]<300)throw new AssertionError("landmark");
        System.out.println("light="+coastal+" x="+x+" base="+counts[0]+" solid="+counts[2]);
      }
    }
    var create=CampaignVenue.class.getDeclaredConstructor(CampaignSavedData.class,TerrainWorldSnapshot.class);
    create.setAccessible(true);
    for(int i=0;i<4;i++){
      var d=new CampaignSavedData();d.enabled=(i&1)!=0;d.paused=(i&2)!=0;d.clock=1234;
      var before=d.save(new CompoundTag());
      d.venue=create.newInstance(d,null);d.enabled=false;d.paused=true;
      var during=d.save(new CompoundTag());
      if(!during.equals(before))throw new AssertionError("changed");
      var restored=CampaignSavedData.load(during);
      if(restored.enabled!=d.venue.enabled||restored.paused!=d.venue.paused||restored.clock!=1234)throw new AssertionError("reload");
    }
    System.out.println("save and reload 4/4");
  }
}
