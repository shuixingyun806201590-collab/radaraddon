package com.yourname.radaraddon.client.worldmap;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;

/** One bounded screen-space layer per open map. Anchors always refer to witnessed coordinates. */
final class RadioContacts {
    private static final String[] LABEL={"步兵","坦克","直升机","运输直升机","车辆"};
    private static final String[] GLYPH={"步","坦","直","运","车"};
    private static final int[] PRIORITY={1,5,4,3,2};
    private final int[] x=new int[64],y=new int[64],wx=new int[64],wz=new int[64],type=new int[64];
    private final int[][] kinds=new int[64][5];
    private final int[] keys=new int[64];
    int key(int i){return keys[i];}
    int size,live;
    void clear(){size=live=0;}

    // Pass live reports first, then last-known positions. Stale sightings never
    // increase the live count or replace a live anchor, even at minimum zoom.
    void add(int px,int py,int worldX,int worldZ,int kind,boolean stale){add(px,py,worldX,worldZ,kind,stale,0);}
    void add(int px,int py,int worldX,int worldZ,int kind,boolean stale,int key){
        if(kind<0 || kind>=LABEL.length)kind=0;
        int best=-1,range=Integer.MAX_VALUE;
        for(int i=0;i<size;i++){
            int dx=Math.abs(px-x[i]),dy=Math.abs(py-y[i]);
            if(dx>=30 || dy>=21)continue;
            int d=dx*dx+dy*dy;
            if(d<range){range=d;best=i;}
        }
        if(best<0){
            if(size==64)return;
            best=size++;keys[best]=key;
            x[best]=px;y[best]=py;wx[best]=worldX;wz[best]=worldZ;type[best]=kind;
            java.util.Arrays.fill(kinds[best],0);
            if(!stale)live++;
        }else if(stale && best<live)return;
        kinds[best][kind]++;
    }
    int x(int i){return x[i];}
    int y(int i){return y[i];}
    int worldX(int i){return wx[i];}
    int worldZ(int i){return wz[i];}
    int count(int i){
        int n=0;
        for(int c:kinds[i])n+=c;
        return n;
    }
    String glyph(int i){return GLYPH[type[i]];}
    static int priority(int type){return type>=0 && type<PRIORITY.length?PRIORITY[type]:1;}
    int hit(double a,double b,boolean includeOld){
        for(int i=0;i<(includeOld?size:live);i++){
            double dx=a-x[i],dy=b-y[i];
            if(Math.abs(dx)+Math.abs(dy)<=(i<live?10:6)
                    || i<live && dx>=5 && dx<=18 && dy>=-10 && dy<=0 && count(i)>1)return i;
        }
        return -1;
    }
    String hover(int i){
        var s=new StringBuilder(i<live?"敌情":"最后目击");
        for(int k=5;k>=1;k--)for(int j=0;j<LABEL.length;j++)if(PRIORITY[j]==k && kinds[i][j]>0)
            s.append("  ").append(LABEL[j]).append("×").append(kinds[i][j]);
        s.append("  ").append(wx[i]).append(", ").append(wz[i]);
        return s.toString();
    }
    static String describe(CompoundTag row){
        Set<String> info=new LinkedHashSet<>();
        for(String key:new String[]{"activity","mood","detail","state","profile"}){
            String value=row.getString(key);
            if(value.isBlank())continue;
            for(String part:value.split(" · "))if(!part.isBlank())info.add(part.strip());
        }
        if(!row.getString("name").isBlank())info.add(row.getString("name"));
        return String.join(" · ",info);
    }
    static String remoteStatus(CompoundTag row){
        String action=row.getString("activity");
        if(!action.startsWith("远距 · "))return "";
        String value=action.substring("远距 · ".length());
        boolean pinned=value.endsWith(" · 压制");
        value=value.replace(" · 平静","").replace(" · 压制","");
        return pinned?"受压 · "+value:value;
    }
}
