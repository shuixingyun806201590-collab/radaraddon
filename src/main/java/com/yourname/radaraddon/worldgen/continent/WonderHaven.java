package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.smooth;

/** Small man-made silhouettes at the foothills. All column coordinates are in the same
 * integer frame (including the waterfall and bridge). A guide vetoes the complete site,
 * never a single piece of a building. Nothing is persisted in the save. */
final class WonderHaven {
    final int kind, x, y, z, c, s, level;
    private final int rx,rz,gate;
    private static final int LEFT=-90,RIGHT=150, BACK=-84, FRONT=108;
    private WonderHaven(WonderSite site,int type,int cos,int sin){
        kind=type;c=cos;s=sin;
        int u=-(int)round(site.radius()*(type==3?.235:.34));
        int v=(int)round(site.radius()*(site.index()/8==3?.51:type==3?.385:.435));
        x=site.x()+u*c-v*s;
        z=site.z()+v*c+u*s;
        level=73+(int)(site.key()>>>32&3);
        y=level+switch(kind){case 1 -> 42;case 2 -> 29;case 3 -> 1;default -> 38;};
        rx=type==3?47:32;rz=type==3?32:type==2?19:23;
        gate=type==2?10:0;
    }
    static int type(int id){
        return switch(id+1){
            case 3,15,18,36 -> 1;
            case 7,25,29,39 -> 2;
            case 2,6,33,37 -> 3;
            case 10,16,21,34 -> 4;
            default -> 0;
        };
    }
    static WonderSite attach(WonderSite raw,ContinentGuide guide){
        int kind=type(raw.index());
        if(kind==0){
            if(raw.exposedStream() && guide!=null){
                // A second, perched water body must not intersect the guide's river or lake.
                int r=raw.radius();
                double[] water=new double[6];
                for(int z=raw.z()-r;z<=raw.z()+r;z++)
                    for(int x=raw.x()-r;x<=raw.x()+r;x++)
                        if(guide.nearWater(x,z)&&guide.water(x,z,water))return new WonderSite(raw.index(),raw.x(),
                                raw.z(),r,raw.height(),raw.base(),raw.key(),raw.cos(),raw.sin(),null,false);
            }
            return raw;
        }
        int q=(int)round(atan2(raw.sin(),raw.cos())*2/PI);
        for(int i=0;i<(guide==null?1:4);i++){
            int turn=(q+i)&3;
            int cos=turn==0?1:turn==2?-1:0, sin=turn==1?1:turn==3?-1:0;
            WonderHaven h=new WonderHaven(raw,kind,cos,sin);
            if(guide==null||h.dry(guide))return new WonderSite(raw.index(),raw.x(),raw.z(),raw.radius(),
                    raw.height(),raw.base(),raw.key(),cos,sin,h,false);
        }
        return raw;
    }
    int wx(int u,int v){return x+c*u-s*v;}
    int wz(int u,int v){return z+s*u+c*v;}
    int u(int px,int pz){return c*(px-x)+s*(pz-z);}
    int v(int px,int pz){return c*(pz-z)-s*(px-x);}
    private boolean dry(ContinentGuide g){
        double[] tmp=new double[6];
        for(int v=BACK-2;v<=FRONT+2;v++)for(int u=LEFT-2;u<=RIGHT+2;u++){
            int px=wx(u,v),pz=wz(u,v);
            if(g.nearWater(px,pz)&&g.water(px,pz,tmp))return false;
        }
        return true;
    }
    // The bridge rests on two dry promontories. A mountain spring widens into a tarn
    // downstream of the bridge. A mill has its own headwater and two spillways.
    private double shore(int a,int b,double n){
        double offset=kind==3 ? 68 : 75;
        double width=kind==3 ? 12+15*smooth(52,80,b) : 16+6*smooth(8,-20,b)+16*smooth(52,80,b);
        double t=(a-offset+3*sin(.084*b)+n*1.9)/width;
        double center=kind==3?10:23;
        double length=kind==3?78:59;
        double channel=(1-hypot(t,(b-center)/length))*width;
        double pond=(1-hypot((a-30+n*4)/59.,(b-65+n*3.6+4*sin(.086*a))/18.))*18;
        if(kind==3){
            // Tailrace is flush with the mill wheel at local Z=32.
            double inlet=min(min(b-30.,83-b),min(16.+a+n*2,16.+22*smooth(40,66,b)-a+n));
            return max(inlet,max(channel,pond));
        }
        return max(channel,pond);
    }
    private int drop(int a,int b){
        if(kind!=3)return 0;
        int t=b+(int)round(2.2*sin(.29*a)+1.4*cos(.53*a));
        return (t<=-38?34:0)+(t<=-7?17:0);
    }
    boolean reserved(int a,int b){
        return abs(a)<=rx+5 && abs(b)<=rz+5 || kind!=4 && a>=31 && a<=118 && abs(b-36)<9;
    }
    void sculpt(WonderColumn col,int px,int pz){
        int a=u(px,pz),b=v(px,pz);
        int margin=min(min(a-LEFT,RIGHT-a),min(b-BACK,FRONT-b));
        if(margin<=0)return;
        double n=col.fine+col.vein*.38;
        double d=hypot(max(0,abs(a)-rx),max(0,abs(b)-rz));
        double beach=kind==4?-160:shore(a,b,n);
        // Site walls are buttresses, broken into scree at their feet.
        double face=d+min(1,d/14)*(n*6+sin(a*.28+b*.18)*2+col.vein*3);
        double shoulder=.46*smooth(47,1,face)+.54*smooth(20,1,face);
        double height=level+1.2+(y-level-1.2)*shoulder
                +(1-shoulder)*(4*col.fine+2.6*col.vein);
        double blend=max(smooth(48,12,face),smooth(-21,-4,beach));
        if(b>64 && beach<0){
            double side=smooth(-16,0,beach);
            height=level+side*(1+2*col.fine)+(1-side)*(4*col.vein+3*n);
        }
        if(d>3 && beach< -3)height+=min(1,(d-3)*.12)*(3*col.vein+1.4*sin(a*.39+b*.15));
        if(kind!=4){
            double approach=abs(b-36);
            double abutment=min(a-29,131-a);
            if(abutment>-9 && approach<22){
                double t=smooth(21+4*n,4,approach)*smooth(-4,14,abutment);
                height+=(level+11-height)*t;
                blend=max(blend,t);
            }
            int h=drop(a,b);
            // Near the lip keep a high stone rim on both sides of each drop.
            int rim=max(max(drop(a-1,b),drop(a+1,b)),max(drop(a,b-1),h));
            if(kind==3 && b<0 && a>=48 && beach<=0)
                rim=max(rim,max(drop(a-2,b-1),max(drop(a+2,b-1),drop(a,b-2))));
            if(beach>0){
                height=level+h-max(1,min(6,(int)ceil(beach*.39)));
                col.waterTop=level+rim;
            }else if(beach>-15){
                double bank=level+rim+min(-beach*.64,7.);
                height=max(level+rim,height+(bank-height)*smooth(-15,-.5,beach));
            }
            if(kind==3 && beach<0 && a>48 && b<17){
                // Rock spurs protrude from the sides of the two drops.
                double bank=-beach;
                double teeth=.62+.28*sin(.65*a+.24*b)+.21*col.vein+.14*n;
                double rise=39*smooth(-19,-44,b+5*n)+26*smooth(14,-15,b-4*n);
                double headwall=level+rise+min(bank*2.5,22)*teeth;
                double talus=smooth(21,3,bank)*smooth(0,4,bank)*smooth(17,-13,b);
                height=max(height,headwall*talus+height*(1-talus));
                if(bank>2 && b<-13)height+=smooth(2,12,bank)*6*max(0,teeth);
            }
        }
        if(d<=1 && col.waterTop==0 && !(kind==3 && b>=23 && a>=37))height=y;
        // Grade the path from the gate to the first pier. The village lane is
        // perpendicular to the wheel house, leaving the river frontage free.
        double path=1e4;
        if(kind==3 && a>=-14 && a<=49){
            path=abs(b-(19+.10*a));
            if(a>27)path=min(path,abs(a-42)+max(0,abs(b-30)-7));
            if(a>=37 && b>=23 && col.waterTop==0){
                double ramp=min(1,max(0,(b-23)/12.));
                double t=smooth(6,2,abs(a-42))*smooth(46,38,b);
                height+=(y+10*ramp-height)*t;
            }
        }else if(kind!=3&&a>=gate-2&&a<=45){
            double t=min(1,max(0,(a-gate)/(44.-gate)));
            path=min(abs(b-(rz+6+(30-rz)*t+3*sin(PI*t))),
                    abs(a-gate)+max(0,abs(b-rz-2)-4));
            if(col.waterTop==0&&d>0){
                double weight=smooth(10+2*n,2,path);
                height+=weight*(y+(level+11-y)*t-height);
                blend=max(blend,weight);
            }
        }
        col.trail=path<2.1+.35*n && col.waterTop==0;
        if(kind!=4 && a>=42&&a<130&&abs(b-36)<3&&col.waterTop==0)col.trail=true;
        blend*=smooth(0,11+2*n,margin);
        if(blend<=0)return;
        // On the dry edge of a terrace under a natural arch, grade only
        // the path below. Blending the summit into the path would fill
        // an entire cave even at the first, almost invisible blend step.
        boolean belowArch=col.opening<col.lintel && d>4 && beach< -1 && !col.trail;
        int prior=max(63,belowArch?col.bed():col.top);
        int target=(int)round(prior+(height-prior)*blend);
        if(target<64)return;
        if(belowArch){
            col.opening=min(col.lintel,target+1);
            return;
        }
        col.apron=true;
        col.tint=0;
        col.top=target;
        col.opening=col.lintel=WonderColumn.FLOOR;
        col.limit=(int)round(WonderColumn.CEILING+(target-WonderColumn.CEILING)*blend);
    }
}
