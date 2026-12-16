import com.yourname.radaraddon.client.worldmap.RadioRelief;
import com.yourname.radaraddon.gps.GpsTileData;
import java.util.Arrays;

public final class RadioReliefChecks {
    private static void check(boolean value,String label){
        if(!value)throw new AssertionError(label);
    }
    public static void main(String[] args){
        int[] rgb=new int[65536];
        short[] elevation=new short[rgb.length];
        byte[] quality=new byte[rgb.length];
        Arrays.fill(rgb,0xff638638);
        Arrays.fill(elevation,(short)-42);
        Arrays.fill(quality,GpsTileData.OBSERVED);
        rgb[0]=GpsTileData.BLANK;
        quality[255]=0;
        rgb[256]=0x00112050;
        elevation[65535]=GpsTileData.UNKNOWN_HEIGHT;
        int road=100*256+80,roof=road+8,river=road+16;
        rgb[road]=rgb[roof]=0xff808080;
        elevation[roof]=-23;
        rgb[river]=0xff2244b6;
        for(int lod=0;lod<=7;lod++){
            GpsTileData tile=new GpsTileData(lod,-51,-29,rgb,elevation,quality,new long[4]);
            int[] map=RadioRelief.paint(tile);
            int side=RadioRelief.side(lod),n=side/256;
            check(side==(lod==0?512:256) && map.length==side*side,"resolution");
            check(Arrays.equals(map,RadioRelief.paint(tile)),"stable switching");
            check(Arrays.equals(rgb,tile.colors()) && Arrays.equals(elevation,tile.heights())
                && Arrays.equals(quality,tile.quality()),"immutable source");
            for(int i=0;i<map.length;i++){
                int index=i/side/n*256+i%side/n;
                boolean blank=quality[index]==0 || GpsTileData.blank(rgb[index]);
                check(blank?map[i]==0:map[i]>>>24==255,"provenance and transparent holes");
            }
            int c=map[100*n*side+96*n];
            check((c&255)>(c>>8&255) && (c>>8&255)>(c>>16&255),"blue water");
            if(lod==0){
                int row=100*n*side;
                check((map[row+88*n]>>8&255)>(map[row+80*n]>>8&255),"roofs stand out at negative altitudes");
                check(map[row+80*n]!=map[row+60*n],"distinct road");
            }
        }
        System.out.println("PASS radio relief levels 0-7, edges, alpha, source, repeatability and negative heights");
    }
}
