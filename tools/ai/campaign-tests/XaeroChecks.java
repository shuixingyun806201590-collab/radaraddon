package com.yourname.radaraddon.campaign.client;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;

/** Headless checks run with mapped Minecraft dependencies. No game start or GL context required. */
public final class XaeroChecks {
    private static final XaeroViewport V=new XaeroViewport(320,240,0,0,1,1);

    public static void main(String[] args) {
        projection();
        territories();
        rings();
        focus();
        controls();
        proximity();
        System.out.println("XaeroChecks: projection, fronts, holes, rings, badges, focus, controls and legend proximity OK");
    }

    private static void check(boolean ok,String why) {
        if(!ok) throw new AssertionError(why);
    }
    private static int count(ThreatRecording r,int argb) {
        int n=0;
        for(int i=0;i<r.n;i++) if (r.argb[i]==argb) n++;
        return n;
    }
    private static double x(ThreatRecording r,int i) { return r.xy[2*i]; }
    private static double y(ThreatRecording r,int i) { return r.xy[2*i+1]; }
    private static boolean near(double a,double b) { return Math.abs(a-b)<.001; }

    private static void projection() {
        var view=new XaeroViewport(640,360,11,-7,.125,8);
        check(view.x(88)==320 && view.y(-56)==180 && view.pixels(640)==10,"camera/GUI scale");
        check(view.worldZ(view.y(-12720))==-12720,"world inverse");
        var c=ThreatCanvas.recorder(.25f);
        view.border(c,-1e9,0,1e9,360,0xffffff,false);
        check(c.recording().n>360 && c.recording().n<480,"only dash the visible edge");
        check(near(Math.abs(y(c.recording(),1)-y(c.recording(),2)),.68),"thin dashes");
    }

    private static CompoundTag region(boolean grid,boolean held) {
        var tag=new CompoundTag();
        int[] perimeter={-120,-90,-40,-90,40,-90,120,-90,120,-30,120,30,120,90,40,90,-40,90,-120,90,-120,30,-120,-30};
        tag.putInt("id",5);
        for(int i=0;i<12;i++) { tag.putDouble("x"+i,perimeter[2*i]);tag.putDouble("z"+i,perimeter[2*i+1]); }
        tag.putIntArray("districtSites",new int[]{-60,0,0,60,0,held?1:0});
        if (grid) {
            var ctrl=new CompoundTag();
            ctrl.putInt("x",-120); ctrl.putInt("z",-90);
            ctrl.putInt("w",8); ctrl.putInt("h",6); ctrl.putInt("step",30);
            var bits=new BitSet();
            for(int r=0;r<6;r++) bits.set(r*8+(r<3?5:6),r*8+8);
            ctrl.putLongArray("bits",bits.toLongArray());
            tag.put("control92",ctrl);
        }
        return tag;
    }

    private static void territories() {
        byte[] pixels=new byte[384*384];
        java.util.Arrays.fill(pixels,(byte)4);
        var chart=new CompoundTag();
        chart.putDouble("x",-120); chart.putDouble("z",-90);
        chart.putDouble("w",240); chart.putDouble("h",180);
        chart.putByteArray("image",pixels);
        var land=XaeroTerrain.chart(chart,XaeroTerrain.NONE);
        var t=new XaeroTerritory(region(true,false),land,null);
        t.region.holes.add(new Vec3(-50,14,0));
        var c=ThreatCanvas.recorder(.25f);
        t.draw(c,V);
        var r=c.recording();
        check(count(r,0x299e443b)>0 && count(r,0x384e86b8)>0,"enemy and friendly fill");
        check(count(r,0x84c57f72)>0 && count(r,0x33c2c7b8)>0,"outer dashes and faint internal edge");
        check(count(r,0xf282b7df)==count(r,0xf2e48172) && count(r,0xf282b7df)>0,"paired blue and red fronts");
        check(count(r,0x1fe57272)==0,"no old full-zone hatching");
        check(t.region.holes.size()==1 && !t.region.contains(-50,0),"site exclusions retained for gameplay");
        check(t.mesh.runs()<8*6,"compressed world runs");
        var second=ThreatCanvas.recorder(.25f);
        t.draw(second,V);
        check(second.recording().n==r.n,"stable cached mesh");
        var fallback=ThreatCanvas.recorder(.25f);
        new XaeroTerritory(region(false,true),land,null).draw(fallback,V);
        check(count(fallback.recording(),0xf282b7df)>0 && count(fallback.recording(),0x384e86b8)>0,
                "shared red/blue front from city districts before live survey");
        var unknown=ThreatCanvas.recorder(.25f);
        new XaeroTerritory(region(true,false),XaeroTerrain.NONE,null).draw(unknown,V);
        check(count(unknown.recording(),0x299e443b)==0 && count(unknown.recording(),0x384e86b8)>0,
                "no speculative enemy water claims before the relief arrives");
    }

    private static void rings() {
        var c=ThreatCanvas.recorder(.25f);
        new XaeroRange(160,120,70,false,10).draw(c,V,false);
        var r=c.recording();
        check(count(r,0x51e8963a)==44*6,"SAM dash opacity, length, no extra glow");
        check(near(Math.hypot(x(r,1)-x(r,2),y(r,1)-y(r,2)),1),"1px stroke");
        c=ThreatCanvas.recorder(.25f);
        new XaeroRange(160,120,70,true,0).draw(c,V,false);
        check(count(c.recording(),0x424aa8e8)==31*12,"ASM dash and dot");
        c=ThreatCanvas.recorder(.25f);
        double[] tag=new XaeroRange(160,120,70,false,0).draw(c,V,true);
        check(tag!=null && tag[0]>190 && tag[1]<90,"SAM arc marker");
        check(count(c.recording(),0x0fe8963a)>0 && count(c.recording(),0xd1e8963a)>0,"focus fill and rim");
        c=ThreatCanvas.recorder(.25f);
        new XaeroRange(160,120,1e8,true,0).draw(c,V,true);
        check(c.recording().n==6,"zoom inside circle becomes one quad");
        c=ThreatCanvas.recorder(.25f);
        new XaeroRange(160-1e8,120,1e8,true,0).draw(c,V,false);
        check(c.recording().n>80 && c.recording().n<400,"only draw the visible arc");
    }

