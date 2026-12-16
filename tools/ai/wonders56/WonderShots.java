package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;
import static java.lang.Math.*;

/** Fixed local terrain for the 64 stills. The landforms use the game's columns and palette. */
public final class WonderShots {
    private static final int[] PITCH={
        23,31,19,35,29,27,19,34, 41,38,38,21,36,38,40,31, 38,25,42,27,42,26,28,49, 10,10,11,10,10,12,10,13,
        30,43,34,40,31,15,29,22, 13,14,24,15,19,10,17,27, 22,26,31,35,23,9,16,10, 18,16,12,23,31,8,17,29};
    static void shot(int num,Path dir)throws IOException{
        int id=num-1;
        long key=WonderSite.hash(564317,73,id);
        var site=WonderSite.create(id,0,0,key,0);
        int R=(int)(site.radius()*1.52);
        String stem=String.format(Locale.ROOT,"%02d",num);
        Path file=dir.resolve(stem+".stage");
        int tallest=0,left=R,right=-R,near=R,far=-R,open=0,columns=0;
        var col=new WonderColumn();
        int[] runs=new int[256];
        boolean coast=id/8==6;
        Rock[] blocks=Rock.values();
        try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file),1<<19))){
            out.writeInt(R);out.writeInt(blocks.length);
            for(Rock b:blocks)out.writeUTF(b.key);
            for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++){
                double a=WonderSite.noise(key^2157,x/94.,z/94.);
                double b=WonderSite.noise(key^837,x/28.,z/28.);
                double q=WonderSite.noise(key^597,x/11.,z/11.);
                double fringe=WonderSite.smooth(.72,1.42,hypot(x,z)/site.radius());
                int ground=(int)round(67+2.6*a+b+.53*q+fringe*(11+10*a+4*b));
                if(coast)ground=(int)round(63+max(-21,min(10,(.07*site.radius()-z+18*a+9*b)*.117))+1.6*b+q);
                boolean immersed=ground<63;
                out.writeShort(ground);out.writeShort(immersed?63:-32768);
                col.sample(site,x,z,1);
                if(col.top>WonderColumn.FLOOR && col.top>ground+3){
                    columns++;
                    left=min(left,x);right=max(right,x);near=min(near,z);far=max(far,z);
                    tallest=max(tallest,col.top);
                    if(col.lintel-max(ground,col.opening)>10)open++;
                }
                int count=0;
                if((coast&&ground<=65)||id/8==2){
                    runs[count++]=ground;runs[count++]=ground;
                    runs[count++]=id/8==2?Rock.SANDSTONE.ordinal():Rock.SAND.ordinal();
                }
                int last=0;
                for(int y=ground+1;y<=col.top;y++){
                    int state=col.material(y).ordinal();
                    if(state!=0){
                        if(state!=last){
                            runs[count++]=y;runs[count++]=y;runs[count++]=state;
                        }else runs[count-2]=y;
                    }
                    last=state;
                }
                out.writeByte(count/3);
                for(int t=0;t<count;t+=3){out.writeShort(runs[t]);out.writeShort(runs[t+1]);out.writeByte(runs[t+2]);}
            }
        }
        int height=tallest-site.base(),width=max(right-left,far-near)+1;
        if(width<140||height<70||columns<5000||id/8==3&&open<350)
            throw new AssertionError(stem+" w="+width+" h="+height+" c="+columns+" gaps="+open);
        int pitch=PITCH[id],yaw=id/8==3||id==53||id==55||id==61?5:id==40||id==58?9:id/8==6?19:17;
        Files.writeString(dir.resolve(stem+".json"),"""
                {"id":%d,"name":"%s","family":"%s","note":"%s","width":%d,"height":%d,"yaw":%d,"pitch":%d,"radius":%d,"seed":"%d","gapColumns":%d}
                """.formatted(num,site.name(),WonderSite.FAMILIES[id/8],site.note(),width,height,yaw,pitch,site.radius(),key,open));
        Files.move(file,dir.resolve(stem+".bin"),StandardCopyOption.REPLACE_EXISTING);
        System.out.println(stem+" "+site.name()+" "+width+"x"+height+" gap="+open);
    }
    public static void main(String[] args) throws IOException{
        var dir=Files.createDirectories(Path.of(args[0]));
        if(args.length==1)for(int i=1;i<=64;i++)shot(i,dir);
        else for(int i=1;i<args.length;i++)shot(Integer.parseInt(args[i]),dir);
    }
}
