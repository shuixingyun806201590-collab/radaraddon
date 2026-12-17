package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;

/** Multi-centre formations. All scatter is keyed by local feature, never by chunk. */
final class WonderWilds {
    static final String[] NAMES={
        "千峰云海","天坑王冠","沉河暗谷","盘龙石脊","孤峰盆地","石盖林","九叠翠台","落星石阵",
        "擎天古榕","相思双树","万花丘","北地杉王","绯樱之谷","根桥森林","风剪林海","树冠环礁",
        "白垩海角","风琴石岸","沉龙列屿","月牙海湾","鲸背岬","回潮洞","雪壁双岬","海蚀长廊",
        "紫晶王座","寒星冰矛","铜绿刃脊","蔷薇晶谷","碎月晶环","倒悬晶桥","极光石刃","彩晶陨坑"
    };
    static final String[] NOTES={
        "数十座披着青苔的石峰从同一片谷地拔起，狭长小径从峰脚间穿过。",
        "近乎闭合的岩冠环抱低谷，风化后的几处缺口成为天然山门。",
        "谷底窄缝从两面绝壁之间穿过，大片岩顶遮住天光，谷道在尽头重新显露。",
        "峰丛沿回旋山脊逐级起伏，从高处能看到整条山脊的走向。",
        "主峰从环形低地中央拔起，外围一圈矮峰像围墙一样收住视线。",
        "一层耐风蚀的硬岩盖住纤细的灰岩柱，石盖底下的阴影顺着山道伸展开来。",
        "宽大的石灰岩阶沿山势铺开，起伏的苔色台面一直叠到主峰。",
        "粗细不同的尖塔散在外缘，中心几座细长岩针远远高过整个石林。",
        "庞大的树冠向四方铺开，古榕主干和数条支柱根之间可以穿行。",
        "两株巨树隔谷相望，宽阔的树冠在高处接到一起。",
        "低矮的花树簇拥着几株古木，高低错落的冠面间有细小的花色斑点。",
        "针叶树冠层层收尖，主杉像一根巨大的矛尖穿出周围的林海。",
        "浅色树干撑起粉色冠层，谷底留出一道蜿蜒的林间空地。",
        "粗壮的拱根托着林冠，地面有一条从拱下穿过的天然通道。",
        "受风的一面只剩低矮树群，背风的巨冠向同一方向伸展。",
        "古树围着一片幽深的谷地，树根之间留着通往林间空地的缺口。",
        "白色断崖从海岸升起，海风在灰白的岩面上刻出陡峭的沟壑。",
        "一排排高低不同的玄武岩柱沿岸展开，石柱顶面成片相连。",
        "海角的主脊沉入岸边，弧形岩鳍在它身后接连露出地面。",
        "白色弯崖环抱半圆形海湾，两端的岩嘴一直延伸到水边。",
        "平滑的黑岩穹背贴着海岸延伸，迎海的一端骤然变成垂直陡壁。",
        "低矮的岩梁横过潮汐水道，洞口一侧的残岩探入海中。",
        "两片高耸的浅色岬角隔着狭窄的海口相对，顶面错落如台阶。",
        "海岬一端的岩梁已经坍塌，主洞旁的裂隙和礁石勾出旧岸线。",
        "主晶体从暗色岩台伸出，周围的紫色晶簇由内向外倾斜展开。",
        "高大的蓝冰晶棱在两侧错开，中央一根浅色冰矛指向天空。",
        "青绿矿晶从狭长的嶙峋石岭里长出，晶刃错落斜倚于岩缝两边。",
        "粉红晶柱分布在谷地两侧，晶棱之间留出宽宽的中央走廊。",
        "晶体沿着一道残缺的圆环长出，向外倾斜的尖端描出弧线。",
        "倾斜的巨晶在高处嵌入另一片晶簇，脚下的岩隙留着一条通向远方的窄路。",
        "蓝紫色晶刃沿着弯曲的裂隙排成两列，主刃明显高过两旁。",
        "彩色晶簇分布在环形坑壁四周，坑心的浅色晶体高出外圈。"
    };
    private WonderWilds(){}
    static double shape(int id,double x,double z,double n,double f,WonderColumn col){
        return switch(id/8){
            case 4 -> karst(id%8,x,z,n,f,col);
            case 5 -> grove(id%8,x,z,n,f,col);
            case 6 -> cape(id%8,x,z,n,f,col);
            default -> crystals(id%8,x,z,n,f,col);
        };
    }
    static double xy(double x,double z){return sqrt(x*x+z*z);}
    static double sq(double d){return d*d;}
    static double cone(double d,double r){return max(0,1-d/r);}
    static double mesa(double d,double r){return 1-smooth(.73*r,r,d);}
    static double riverChannel(double x,double z,double n,double f){
        return z+.113*sin(6*x)+.023*n+.004*f;
    }
    static double karst(int v,double x,double z,double n,double f,WonderColumn c){
        if(v!=5 && v!=2) {
            x+=.039*noise(718+v,4*x,3*z)+.010*f;
            z+=.048*noise(497+v,3*x,4*z)-.021*n;
        }
        double r=xy(x,z), t=atan2(z,x), h=.124*cone(r,.91), rim=1-smooth(.59,.88,r);
        if(v==1)h+=.41*mesa(abs(r-.52-.08*n-.052*sin(5*t)),.19)*(.86+.17*sin(7*t))*smooth(.01,.23,abs(x+.17*z));
        double channel=v==2?abs(riverChannel(x,z,n,f)):0;
        if(v==2){
            // A split karst canyon. Two roof remnants follow the bedding; the
            // lowest channel is left clear both under and between the roofs.
            h=(.64+.16*sin(7*x+z)+.11*n)*smooth(.037,.184,channel)*mesa(channel,.48)*rim;
        }
        if(v==3)h+=.54*pow(max(0,cos(t+10*r+1.2*n)),2)*rim;
        if(v==4){
            double ridge=r+.052*sin(6*t)+.068*n;
            h+=.25*mesa(abs(ridge-.65),.135)+.94*pow(cone(xy(x+.13*z,z*1.13)+.021*n,.308),.42);
        }
        if(v==6){
            double wash=abs(x-.16*sin(7*z)-.11*z);
            double q=cone(xy((x+.21*z)*.89,(z+.06)*1.08)+.082*n+.023*f,.86);
            double ledge=8.77*pow(q,.71);
            double steps=floor(ledge)+smooth(.59,.96,ledge-floor(ledge));
            return (steps/9+q*.051)*(1-.43*cone(wash,.143)*smooth(.04,.61,z));
        }
        if(v==5 && c.weathered)return vaults(x,z,n,f,c,h);
        double step=v==5?.30:v==7?.147:.213;
        int i=(int)floor(x/step+.5),j=(int)floor(z/step+.5);
        for(int a=i-1;a<=i+1;a++)for(int b=j-1;b<=j+1;b++){
            long k=hash(235649+v,a,b);
            double cx=(a+.56*(rand(k)-.5))*step,cz=(b+.56*(rand(k*157)-.5))*step;
            double l=xy(cx,cz);
            if(l>.77 || v==1&&l<.39 || v==2&&abs(cz+.09*sin(6*cx))<.2 || v==4&&l<.51)continue;
            double w=step*(.39+.25*rand(k*743))*(1+(v==5?.014:.13)*f);
            double u=x-cx+(.38*rand(k*419)-.19)*(z-cz);
            if(v==7)u+=(z-cz)*(.31*sin(7*i+11*j))+.19*w*f;
            double q=xy(u,(z-cz)*(.90+.21*rand(k*277)))/w;
            if(v==7)q*=1+.13*cos(5*atan2(z-cz,u))+f*.11;
            if(q>1.2)continue;
            double amp=(.52+.52*rand(k*817))*(1-.44*l);
            if(v==3)amp*=.29+.78*pow(max(0,cos(atan2(cz,cx)+10*l)),2);
            if(v==4)amp*=.72;
            if(a==0&&b==0)amp=1.02;
            double profile=v==7 ? .36+.93*rand(k*367) : .28+.33*rand(k*19);
            double up=amp*(.78*pow(cone(q,1.09),profile)+.22*cone(q,1.2));
            if(v==5&&q<1&&amp*(1-.20*q*q)>h) {
                up=amp*(1-.20*q*q);
                if(q>.29+.125*rand(k*19))c.gap(.074+.095*amp*cone(q,1),up*(.54+.233*q));
            }
            h=max(h,up);
        }
        h*=1+.067*n+.038*f;
        if(v==2){
            double width=.105+.017*sin(16*x)+.013*n;
            double span=max(.197-abs(x+.244),.103-abs(x-.226))+.016*n+.007*f;
            h*=smooth(.028,.142,channel);
            if(span>0 && channel<.248){
                double brow=.757+.089*cos(11*x)+.066*n+.025*f;
                h=max(h,(brow-.13*sq(channel/.248)-.093*(1-smooth(0,.08,span)))*smooth(.248,.175,channel));
                if(channel<width)c.gap(0,.398*sqrt(1-sq(channel/width)));
            }
        }
        return h;
    }

