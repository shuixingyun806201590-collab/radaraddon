package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;

/** Export the same solid columns, surface types, water intervals and decoration as
 * the game, against a fixed relief bed. No world, save or game process is needed. */
public final class HavenShots {
    private final WonderSite site;
    private final int R,N;
    private final Map<String,Integer> palette=new LinkedHashMap<>();
    private final byte[][] decor;
    private int id(String name){
        if(name.startsWith("minecraft:"))name=name.substring(10);
        return palette.computeIfAbsent(name,k->palette.size());
    }
    private HavenShots(int num){
        site=WonderHaven.attach(WonderSite.create(num-1,0,0,hash(564317,73,num-1),0),null);
        R=(int)(site.radius()*1.53);
        N=R*2+1;
        decor=new byte[N*N][];
        for(var rock:Rock.values())id(rock.key);
        new WonderDecor(site,null,-R,-R,N,N,(x,y,z,block)->{
            int p=(z+R)*N+x+R;
            if(decor[p]==null)decor[p]=new byte[320];
            if(decor[p][y]==0)decor[p][y]=(byte)id(block);
        }).draw();
        if(palette.size()>255)throw new AssertionError("palette overflow");
    }
    private void export(Path dir)throws IOException{
        int num=site.index()+1;
        String stem=String.format(Locale.ROOT,"%02d",num);
        Path temp=dir.resolve(stem+".stage");
        int left=R,right=-R,near=R,far=-R,high=0,gaps=0,wet=0;
        long key=site.key();
        int family=site.index()/8;
        var col=new WonderColumn();
        var runs=new int[3*320];
        boolean coast=family==6;
        int[] tops=new int[N*N];
        for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++){
            col.sample(site,x,z,1);
            tops[(z+R)*N+x+R]=col.top;
        }
        try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp),1<<19))){
            out.writeInt(R);out.writeInt(palette.size());
            for(String s:palette.keySet())out.writeUTF("minecraft:"+s);
            for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++){
                double a=noise(key^2157,x/97.,z/97.);
                double b=noise(key^837,x/29.,z/29.);
                double q=noise(key^597,x/11.,z/11.);
                double fringe=smooth(.77,1.46,hypot(x,z)/site.radius());
                int ground=(int)round(67+2.75*a+1.35*b+.7*q+fringe*(18+17*a+7*b+2*q));
                if(coast)ground=(int)round(63+max(-21,min(10,(.07*site.radius()-z+18*a+9*b)*.117))+1.6*b+q);
                col.sample(site,x,z,1);
                int i0=(z+R)*N+x+R;
                if(abs(z)<R&&abs(x)<R)col.exposure(tops[i0-1],tops[i0+1],tops[i0-N],tops[i0+N]);
                ground=min(ground,col.limit);
                if(col.waterTop>0)ground=min(ground,col.bed()-1);
                out.writeShort(ground);out.writeShort(ground<63?63:-32768);
                int n=0,last=0;
                if(col.top>WonderColumn.FLOOR && col.top>ground+3){
                    left=min(left,x);right=max(right,x);near=min(near,z);far=max(far,z);high=max(high,col.top);
                    if(col.lintel-max(ground,col.opening)>10)gaps++;
                }
                if(col.waterTop>0)wet++;
                byte[] overlay=decor[(z+R)*N+x+R];
                int end=overlay==null?max(col.top,col.waterTop):319;
                if((coast&&ground<=65)||family==2){
                    runs[n++]=ground;runs[n++]=ground;runs[n++]=(coast?Rock.SAND:Rock.SANDSTONE).ordinal();
                }
                for(int y=ground+1;y<=end;y++){
                    int block=col.material(y).ordinal();
                    if(y>col.bed()&&y<=col.waterTop)block=Rock.WATER.ordinal();
                    if(overlay!=null && overlay[y]!=0 && (block==0 || col.apron && y>col.top-14 &&
                            (block!=Rock.WATER.ordinal() || site.haven()!=null && site.haven().kind==3
                            && abs(site.haven().u(x,z))<=6 && site.haven().v(x,z)>=30 && site.haven().v(x,z)<=32)))
                        block=overlay[y]&255;
                    if(block!=0){
                        if(block==last)runs[n-2]=y;
                        else {runs[n++]=y;runs[n++]=y;runs[n++]=block;}
                    }
                    last=block;
                }
                if(n/3>255)throw new AssertionError("interval overflow");
                out.writeByte(n/3);
                for(int i=0;i<n;i+=3){
                    out.writeShort(runs[i]);out.writeShort(runs[i+1]);out.writeByte(runs[i+2]);
                }
            }
        }
        int height=high-site.base(),width=max(right-left,far-near)+1;
        if(height<78||width<170||family==3&&gaps<350)throw new AssertionError(stem+" "+width+" "+height+" "+gaps);
        var h=site.haven();
        int kind=h==null?0:h.kind;
        String json="""
                {"id":%d,"name":"%s","family":"%s","note":"%s","width":%d,"height":%d,"yaw":%d,"pitch":%d,"radius":%d,"seed":"%d","gapColumns":%d,"kind":%d,"px":%d,"py":%d,"pz":%d,"level":%d,"wet":%d}
                """.formatted(num,site.name(),WonderSite.FAMILIES[family],site.note(),width,height,
                family==3?4:15,family==3?9:18,site.radius(),key,gaps,kind,h==null?0:h.x,h==null?0:h.y,
                h==null?0:h.z,site.exposedStream()?74:kind==0||kind==4?63:h.level,wet);
        Files.writeString(dir.resolve(stem+".json"),json);
        Files.move(temp,dir.resolve(stem+".bin"),StandardCopyOption.REPLACE_EXISTING);
        System.out.println(stem+" "+width+"x"+height+" kind="+kind+" gaps="+gaps+" water="+wet);
    }
    public static void main(String[] args)throws IOException{
        Path dir=Files.createDirectories(Path.of(args[0]));
        for(int i=1;i<args.length;i++)new HavenShots(Integer.parseInt(args[i])).export(dir);
    }
}