package com.yourname.radaraddon.campaign.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Identity is optional. districtSites sends only centres and ownership, never a contiguous list of town IDs. */
final class XaeroTownMarker {
    private final int zone,x,z;
    private final boolean held;
    private String brief,full,battleTitle;
    private int id;
    private boolean capital;

    private XaeroTownMarker(int zone,int x,int z,boolean held) {
        this.zone=zone;
        this.x=x;
        this.z=z;
        this.held=held;
    }

    static List<XaeroTownMarker> read(ListTag regions) {
        if (regions==null) return List.of();
        var towns=new ArrayList<XaeroTownMarker>();
        for (int i=0;i<regions.size() && i<4;i++) {
            var region=regions.getCompound(i);
            int[] sites=region.getIntArray("districtSites");
            for (int k=0;k+2<sites.length && k<48;k+=3)
                towns.add(new XaeroTownMarker(region.getInt("id"),sites[k],sites[k+1],sites[k+2]!=0));
        }
        return towns;
    }

    // Match the chart by exact world coordinates. Its ownership flags may predate the live snapshot.
    void chart(ListTag cities) {
        id=-1;
        String name="";
        capital=false;
        for (int i=0;i<cities.size();i++) {
            var city=cities.getCompound(i);
            if (city.getInt("x")!=x || city.getInt("z")!=z) continue;
            id=city.getInt("id");
            capital=city.getBoolean("capital");
            name=city.getString("name").strip();
            if (name.isBlank()) name="城"+id;
            if (capital && !name.startsWith("首都")) name="首都 · "+name;
            break;
        }
        String state=held ? "已占领" : "未占领";
        brief=name.isEmpty() ? state : name;
        String title=name.isEmpty() ? "城镇" : name;
        full=title+" · "+state;
        battleTitle=title+" · 交战中";
    }

    boolean fighting(CompoundTag siege) {
        if (siege==null || siege.getInt("zone")!=zone) return false;
        if (id>=0) return siege.getInt("town")==id;
        // A chart may not have arrived yet. A square at this centre is unambiguous.
        var sectors=siege.getList("sectors",10);
        for (int i=0;i<sectors.size();i++) {
            var r=sectors.getCompound(i);
            if (r.getByte("kind")==0 && r.getInt("x")==x && r.getInt("z")==z) return true;
        }
        return false;
    }

    private static final double[] RING=ThreatCanvas.circle(0,0,1,1);

    void draw(ThreatCanvas c,XaeroViewport view,XaeroLabels labels,CompoundTag siege) {
        double px=view.x(x), py=view.y(z);
        if (!view.near(px,py,8)) return;
        boolean battle=fighting(siege);
        double zoom=view.pixels(1);
        double r=battle ? 6.5 : zoom<.025 ? 3.25 : 4.75;
        if (labels.reserve((int)Math.round(px),(int)Math.round(py),(int)Math.ceil(r+1))<0) return;
        int color=battle ? 0xD4943A : held ? 0x82BBE5 : 0xDB8778;
        for (int i=0,j=RING.length-2;i<RING.length;j=i,i+=2) {
            double x0=px+r*RING[j],y0=py+r*RING[j+1],x1=px+r*RING[i],y1=py+r*RING[i+1];
            c.mapTriangle(px,py,x0,y0,x1,y1,0x10171D,.78f);
            c.mapLine(x0,y0,x1,y1,1.3,color,.98f);
        }
        if (battle || !held) c.mapLine(px-1,py,px+1,py,2,color,1);
        if (!battle && !capital && zoom<.025) return;
        String title=battle ? battleTitle : zoom>=.06 || capital ? full : brief;
        if (battle) {
            labels.activeSiege=true;
            if (siege.getBoolean("capital") && !capital) title="首都 · 交战中";
            if (siege.contains("defenseLeft")) title+="  守城 "+(siege.getInt("defenseLeft")+59)/60+"分";
        }
        labels.enqueue(title,(int)Math.round(px),(int)Math.round(py),17);
    }
}
