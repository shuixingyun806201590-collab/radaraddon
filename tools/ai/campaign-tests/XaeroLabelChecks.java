package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Uses production layout and the in-memory triangle recorder. No Minecraft process or native GL context needed. */
public final class XaeroLabelChecks {
    private static final XaeroViewport VIEW=new XaeroViewport(500,320,0,0,1,1);

    private static void check(boolean ok,String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static ListTag rows(CompoundTag... tags) {
        var result=new ListTag();
        for (var tag:tags) result.add(tag);
        return result;
    }

    private static boolean color(ThreatRecording r,int rgb) {
        for (int i=0;i<r.n;i++) if ((r.argb[i]&0xffffff)==rgb) return true;
        return false;
    }

    private static void density() {
        for (double zoom:new double[]{.01,.055,.12,1,4}) {
            var a=XaeroLabels.begin(500,320,zoom);
            check(a.reserve(250,160,10)>=0,"objective");
            int badge=a.badge(250,160,8);
            check(badge>=0 && Math.hypot(a.x(badge)-250,a.y(badge)-160)>18,"node avoids crosshair");
            int convoy=a.place(250,160,22,7,13);
            check(convoy>=0,"convoy counter fits");
            int number=a.place(a.x(badge),a.y(badge),13,7,17);
            check(number>=0 && (Math.abs(a.x(number)-a.x(convoy))>35 || Math.abs(a.y(number)-a.y(convoy))>14),
                    "node number avoids convoy");
            int edge=a.place(3,319,36,7,18);
            check(edge>=0 && a.x(edge)>36 && a.y(edge)<313,"edge label fits");
            check(a.place(-40,320,5,7,13)==-1,"no ghosts from clipped labels");
            check(a.place(150,120,400,7,14)==-1,"too wide for map");
            check(XaeroLabels.begin(500,320,zoom).reserve(250,160,10)==0,"frame reset");
        }
    }

    private static void towns() {
        var region=new CompoundTag();
        region.putInt("id",2);
        region.putIntArray("districtSites",new int[]{-70,0,0,0,0,1,70,0,0});
        var towns=XaeroTownMarker.read(rows(region));
        var city=new CompoundTag();
        city.putInt("id",54);
        city.putInt("x",70);
        city.putInt("z",0);
        city.putBoolean("held",true);
        city.putString("name","首都");
        city.putBoolean("capital",true);
        var siege=new CompoundTag();
        siege.putInt("town",54);
        siege.putInt("zone",2);
        var labels=XaeroLabels.begin(500,320,1);
        int[] expected={0xdb8778,0x82bbe5,0xd4943a};
        for (int i=0;i<towns.size();i++) {
            var town=towns.get(i);
            town.chart(rows(city));
            check(town.fighting(siege)==(i==2),"match sparse chart by coordinates");
            var c=ThreatCanvas.recorder(.25f);
            town.draw(c,VIEW,labels,siege);
            check(color(c.recording(),expected[i]),"held, enemy and fighting rings");
        }
        check(labels.activeSiege,"single town badge at regional scale");
        var sector=new CompoundTag();
        sector.putByte("holder",(byte)SiegeCapture.FOE);
        check(SiegeXaeroLayer.color(sector)==0x9e443b,"enemy fill");
        sector.putByte("holder",(byte)SiegeCapture.OURS);
        check(SiegeXaeroLayer.color(sector)==0x4e86b8,"friendly fill");
        sector.putByte("status",(byte)SiegeCapture.CONTESTED);
        check(SiegeXaeroLayer.color(sector)==0xd4943a,"contested fill");
    }

    private static void hover() {
        var region=new CompoundTag();
        for (int i=0;i<12;i++) {
            double angle=i*Math.PI/6;
            region.putDouble("x"+i,200*Math.cos(angle));
            region.putDouble("z"+i,200*Math.sin(angle));
        }
        var state=new CompoundTag();
        var node=new CompoundTag();
        node.putString("type","PAC");
        node.putDouble("x",80);
        node.putBoolean("pac",true);
        state.put("nodes",rows(node));
        state.putDouble("pacRange",50);
        var goal=new StrikeZoneSnap(true,1,80,64,0,20,1,1,0);
        var before=state.copy();
        XaeroLabels.overlay(null,List.of(goal));
        var labels=XaeroLabels.begin(500,320,1);
        var canvas=ThreatCanvas.recorder(.25f);
        labels.world(canvas,VIEW,state);
        var nodes=new XaeroNodes(state,List.of(new XaeroTerritory(region,XaeroTerrain.NONE,null)),VIEW,Vec3.ZERO,330,189,true,true,labels,0);
        nodes.draw(canvas,new ArrayList<>());
        check(nodes.focus()!=null && nodes.focus().distance()==80,"hover follows displaced badge, range stays put");
        check(state.equals(before) && goal.x==80 && goal.z==0,"no world mutation");
        XaeroLabels.overlay(null,null);
        XaeroLabels.begin(500,320,1);
        labels.world(canvas,VIEW,state);
        check(labels.reserve(330,160,8)==0,"no Xaero-only markers on the campaign map");
    }

    public static void main(String[] args) {
        density();
        towns();
        hover();
        System.out.println("PASS Xaero labels: density, screen edges, town ownership, siege, displaced hover and cleanup");
    }
}