    // Oblique strata, fluted buttresses and an eroded, tapered lip. Only the highest
    // overlapping shelf owns a column's opening. The surrounding talus stays low.
    private static double vaults(double x,double z,double n,double f,WonderColumn c,double ground){
        double step=.30, best=ground, bottom=0, foot=ground;
        int i=(int)floor(x/step+.5),j=(int)floor(z/step+.5);
        for(int a=i-1;a<=i+1;a++)for(int b=j-1;b<=j+1;b++){
            long k=hash(235654,a,b);
            double cx=(a+.56*(rand(k)-.5))*step,cz=(b+.56*(rand(k*157)-.5))*step;
            double l=xy(cx,cz);
            if(l>.77)continue;
            double w=step*(.41+.22*rand(k*743));
            double u=(x-cx+.27*(z-cz))/w,v=(z-cz)*(.81+.31*rand(k*277))/w;
            double d=xy(u,v);
            if(d>1.48)continue;
            double theta=atan2(v,u)+6*rand(k*199);
            double wave=sin(3*theta+.7*d)+.67*sin(5*theta-1.5*d)+.35*sin(9*theta+2.1*d);
            double q=d*(1+.089*wave+.041*n+.009*f);
            double amp=a==0&&b==0?1.01:(.52+.52*rand(k*817))*(1-.40*l);
            double rib=pow(max(0,cos(6*theta+2.2*d+.8*n)),3);
            double fork=pow(max(0,cos(11*theta-4*d+.4*f)),4);
            double spine=.28+.075*wave+.078*rand(k*19)+.038*n;
            double flare=1-smooth(spine,1.16,q);
            double root=amp*flare*(.075+.22*rib+.083*fork+.047*n);
            foot=max(foot,root);
            if(q>=1)continue;
            double shelf=.082*sin(theta*3+q*2)+.053*v+.045*n+.023*f;
            double roof=amp*(.97-.12*q*q-.19*smooth(.59,1,q)+shelf);
            if(roof<=best)continue;
            double span=smooth(spine,spine+.33,q);
            double drop=(.11*fork+.28*rib)*flare;
            double vault=amp*(.19+.34*sqrt(span)+.055*q+shelf-drop);
            best=roof;
            bottom=q<spine+.095*rib?0:min(roof-.058,vault);
        }
        if(bottom>foot+.02)c.gap(foot,bottom);
        return max(best,foot);
    }

