package com.yourname.radaraddon.campaign.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Collect eligible rings first, so a hover replaces the automatic focus instead of stacking it. */
final class XaeroNodes {
    private static final double NEAR=1500;
    private final XaeroViewport view;
    private final List<CompoundTag> badges=new ArrayList<>();
    private final int[] badgeBox;
    private final XaeroLabels layout;
    private final List<XaeroRange> ranges=new ArrayList<>();
    private XaeroRange focus;
    private double[] arcLabel;

    XaeroNodes(CompoundTag state,List<XaeroTerritory> territories,XaeroViewport view,Vec3 player,
               double mx,double my,boolean sam,boolean asm) {
        this(state,territories,view,player,mx,my,sam,asm,null,state.getLong("clock"));
    }

    XaeroNodes(CompoundTag state,List<XaeroTerritory> territories,XaeroViewport view,Vec3 player,
               double mx,double my,boolean sam,boolean asm,XaeroLabels layout,long now) {
        this.view=view;
        this.layout=layout;
        // Site discs exclude range focus, but never punch holes through the cached colour mesh.
        long zones=0;
        if (player!=null && (sam || asm)) {
            for (var t:territories)
                if (t.region.contains(player.x,player.z)) zones|=1L<<t.region.id;
            var sites=state.getList("sites",10);
            for (int i=0;i<sites.size() && zones!=0;i++) {
                var site=sites.getCompound(i);
                double radius=CampaignClient.siteRadius(site,now);
                if (radius>1 && Math.hypot(player.x-site.getDouble("x"),player.z-site.getDouble("z"))<radius)
                    zones&=~(1L<<site.getInt("zone"));
            }
        }
        var nodes=state.getList("nodes",10);
        badgeBox=new int[nodes.size()];
        double pacRange=state.getDouble("pacRange"),asmRange=state.getDouble("asmRange");
        double hoverDistance=8;
        boolean hovering=false;
        for (var tag:nodes) {
            CompoundTag node=(CompoundTag)tag;
            if ("DEPOT".equals(node.getString("type"))) continue;
            double wx=node.getDouble("x"),wz=node.getDouble("z");
            double x=view.x(wx),y=view.y(wz);
            int box=-1;
            if (view.near(x,y,9)) {
                if (layout!=null) box=layout.badge((int)Math.round(x),(int)Math.round(y),node.getLong("inv")>0?10:8);
                if (box>=0 || layout==null || node.getLong("inv")>0) {
                    badgeBox[badges.size()]=box;
                    badges.add(node);
                }
            }
            if (player==null || node.getBoolean("off") || !sam && !asm) continue;
            int zone=node.contains("zone")?node.getInt("zone"):node.getInt("id")/3;
            if (zone<0 || zone>=64 || (zones&(1L<<zone))==0) continue;
            // Focus the visible badge, while ranges and eligibility remain centred on the actual node.
            double distance=Math.hypot(player.x-wx,player.z-wz);
            double hit=box<0 ? Math.hypot(mx-x,my-y) : Math.hypot(mx-layout.x(box),my-layout.y(box));
            for (int kind=0;kind<2;kind++) {
                boolean sea=kind==1;
                if (sea ? !(asm && node.getBoolean("asm")) : !(sam && node.getBoolean("pac"))) continue;
                double radius=sea?asmRange:pacRange;
                if (!(radius>0 && distance<=radius+NEAR)) continue;
                var ring=new XaeroRange(x,y,view.pixels(radius),sea,distance);
                ranges.add(ring);
                if (hit<hoverDistance) { hoverDistance=hit; focus=ring; hovering=true; }
                else if (!hovering && distance<=radius && (focus==null || distance<focus.distance())) focus=ring;
            }
        }
    }

    XaeroRange focus() { return focus; }

