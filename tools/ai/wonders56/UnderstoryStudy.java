package com.yourname.radaraddon.worldgen.continent;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;

/** CPU voxel study from live shape/material/plant code. Procedural colours, no world writes or game assets. */
public class UnderstoryStudy {
    static final int R=224,S=R*2,B=60,H=248;
    static final byte[] blocks=new byte[S*S*H], light=new byte[blocks.length];
    static final Rock[] rocks=Rock.values();
    static int lamps,vines,flowers;
    static boolean lamp(Rock b){return b==Rock.GLOW||b==Rock.PEARL||b==Rock.FRUIT||b==Rock.BERRIES;}
    static int idx(int x,int y,int z){return ((z+R)*S+x+R)*H+y-B;}
    static void stamp(int x,int y,int z,Rock b){
        if(y<B||y>=B+H)return;
        blocks[idx(x,y,z)]=(byte)b.ordinal();
        if(b==Rock.FLOWER)flowers++;
        if(b==Rock.BERRIES)vines++;
        if(!lamp(b))return;
        lamps++;
        int power=b==Rock.GLOW||b==Rock.PEARL?15:14;
        for(int dz=max(-power,-R-z);dz<=min(power,R-z-1);dz++)
            for(int dx=max(-power,-R-x);dx<=min(power,R-x-1);dx++){
                int w=power-abs(dx)-abs(dz);
                if(w<=0)continue;
                int i=idx(x+dx,y,z+dz);
                for(int v=max(1-w,B-y);v<=min(w-1,B+H-y-1);v++)
                    if(w-abs(v)>light[i+v])light[i+v]=(byte)(w-abs(v));
            }
    }
    static final int[] palette=new int[rocks.length];
    static void prepare(WonderSite site){
        for(Rock rock:rocks)palette[rock.ordinal()]=switch(rock){
            case MOSS->0x56813d;case GRASS->0x84a54d;case CARPET->0x90b644;case SOIL->0x57452d;
            case GREY->0x868789;case TUFF->0x585d55;case CHALK->0xb5b2a5;case LICHEN->0x647448;
            case LEAF->0x539038;case FLOWER->0xa26988;case SHADE->0x335523;case PINK->0xe4a7c4;
            case NEEDLES->0x294632;case AZALEA->0x96a844;case FERN->0x89b442;
            case GLOW,FRUIT,BERRIES->0xffae46;case PEARL->0xffeed8;case VINE->0x618232;case SPORE->0xe58caa;
            case OAK->0x5d4025;case FIR->0x493428;case BIRCH->0xccc3ad;case BARK->0x946746;
            default->0x797c79;
        };
        int dark=0,dry=0;
        var col=new WonderColumn();
        for(int z=-R;z<R;z++)for(int x=-R;x<R;x++){
            col.sample(site,x,z,1);
            int a=idx(x,B,z);
            for(int y=B;y<=max(66,col.top)&&y<B+H;y++){
                Rock b=col.solid(y)?col.material(y):y<=66?Rock.GRASS:Rock.AIR;
                blocks[a+y-B]=(byte)b.ordinal();
            }
            if(WonderBloom.suitable(col))
                WonderBloom.draw(site,x,z,max(66,col.opening-1),col.lintel,true,true,UnderstoryStudy::stamp);
        }
        int best=0,ex=0,ez=0,ey=0;
        for(int z=-R+4;z<R-4;z++)for(int x=-R+4;x<R-4;x++){
            col.sample(site,x,z,1);
            if(!WonderBloom.suitable(col))continue;
            int y=max(66,col.opening-1)+2;
            dry++;
            if(light[idx(x,y,z)]==0)dark++;
            if(abs(x)>136||abs(z)>137||col.lintel-y<22||(x&7)!=0||(z&7)!=0)continue;
            int score=0;
            for(int dx=-1;dx<=1;dx++)for(int t=1;t<=105;t++){
                int px=x+dx*t/3,pz=z-t;
                if(abs(px)>=R||abs(pz)>=R)break;
                int k=idx(px,y+3+t/15,pz);
                if(blocks[k]!=0 && blocks[k]<Rock.GLOW.ordinal())break;
                var c=new WonderColumn();c.sample(site,px,pz,1);
                score+=c.opening<c.lintel?4:1;
                if(c.opening<c.lintel&&abs(c.opening-y)<8)score+=3;
            }
            if(score>best){best=score;ex=x;ez=z;ey=y+3;}
        }
        System.out.println(site.name()+" floor="+dry+" no nearby glow="+dark+" lamps="+lamps+" vines="+vines+" flowers="+flowers+" camera="+ex+","+ey+","+ez);
        if(lamps==0||vines==0||dry==0||dark>dry*.05)throw new AssertionError("missing light coverage");
        near=new double[]{ex+.5,ey+.5,ez+.5,.035,1.14};
    }
    static double[] near;
    static int channel(double a){return max(0,min(255,(int)a));}
    static int rgb(double r,double g,double b){return channel(r)<<16|channel(g)<<8|channel(b);}
    static int trace(double a,double b,double c,double dx,double dy,double dz){
        double t=max(0,(R-1-c)/dz);
        int x=(int)floor(a+t*dx),y=(int)floor(b+t*dy),z=(int)floor(c+t*dz);
        int sx=dx<0?-1:1,sy=dy<0?-1:1;
        double ix=abs(1/dx),iy=abs(1/dy),iz=-1/dz;
        double tx=(x+(sx>0?1:0)-a)/dx,ty=(y+(sy>0?1:0)-b)/dy,tz=(z-c)/dz;
        int normal=0;
        while(x>=-R&&x<R&&z>=-R&&z<R&&y>=B&&y<B+H){
            int i=idx(x,y,z);
            Rock rock=rocks[blocks[i]];
            if(rock!=Rock.AIR){
                double u=a+t*dx,v=b+t*dy,w=c+t*dz;
                double fx=u-floor(u),fy=v-floor(v),fz=w-floor(w);
                boolean leaf=rock==Rock.FLOWER||rock==Rock.SHADE||rock==Rock.LEAF;
                int h=(int)WonderSite.hash(78123^(long)floor(v*8),(int)floor(u*8),(int)floor(w*8));
                boolean vine=rock==Rock.BERRIES||rock==Rock.VINE||rock==Rock.FRUIT;
                boolean skip=vine && (normal==1?abs(fz-.5):abs(fx-.5))>.28 || (leaf||vine||rock==Rock.FERN)&&(h&7)==0
                        ||rock==Rock.CARPET&&normal!=2&&fy>.12;
                if(!skip){
                    int col=palette[rock.ordinal()];
                    if(rock==Rock.FLOWER&&(h&7)>2)col=0x589339;
                    if(vine&&(h&3)!=0)col=0x65833b;
                    int glow=light[i];
                    double f=(normal==2?(sy<0?1:.51):normal==1?.69:.83)
                            *(.9+.14*((h>>>5)&15)/15.+.11*WonderSite.rand(WonderSite.hash(y,x,z)));
                    double sky=1;
                    for(int k=2;k<90&&y+k<B+H&&x-k/2>=-R&&z+k/3<R;k+=2)
                        if(blocks[idx(x-k/2,y+k,z+k/3)]!=0){sky=.22;break;}
                    double gain=pow(glow/15.,2)*.82;
                    double fog=min(.78,1-exp(-.00145*t));
                    double value=lamp(rock)?.93:f*(.20+sky*.78);
                    if(lamp(rock))gain*=.13;
                    double r=(col>>16)*(value+gain),g=((col>>8)&255)*(value+gain*.86),bl=(col&255)*(value+gain*.63);
                    return rgb(r*(1-fog)+fog*174,g*(1-fog)+fog*196,bl*(1-fog)+fog*202);
                }
            }
            if(tx<ty&&tx<tz){t=tx;tx+=ix;x+=sx;normal=1;}
            else if(ty<tz){t=ty;ty+=iy;y+=sy;normal=2;}
            else {t=tz;tz+=iz;z--;normal=3;}
        }
        return rgb(206-dy*82,223-dy*54,227-dy*21);
    }
    static void draw(Path file,double[] cam)throws Exception{
        int width=960,height=520;
        BufferedImage out=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            double u=(x+.5-width*.5)*cam[4]/height,v=(height*.5-y-.5)*cam[4]/height;
            double tilt=cam[3];
            out.setRGB(x,y,trace(cam[0],cam[1],cam[2],u,sin(tilt)+v*cos(tilt),-cos(tilt)+v*sin(tilt)));
        }
        ImageIO.write(out,"png",file.toFile());
    }
    public static void main(String[] args)throws Exception{
        int id=Integer.parseInt(args[0])-1;
        var site=WonderSite.create(id,0,0,WonderSite.hash(564317,73,id),0);
        prepare(site);
        draw(Path.of(args[1],args[0]+"-floor.png"),near);
        draw(Path.of(args[1],args[0]+"-view.png"),new double[]{.5,108.5,389.5,.164,.83});
    }
}