    static double grove(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z), best=0, lower=1, buttress=0;
        boolean trunk=false,limb=false;
        int count=switch(v){case 0 -> 1;case 1 -> 2;case 3 -> 17;case 5 -> 3;case 7 -> 10;default -> 22;};
        for(int i=0;i<count;i++){
            long k=hash(456190+v,i,77);
            double a=i*2.4, dist=i==0?0:.27+.52*rand(k);
            double cx=dist*cos(a),cz=dist*sin(a);
            double h=i==0?1:.34+.49*rand(k*59),w=h*.39;
            switch(v){
                case 0 -> w=.72;
                case 1 -> {cx=i==0?-.32:.32;cz=i==0?-.08:.07;w=.46;h=1-i*.16;}
                case 3 -> w=.19*h;
                case 4 -> {cx=copySign(.22+.66*abs(cx),cx);cz*=.94;w=h*.35;}
                case 5 -> {cx=(i-1)*.394;cz=abs(i-1)*.067;w=.341;h=.88+.16*(1-abs(i-1));}
                case 6 -> {h*=1-.45*cx;w=h*.31;}
                case 7 -> {
                    double theta=i*PI/5+.109*sin(i*3.7);
                    cx=(.55+.08*cos(1.8*i))*cos(theta);cz=(.55+.056*sin(2.4*i))*sin(theta);
                    h=.59+.42*rand(k);w=.24+.094*rand(k*77);
                }
                default -> { }
            }
            if(v==2||v==4){cx*=.81;cz*=.81;w*=.88;}
            if(v==6||v==7){cx*=.88;cz*=.88;w*=.89;}
            double u=x-cx,b=z-cz;
            if(abs(u)>w*1.7||abs(b)>w*1.4)continue;
            double d=xy(u,b)/w,ang=atan2(b,u);
            double q=xy(u-(v==6?w*.49:0),b*(v==6?1.6:1))/w;
            // Crown edges are braided, never a row of identical domes. Keep
            // the spoke roots broader than a cell even at the smallest scale.
            double branch=pow(max(0,cos(7*ang+1.4*d)),3);
            double fluting=.088*sin(7*ang+.78*d)+.041*cos(13*ang)+.019*sin(23*ang);
            q*=1+fluting+.047*n+.014*f;
            double bole=.158+.034*sin(8*ang)+.018*n+.012*f;
            if(v==0)bole+=.055;
            double fork=pow(max(0,cos(13*ang-4*d+.72*n)),4);
            if(c.weathered)bole+=.048*branch+.029*fork+.016*sin(4*ang+1.7*d);
            boolean wood=d<bole;
            double aerial=0;
            if(v==0){
                double drop=.57+.091*cos(4*ang);
                if(c.weathered) {
                    double separation=hypot((d-drop)*1.12,.14*sin((9*ang+.44)*.5));
                    double core=.030+.012*sin(5*ang)+.007*f;
                    if(separation<core)wood=true;
                    aerial=1-smooth(core,.116,separation);
                } else if(abs(d-drop)<.043+.014*sin(5*ang)&&cos(9*ang+.44)>.967)wood=true;
            }
            if(q>=1&&!wood)continue;
            // Buttresses flare from a narrow trunk into a ribbed system of roots.
            if(d<.79) {
                double foot=.244*h*cone(d,.79)*pow(max(0,cos(8*ang+2*d)),3);
                if(c.weathered)foot+=h*((.24*branch+.13*fork+.046)*cone(d,.84)+.215*aerial*aerial);
                buttress=max(buttress,foot);
            }
            double crown=.055*sin(9*ang+4*q)*q+.029*cos(16*ang-1.8*q)*q;
            double top=h*(1-.32*q*q+.051*f+.068*n+crown);
            double bot=h*(.41+.17*q+.036*f-.236*branch*(1-q));
            if(v==3){
                // Tiered fir boughs, with the outside tiers sloping down.
                double ring=5.5*q+.19*sin(7*ang);
                top=h*(1-.58*q+.052*sin(2*PI*ring)+.037*f);
                bot=h*(.24+.096*q);
            }
            if(v==2||v==4){top-=h*.119*q;bot-=h*.084;}
            if(v==5){
                double span=abs(sin(PI*(x+.394)/.394));
                bot=.288+.254*span+.084*q+.021*f;
            }
            if(!wood && v!=3){
                // Feather the outside of each crown into overlapping sprays.
                // Never combine one tree's high cap with a fixed low ceiling
                // across all of its neighbours.
                double tip=smooth(.57,1,q);
                double tuft=.043*cos(18*ang+6*q)+.025*sin(26*ang-3*q);
                double fringe=h*(.569+.037*n+.034*f+.062*sin(7*ang));
                if(v==5)fringe=.562+.071*sin(7*ang)+.031*f;
                if(v==2||v==4)fringe-=h*.111;
                top+=(fringe-top)*tip+h*tuft*q*(1-tip);
                bot+=(fringe-.058-bot)*tip;
            }
            if(c.weathered && !wood) {
                double spread=1-smooth(.27,.94,q);
                double rib=spread*(branch+.53*fork);
                bot-=h*(.187*aerial*aerial+.114*rib+.105*cone(d,.54)+.022*sin(5*ang+6*q));
                if(bot<lower)limb=rib>.31 || aerial>.14;
            }
            // A minimum lip connects overlapping branches after height quantization.
            top=max(top,bot+.059);
            if(wood)trunk=true;
            best=max(best,top);lower=min(lower,bot);
        }
        if(best<=0)return .088*cone(r,.88)*(1+.14*n);
        if(!trunk){
            double roots=max(buttress,.043*cone(r,.92)+.018*n+.014*f);
            c.gap(max(0,roots),min(best-.055,lower));
        }
        c.paint(trunk?9:limb?8:7);
        return best;
    }

    static double cape(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z),edge=z-.09*sin(6*x)+.05*n+.013*f, h=0;
        double rim=1-smooth(.56,.92,r);
        double gouge=abs(noise(619+v,19*x+3*z,z*7.2));
        double fissure=.11*(.52-gouge)+.033*f+.062*n;
        switch(v){
            case 0 -> {
                double ledge=edge+.19+.04*sin(14*x+z);
                h=mesa(abs(ledge),.42)*(.774+.14*cos(7*x)+.095*sin(16*x)-.21*z)*rim;
                h=max(h,.46*mesa(abs(ledge-.11),.43)*rim*smooth(.02,.22,abs(x-.22*edge)));
            }
            case 1 -> {
                double a=(x+.086*z+.017*n)*18,b=(z+.031*n)*18,high=0;
                for(int j=(int)floor(b)-1;j<=b+1;j++){
                    int i=(int)round(a-(j&1)*.5);
                    double u=abs(a-i-(j&1)*.5),w=abs(b-j);
                    if(max(u,w*.85+.46*u)<.50)
                        high=max(high,(.58+.23*rand(hash(516,i,j))+.141*sin(.52*i)-.38*z)*rim);
                }
                h=max(high, .22*rim)*mesa(abs(edge+.09),.42);
            }
            case 2 -> {
                double v0=z-.213*sin(4*x)-.041*n;
                double fin=.5+.5*cos(27*x+1.37*sin(6*x)+n);
                h=(.066+.89*pow(fin,.51))*(1-.34*x)*pow(cone(abs(v0),.217+.038*sin(17*x)),.57)*rim;
            }
            case 3 -> {
                double d=xy(x-.13*z,(z-.32)*1.12)+.065*n+.021*f;
                double breach=1-.57*cone(abs(x+.37*z-.28),.24)*smooth(.071,.48,z);
                h=mesa(abs(d-.62),.24)*(.77+.14*sin(7*atan2(z-.32,x))+.13*n)*rim*breach;
            }
            case 4 -> {
                double hump=xy(x*.74,(z+.064-.13*x)*1.09)+.04*n;
                h=pow(cone(hump,.67),.72)*(1-smooth(.12,.22,edge+.11*x))*(.98+.09*n);
                h=max(h,.39*cone(xy(x+.47,z+.17),.36));
            }
            case 5,7 -> {return WonderErosion.shape(v+48,x,z,n,f,c);}
            case 6 -> {
                double u=abs(x-.07*sin(6*z)+.03*n);
                h=mesa(abs(u-.367-.025*n),.284)*rim*(.74+.14*cos(5*z)+.14*n+.14*x);
                double terrace=10*h;
                h=(floor(terrace)+smooth(.29,.86,terrace-floor(terrace)))/10;
            }
        }
        return max(0,h*(1+fissure));
    }

    static double crystals(int v,double x,double z,double n,double f,WonderColumn c){
        // Mineral seams rise out of a weathered valley. Keep the prisms
        // faceted and vary their aspect, tilt, order and exposed length.
        double r=xy(x+.18*z,z), base=.21*cone(r,.91);
        if(v==4||v==7)base=.19*mesa(abs(r-.5-.074*n),.289);
        double fault=abs(z-.16*sin(6*x+v)-.053*n);
        double shelf=.26*pow(cone(fault,.307),.86)*(1-smooth(.36,.89,r));
        if(v==5)shelf*=smooth(.13,.33,abs(x));
        if(v==3)shelf*=smooth(.08,.27,abs(x));
        base=max(base,shelf)*(1+.37*n+.17*f);
        base=max(base,.124*cone(r,.915));
        double top=base,low=Double.POSITIVE_INFINITY;
        int shade=0;
        int count=switch(v){case 2 -> 9;case 5 -> 2;case 6 -> 14;default -> 18;};
        for(int i=0;i<count;i++){
            long k=hash(843+v,i,9);
            double angle=2.4*i, dist=i==0?0:.15+.39*rand(k);
            double h=i==0?1:.32+.48*rand(k*39);
            double rad=i==0?.124:.05+.077*rand(k*971);
            double lean=i==0?.07:.09+.22*rand(k*647);
            int color=10;
            double cx=dist*cos(angle),cz=dist*sin(angle);
            switch(v){
                case 1 -> {color=i==0?11:12;rad*=.73;lean*=.58;}
                case 2 -> {
                    angle=(i<4?PI:0)+.281*sin(5*i);
                    cx=(i-4)*.096;cz=.095*sin(7*i);
                    lean=abs(i-4)*.074+.076*rand(k);
                    h=.93-.051*pow(abs(i-4),1.48)+.096*cos(3*i);
                    color=13;rad=.083+.017*cos(i*4.8);
                }
                case 3 -> {cx=copySign(.25+abs(cx)*.56,cx);color=14;lean*=.47;}
                case 4 -> {
                    angle=i*.304+.41+.061*sin(13*i);
                    cx=(.52+.08*sin(5*i))*cos(angle);cz=(.51+.064*cos(8*i))*sin(angle);
                    h=.69+.21*cos(angle*3)+.11*sin(4*i);rad=.098+.023*sin(7*i);
                    lean=.081+.069*rand(k);color=i%3==0?12:10;
                }
                case 5 -> {
                    cx=i==0?-.37:.415;cz=i==0?-.022:.031;
                    lean=i==0?.412:.495;angle=i==0?.033:PI+.09;
                    h=i==0?.985:.864;rad=i==0?.145:.132;color=i==0?10:12;
                }
                case 6 -> {
                    cx=(i%7-3)*.186;cz=.19*sin(6*cx)+(i/7-.5)*.25;
                    angle=1.23+.32*sin(4*i);lean=.107+.117*rand(k);
                    h=1-.14*abs(i%7-3)-.18*(i/7)+.073*cos(i*5.7);rad=.107+.019*sin(7*i);
                    color=i<7?12:10;
                }
                case 7 -> {
                    if(i>0){cx=(.48+.081*sin(i*1.6))*cos(angle);cz=(.45+.086*cos(i*2.1))*sin(angle);}
                    color=10+(i+1)%5;lean*=.53;
                }
                default -> { }
            }
            double u=x-cx,b=z-cz;
            if(abs(u)>rad*1.4+lean||abs(b)>rad*1.4+lean)continue;
            // Intersect the vertical ray with the six planes of a tilted prism and
            // its six sloping tip facets. Local t=0 at the foot, t=1 at the tip.
            double ca=cos(angle),sa=sin(angle);
            double along=u*ca+b*sa, across=b*ca-u*sa;
            double l=0,m=1;
            for(int j=0;j<6&&m>=l;j++){
                double co=NX[j],a=along*co+across*NZ[j],s=lean*co;
                if(s>1e-9)l=max(l,(a-rad)/s);
                else if(s< -1e-9)m=min(m,(a-rad)/s);
                else if(a>rad)m=-1;
                double slope=rad*4.4-s;
                if(slope>1e-9)m=min(m,(rad*4.4-a)/slope);
                else if(slope< -1e-9)l=max(l,(rad*4.4-a)/slope);
            }
            if(m<=l || m<.01)continue;
            double hi=h*m;
            low=min(low,h*l);
            if(hi>top){top=hi;shade=color;}
        }
        if(shade!=0){
            c.paint(shade);
            double rock=max(0,base+.023*n+.09*sin(x*13+3*z)*cos(7*z)*base+.014*f-.016);
            if(low>rock+.012)c.gap(rock,min(top-.026,low));
        }
        return top;
    }
    private static final double[] NX={1,.5,-.5,-1,-.5,.5};
    private static final double[] NZ={0,.8660254,.8660254,0,-.8660254,-.8660254};
}
