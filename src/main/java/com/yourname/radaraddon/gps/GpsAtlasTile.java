package com.yourname.radaraddon.gps;
import java.util.Arrays;

/** Server-thread mutable cells; filesystem worker receives copied immutable snapshots. */
final class GpsAtlasTile{
    final GpsAtlasTileKey key;final int[] colors=new int[GpsTileData.PIXELS];final short[] heights=new short[GpsTileData.PIXELS];final byte[] quality=new byte[GpsTileData.PIXELS];
    boolean loaded,failed,dirty;
    GpsAtlasTile(GpsAtlasTileKey key){this.key=key;Arrays.fill(colors,GpsTileData.BLANK);Arrays.fill(heights,GpsTileData.UNKNOWN_HEIGHT);}
    void load(GpsTileData data,String error){
        loaded=true;failed=!error.isEmpty();if(data==null)return;
        // Public atlas stores only genuine observed cells; old estimates are not upgraded to observations.
        for(int i=0;i<colors.length;i++)if(data.quality()[i]==GpsTileData.OBSERVED){colors[i]=data.colors()[i];heights[i]=data.heights()[i];quality[i]=GpsTileData.OBSERVED;}
    }
    boolean set(int index,int color,int y,int q){
        short h=q==0||y==GpsTileData.UNKNOWN_HEIGHT?GpsTileData.UNKNOWN_HEIGHT:(short)Math.max(Short.MIN_VALUE+1,Math.min(Short.MAX_VALUE,y));
        if(q==0)color=GpsTileData.BLANK;
        else if(GpsTileData.blank(color))color=0xff070b10; // Reserved cache blank must not erase a genuinely observed dark material.
        if(colors[index]==color&&heights[index]==h&&quality[index]==q)return false;
        colors[index]=color;heights[index]=h;quality[index]=(byte)q;dirty=true;return true;
    }
    GpsTileData snapshot(){return new GpsTileData(key.lod(),key.rx(),key.rz(),colors,heights,quality,new long[4]);}
}
