package com.yourname.radaraddon.campaign.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class SiegeClient {
    private SiegeClient(){}
    public static CompoundTag siege;
    static int town=-1,scoreOurs,scoreFoe,remainingSec,cityRadius;
    static int[] hqOurs={},hqFoe={};
    static String banner="",timer="";
    static int bannerColor;
    static long bannerUntil;
    static Point[] points={};

    // The planning panel consumes one contour at a time. Derive it from the same discs.
    static final DiscView loops=new DiscView();
    static final class DiscView {
        private static final double[] UNIT=SiegeHud.circle(0,0,1);
        private int[][] scratch;

        int size(){return points.length;}
        void release(){scratch=null;}
        int[][] get(int i){
            Point p=points[i];
            if(scratch==null)scratch=new int[1][UNIT.length+2];
            int[] xy=scratch[0];
            for(int k=0;k<UNIT.length;k+=2){
                xy[k]=p.x()+(int)Math.round(p.r()*UNIT[k]);
                xy[k+1]=p.z()+(int)Math.round(p.r()*UNIT[k+1]);
            }
            xy[UNIT.length]=xy[0];
            xy[UNIT.length+1]=xy[1];
            return scratch;
        }
    }

    record Point(int x,int z,int r,String code,int kind,int holder,double progress,boolean contested,int[] links){
        String name(){
            return code+" · "+switch(kind){
                case 0 -> "中心广场";
                case 1 -> "机场";
                case 2 -> "车站";
                case 3 -> "港口";
                default -> "街区";
            };
        }
        int color(){return holder>0?SiegeHud.OURS:holder<0?SiegeHud.FOE:SiegeHud.NEUTRAL;}
    }

    public static void clear(){
        siege=null;town=-1;banner="";bannerUntil=0;
        points=new Point[0];loops.release();
        hqOurs=hqFoe=new int[0];
    }

    public static void onSnapshot(CompoundTag n){
        if(!n.contains("siege",Tag.TAG_COMPOUND)){if(siege!=null)clear();return;}
        var t=n.getCompound("siege");
        if(t.getInt("town")!=town)clear();
        siege=t;
        town=t.getInt("town");
        scoreOurs=t.getInt("scoreOurs");scoreFoe=t.getInt("scoreFoe");
        remainingSec=Math.max(0,t.getInt(t.contains("defenseLeft")?"defenseLeft":"remainingSec"));
        timer=t.getBoolean("paused")?"暂停":remainingSec==0?"加时":
                String.format(java.util.Locale.ROOT,"%02d:%02d",remainingSec/60,remainingSec%60);
        hqOurs=t.getIntArray("hqOurs");hqFoe=t.getIntArray("hqFoe");
        cityRadius=t.getInt("cityRadius");
        var rows=t.getList("sectors",Tag.TAG_COMPOUND);
        Point[] next=new Point[rows.size()];
        for(int i=0;i<next.length;i++){
            var r=rows.getCompound(i);
            Point a=next[i]=new Point(r.getInt("x"),r.getInt("z"),r.getInt("r"),r.getString("code"),
                    r.getByte("kind"),r.getByte("holder"),r.getDouble("progress"),r.getBoolean("contested"),r.getIntArray("links"));
            if(points.length==next.length && points[i].holder()!=a.holder()){
                banner=a.name()+(a.holder()>0?" 已占领":a.holder()<0?" 失守":" 转为中立");
                bannerColor=a.holder()==0?SiegeHud.TEXT:a.color();
                bannerUntil=System.currentTimeMillis()+2500;
            }
        }
        points=next;
    }
}
