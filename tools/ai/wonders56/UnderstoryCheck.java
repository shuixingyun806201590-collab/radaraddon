package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;

/** No game or save needed. Compare the dry banks and suspended gardens on both guide versions. */
public final class UnderstoryCheck implements WonderBloom.Sink {
    final Rock[] blocks=new Rock[320];
    int floor,roof,writes,covered,wet,banks,flowers,curtains;
    boolean river;

    public boolean put(int x,int y,int z,Rock block){
        if(y<=floor || y>=roof || river && y<=floor+10)throw new AssertionError("outside clearance");
        if(blocks[y]!=null)return false;
        if(block==Rock.VINE||block==Rock.FRUIT||block==Rock.BERRIES){
            if(y+1<roof && blocks[y+1]==null)throw new AssertionError("unsupported vine");
            if(block==Rock.BERRIES)curtains++;
        }
        if(block==Rock.STAR||block==Rock.BLOOM||block==Rock.FLOWER)flowers++;
        blocks[y]=block;
        writes++;
        return true;
    }
    void run(WonderSite site){
        var c=new WonderColumn();
        for(int z=-site.radius();z<=site.radius();z++)for(int x=-site.radius();x<=site.radius();x++){
            c.sample(site,x,z,1);
            if(!WonderBloom.suitable(c))continue;
            floor=Math.max(c.waterTop,c.opening-1);
            roof=c.lintel;
            river=c.waterTop>0;
            boolean bank=site.exposedStream()&&floor>=74&&floor<=79;
            Arrays.fill(blocks,null);
            // An old fern or lamp must not suppress an independent roof.
            if(!river)blocks[floor+1]=(x&1)==0?Rock.FERN:Rock.GLOW;
            int before=writes;
            boolean lamp=blocks[floor+1]==Rock.GLOW;
            WonderBloom.draw(site,x,z,floor,roof,!river,true,bank,lamp,this);
            if(river){wet++;if(writes>before)covered++;}
            else if(blocks[floor+1]==Rock.GLOW && blocks[floor+2]==Rock.FLOWER)banks++;
            int once=writes;
            WonderBloom.draw(site,x,z,floor,roof,!river,true,bank,lamp,this);
            if(writes!=once)throw new AssertionError("second pass");
        }
        if(curtains<100||flowers<100||banks<100||site.exposedStream()&&(wet<500||covered<wet*.5))
            throw new AssertionError(site.name());
        System.out.printf("%s weathered=%s river=%d/%d covered lights=%d vines=%d%n",
                site.name(),site.weathered(),covered,wet,banks,curtains);
    }
    public static void main(String[] args){
        for(int id:new int[]{34,37,40}){
            var site=WonderSite.create(id,0,0,WonderSite.hash(564317,73,id),-.84);
            new UnderstoryCheck().run(site);
            new UnderstoryCheck().run(site.legacy());
        }
    }
}
