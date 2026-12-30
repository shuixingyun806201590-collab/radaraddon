package com.yourname.radaraddon.campaign.client;
import com.yourname.radaraddon.campaign.*;
import net.minecraft.nbt.CompoundTag;
public class VenueChartCheck {
  public static void main(String[] args) {
    var chart=new CompoundTag();
    int n=OperationGeometry.RELIEF;
    byte[] image=new byte[n*n];
    for(int j=0;j<n;j++)for(int i=0;i<n;i++)image[j*n+i]=(byte)(i<96?1:i>280?6:3);
    chart.putByteArray("image",image);chart.putDouble("w",n);chart.putDouble("h",n);
    var source=XaeroTerrain.chart(chart,XaeroTerrain.NONE);
    var r=new CampaignRegion();
    for(int i=0;i<12;i++){r.x[i]=192+182*Math.sin(i*Math.PI/6);r.z[i]=192+182*Math.cos(i*Math.PI/6);}
    var tag=r.save();tag.putBoolean("venue",true);
    var territory=new XaeroTerritory(tag,source,null);
    var land=territory.land;byte[] mask=land.landOnly();
    int dry=0;
    for(int i=0;i<mask.length;i++)if(mask[i]!=0) {
      dry++;double x=land.x+(i%land.w+.5)*land.step;
      if(x<96||x>280)throw new AssertionError("water colored");
    }
    if(dry<10000||territory.mesh.runs()==0)throw new AssertionError("empty");
    System.out.println("terrain dry="+dry+" runs="+territory.mesh.runs()+" no water");
  }
}