    void draw(ThreatCanvas c,List<double[]> invulnerable) {
        for (var ring:ranges) if (ring!=focus) ring.draw(c,view,false);
        if (focus!=null) arcLabel=focus.draw(c,view,true);
        for (int i=0;i<badges.size();i++) {
            var node=badges.get(i);
            double x=view.x(node.getDouble("x")),y=view.y(node.getDouble("z"));
            int box=badgeBox[i];
            if (box>=0) {
                int bx=layout.x(box),by=layout.y(box);
                if (Math.abs(bx-x)>1 || Math.abs(by-y)>1) c.mapLine(x,y,bx,by,.9,0xe3e8e7,.72f);
                x=bx; y=by;
            }
            boolean off=node.getBoolean("off");
            badge(c,node.getString("type"),x,y,off,1);
            if (!off && node.getBoolean("reload")) c.fill(ThreatCanvas.circle(x+5,y-5,2,2),0xffc94a,1);
            if (node.getLong("inv")>0) {
                c.bigRing(x,y,9,1.6,0x6fe3ff,.9f);
                invulnerable.add(new double[]{x,y,node.getLong("inv")});
            }
        }
    }

    void labels(GuiGraphics g,Font font,XaeroLabels labels) {
        if (arcLabel!=null && focus.radius()>17)
            labels.priority(g,font,focus.asm()?"ASM":"SAM",(int)arcLabel[0],(int)arcLabel[1],0);
        if (view.pixels(1)<.02) return;
        for (int i=0;i<badges.size();i++) {
            var node=badges.get(i);
            int box=badgeBox[i];
            if (box<0 || node.getLong("inv")>0) continue;
            String text=view.pixels(1)<.06 ? "#"+node.getInt("id") : label(node.getString("type"))+" "+node.getInt("id");
            labels.priority(g,font,text,labels.x(box),labels.y(box),17);
        }
    }

    static String label(String type) {
        return switch(type) {
            case "RADAR" -> "雷达";
            case "COASTAL" -> "岸舰";
            case "STRIKE" -> "打击";
            default -> "防空";
        };
    }

    static int color(String type,boolean off) {
        if (off) return 0x7e8790;
        return switch(type) {
            case "RADAR" -> 0xf2b84b;
            case "STRIKE" -> 0xf27a44;
            default -> 0xf05a4f;
        };
    }

    private static final double[] BACK=ThreatCanvas.circle(0,0,7.5,7.5);
    private static final double[] SAM={0,-6.5,6.5,0,0,6.5,-6.5,0};
    private static final double[] RADAR={0,-6.5,5.7,3.8,-5.7,3.8};
    private static final double[] COASTAL={6.5,0,3.25,5.6,-3.25,5.6,-6.5,0,-3.25,-5.6,3.25,-5.6};
    private static final double[] STRIKE={-4.6,-4.6,4.6,-4.6,4.6,4.6,-4.6,4.6};
    private static final double[] DOT=ThreatCanvas.circle(0,0,1.3,1.3);

    static void badge(ThreatCanvas c,String type,double x,double y,boolean off,double scale) {
        int rgb=color(type,off);
        c.push();
        c.translate(x,y);
        c.scale(scale);
        c.fill(BACK,0x091012,.85f);
        outline(c,BACK,.55,rgb,.8f);
        double[] symbol=switch(type) {
            case "RADAR" -> RADAR;
            case "COASTAL" -> COASTAL;
            case "STRIKE" -> STRIKE;
            default -> SAM;
        };
        c.fill(symbol,rgb,.14f);
        outline(c,symbol,1.2,rgb,1);
        if (symbol==COASTAL) c.mapLine(-3.5,1.9,3.5,-1.9,1.4,rgb,1);
        else if (symbol==STRIKE) {
            c.mapLine(-2.7,-2.7,2.7,2.7,1.2,rgb,1);
            c.mapLine(-2.7,2.7,2.7,-2.7,1.2,rgb,1);
        } else c.fill(DOT,rgb,1);
        c.pop();
    }

    private static void outline(ThreatCanvas c,double[] points,double width,int color,float alpha) {
        for (int i=0,j=points.length-2;i<points.length;j=i,i+=2)
            c.mapLine(points[j],points[j+1],points[i],points[i+1],width,color,alpha);
    }
}