    private static CompoundTag node(String type,int x,boolean sea) {
        var n=new CompoundTag(); n.putDouble("x",x); n.putString("type",type); n.putInt("zone",5);
        n.putBoolean("pac",!sea); n.putBoolean("asm",sea);
        return n;
    }
    private static void focus() {
        var state=new CompoundTag();
        state.putDouble("pacRange",65);
        state.putDouble("asmRange",55);
        var nodes=new ListTag();
        nodes.add(node("DEPOT",0,false)); nodes.add(node("COASTAL",-40,true));
        nodes.add(node("PAC",20,false)); nodes.add(node("COASTAL",80,true));
        var offline=node("RADAR",10,false); offline.putBoolean("off",true); nodes.add(offline);
        state.put("nodes",nodes);
        var t=List.of(new XaeroTerritory(region(false,false),XaeroTerrain.NONE,null));
        Vec3 me=Vec3.ZERO;
        var n=new XaeroNodes(state,t,V,me,0,0,true,true);
        check(!n.focus().asm() && n.focus().distance()==20,"nearest containing player, no offline/depot");
        n=new XaeroNodes(state,t,V,me,240,120,true,true);
        check(n.focus().asm() && n.focus().distance()==80,"hover overrides inside");
        n=new XaeroNodes(state,t,V,me,180,120,false,true);
        check(n.focus().asm() && n.focus().distance()==40,"SAM hidden");
        n=new XaeroNodes(state,t,V,me,240,120,false,false);
        check(n.focus()==null,"both disabled");
        var c=ThreatCanvas.recorder(.25f);
        n.draw(c,new ArrayList<>());
        check(count(c.recording(),0xd8091012)==4*14*3 && count(c.recording(),0xff7e8790)>0,"badges remain, retired excluded");
        check(new XaeroNodes(state,t,V,new Vec3(121,0,0),180,120,true,true).focus()==null,"outside zone");
        var site=new CompoundTag();
        site.putInt("zone",5); site.putDouble("r0",32);
        var sites=new ListTag(); sites.add(site); state.put("sites",sites);
        check(new XaeroNodes(state,t,V,me,180,120,true,true).focus()==null,"site blocks focus independently of mesh");
        state.remove("sites");
        t.get(0).region.holes.add(new Vec3(0,12,0));
        check(new XaeroNodes(state,t,V,me,180,120,true,true).focus()==null,"inside exclusion");
    }

    private static void controls() {
        var bar=XaeroLegend.bottom(640,332,36,43);
        check(bar!=null && bar.cell()==36 && XaeroLegend.sam() && XaeroLegend.asm(),"full size and defaults");
        check(XaeroLegend.bottom(240,126,36,43).cell()==16,"compact mode");
        check(!bar.toggle(bar.x()+10,315) && !bar.toggle(580,331),"no interception on legend or map");
        check(bar.toggle(530,315) && !XaeroLegend.sam() && XaeroLegend.asm(),"SAM toggle only");
        check(bar.toggle(580,315) && !XaeroLegend.asm(),"ASM toggle only");
        check(!bar.drawIfNear(null,null,0,0,1) && !XaeroLegend.sam() && !XaeroLegend.asm(),"hiding preserves switches");
        bar.toggle(530,315);bar.toggle(580,315);
    }

    private static void proximity() {
        var bar=XaeroLegend.bottom(849,495,36,42);
        int mx=bar.buttonX(true)+5, top=bar.y();
        check(top+22==495-4 && bar.x()+bar.width()==849-32,"bottom and native toolbar gaps");
        var narrow=XaeroLegend.bottom(420,240,36,42);
        check(narrow.y()+22<=240-18 && narrow.opacity(narrow.x()+3,239)>0,"avoid centred zoom on narrow screens");
        check(bar.opacity(mx,494)==255 && bar.opacity(mx,top-6)==255,"fully legible near lower edge");
        check(bar.opacity(mx,top-17)==128 && bar.opacity(bar.x()-17,top+5)==128,"fade from both axes");
        check(bar.opacity(bar.x()-20,top-20)==0 && bar.opacity(mx,top-28)==0,"hidden beyond corners and top");
        check(!bar.drawIfNear(null,null,mx,top-27,1) && !bar.toggle(mx,top-17),"no flash, no capture in fringe");
        int prev=255;
        for (int i=0;i<=120;i++) {
            int a=bar.opacity(mx,top-i*.25);
            check(a<=prev && (a==0 || a>=4),"monotone with safe font alpha");
            prev=a;
        }
        var full=ThreatCanvas.recorder(.33f);
        var half=ThreatCanvas.recorder(.33f);
        bar.drawBase(full,mx,top-6,bar.opacity(mx,top-6));
        bar.drawBase(half,mx,top-17,bar.opacity(mx,top-17));
        var f=full.recording();
        var h=half.recording();
        check(f.n==h.n && f.n>0,"all elements drawn during fade");
        for(int i=0;i<h.n;i++) {
            check((f.argb[i]&0xffffff)==(h.argb[i]&0xffffff)
                    && Math.abs((h.argb[i]>>>24)-(f.argb[i]>>>24)*128.0/255)<1,
                    "same opacity curve for background, icons and switches");
        }
    }
}
