package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;

/** Multi-centre formations. All scatter is keyed by local feature, never by chunk. */
final class WonderWilds {
    static final String[] NAMES={
        "千峰云海","天坑王冠","双壁一线天","盘龙石脊","孤峰盆地","巨菌石林","九叠翠台","落星石阵",
        "擎天古榕","相思双树","万花丘","北地杉王","绯樱之谷","根桥森林","风剪林海","树冠环礁",
        "白垩海角","风琴石岸","沉龙列屿","月牙海湾","鲸背岬","回潮洞","雪壁双岬","海蚀长廊",
        "紫晶王座","寒星冰矛","孔雀石扇","蔷薇晶谷","碎月晶环","倒悬晶桥","极光石刃","彩晶陨坑"
    };
    static final String[] NOTES={
        "数十座披着青苔的石峰从同一片谷地拔起，狭长小径从峰脚间穿过。",
        "近乎闭合的岩冠环抱低谷，风化后的几处缺口成为天然山门。",
        "两面陡壁在谷底只隔一道弯曲的窄缝，向上看能看见一线天空。",
        "峰丛沿回旋山脊逐级起伏，从高处能看到整条山脊的走向。",
        "主峰从环形低地中央拔起，外围一圈矮峰像围墙一样收住视线。",
        "一簇簇上宽下窄的石蘑菇遮住山道，岩帽下面留有大片阴影。",
        "宽大的石灰岩阶沿山势铺开，起伏的苔色台面一直叠到主峰。",
        "粗细不同的尖塔散在外缘，中心几座细长岩针远远高过整个石林。",
        "庞大的树冠向四方铺开，古榕主干和数条支柱根之间可以穿行。",
        "两株巨树隔谷相望，宽阔的树冠在高处接到一起。",
        "低矮的花树簇拥着几株古木，高低错落的冠面间有细小的花色斑点。",
        "针叶树冠层层收尖，主杉像一根巨大的矛尖穿出周围的林海。",
        "浅色树干撑起粉色冠层，谷底留出一道蜿蜒的林间空地。",
        "粗壮的拱根托着林冠，地面有一条从拱下穿过的天然通道。",
        "受风的一面只剩低矮树群，背风的巨冠向同一方向伸展。",
        "古树围成一圈，穿过巨大的树干就能进入中央的林间空地。",
        "白崖像刀切一样从海岸升起，灰白岩带沿海角逐渐下沉。",
        "一排排高低不同的玄武岩柱沿岸展开，石柱顶面成片相连。",
        "海角的主脊沉入岸边，弧形岩鳍在它身后接连露出地面。",
        "白色弯崖环抱半圆形海湾，两端的岩嘴一直延伸到水边。",
        "平滑的黑岩穹背贴着海岸延伸，迎海的一端骤然变成垂直陡壁。",
        "拱形海蚀洞穿过岩壁，低处的洞口能望见另一侧的天光。",
        "两片高耸的浅色岬角隔着狭窄的海口相对，顶面错落如台阶。",
        "海岸岩梁下并排开着好几个大洞，岩柱将长廊分成一个个石室。",
        "主晶体从暗色岩台伸出，周围的紫色晶簇由内向外倾斜展开。",
        "高大的蓝冰晶棱在两侧错开，中央一根浅色冰矛指向天空。",
        "青色矿晶沿同一道岩缝向两侧展开，远看像一面倾斜的折扇。",
        "粉红晶柱分布在谷地两侧，晶棱之间留出宽宽的中央走廊。",
        "晶体沿着一道残缺的圆环长出，向外倾斜的尖端描出弧线。",
        "两簇斜长的巨晶在高处相接，底部围出一扇透光的三角形石门。",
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
    static double cone(double d,double r){return max(0,1-d/r);}
    static double mesa(double d,double r){return 1-smooth(.73*r,r,d);}
    static double karst(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z), t=atan2(z,x), h=.13*cone(r,.89), rim=1-smooth(.64,.88,r);
        if(v==1)h+=.46*mesa(abs(r-.52-.04*n),.17)*(.86+.14*sin(7*t))*smooth(-.05,.18,abs(x+.17*z));
        if(v==2){
            double u=abs(z+.09*sin(6*x)+.04*n);
            h+=(.59+.18*sin(7*x+z)+.06*n)*smooth(.026,.11,u)*mesa(u,.48)*rim;
        }
        if(v==3)h+=.52*pow(max(0,cos(t+10*r)),2)*rim;
        if(v==4)h+=.28*mesa(abs(r-.65),.15)+.94*mesa(r,.23)*(.97+.03*n);
        if(v==6){
            double q=cone(xy(x*.89,z*1.1)+.07*n,.86);
            return floor(9.3*pow(q,.69))/9+q*.045;
        }
        double step=v==5?.30:v==7?.147:.213;
        int i=(int)floor(x/step+.5),j=(int)floor(z/step+.5);
        for(int a=i-1;a<=i+1;a++)for(int b=j-1;b<=j+1;b++){
            long k=hash(235649+v,a,b);
            double cx=(a+.56*(rand(k)-.5))*step,cz=(b+.56*(rand(k*157)-.5))*step;
            double l=xy(cx,cz);
            if(l>.77 || v==1&&l<.39 || v==2&&abs(cz+.09*sin(6*cx))<.2 || v==4&&l<.51)continue;
            double w=step*(.39+.25*rand(k*743))*(1+(v==5?.012:.10)*f);
            double q=xy(x-cx,z-cz)/w;
            if(q>1.2)continue;
            double amp=(.52+.52*rand(k*817))*(1-.44*l);
            if(v==3)amp*=.29+.78*pow(max(0,cos(atan2(cz,cx)+10*l)),2);
            if(v==4)amp*=.72;
            if(a==0&&b==0)amp=1.02;
            double up=amp*(v==7?pow(cone(q,.89),1.7):pow(cone(q,1.09),.34));
            if(v==5&&q<1&&amp*(1-.16*q*q)>h) {
                up=amp*(1-.16*q*q);
                if(q>.33)c.gap(.065,up*(.59+.22*q));
            }
            h=max(h,up);
        }
        return h*(1+.047*n+.027*f);
    }

    static double grove(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z), best=0, lower=1, buttress=0;
        boolean trunk=false;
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
                case 5 -> {cx=(i-1)*.46;cz=abs(i-1)*.07;w=.41;h=.88+.16*(1-abs(i-1));}
                case 6 -> {h*=1-.45*cx;w=h*.31;}
                case 7 -> {cx=.55*cos(i*PI/5);cz=.55*sin(i*PI/5);h=.65+.36*rand(k);w=.31;}
                default -> { }
            }
            if(v==2||v==4){cx*=.81;cz*=.81;w*=.88;}
            if(v==6||v==7){cx*=.88;cz*=.88;w*=.89;}
            double u=x-cx,b=z-cz;
            if(abs(u)>w*1.7||abs(b)>w*1.4)continue;
            double d=xy(u,b)/w,ang=atan2(b,u);
            double q=xy(u-(v==6?w*.49:0),b*(v==6?1.6:1))/w;
            q*=1+.078*sin(7*ang)+.034*cos(13*ang)+.017*n+.003*f;
            double bole=.156+.025*sin(8*ang)+.017*n;
            if(v==0)bole+=.07;
            boolean wood=d<bole;
            if(v==0&&abs(d-.61)<.044&&cos(9*ang)>.977)wood=true;
            if(q>=1&&!wood)continue;
            // Buttresses flare from a narrow trunk into a ribbed system of roots.
            if(d>.14&&d<.65) {
                double foot=.14*h*cone(d,.65)*pow(max(0,cos(8*ang+2*d)),3);
                buttress=max(buttress,foot);
            }
            double top=h*(1-.29*q*q+.032*f+.052*n+.042*sin(8*ang)*q);
            double bot=h*(.41+.22*q+.03*f-.13*pow(max(0,cos(7*ang)),4)*(1-q));
            if(v==3){top=h*(1-.58*q+.042*sin(21*q));bot=h*(.24+.11*q);}
            if(v==2||v==4){top-=h*.13*q;bot-=h*.07;}
            if(v==5)bot=.23+.26*abs(sin(PI*(x+.46)/.46));
            if(wood)trunk=true;
            best=max(best,top);lower=min(lower,bot);
        }
        if(best<=0)return .088*cone(r,.88)*(1+.14*n);
        if(!trunk){
            double roots=max(buttress,.043*cone(r,.92)+.018*n+.014*f);
            c.gap(max(0,roots),min(best-.055,v==2?min(.225,lower):lower));
        }
        c.paint(trunk?9:7);
        return best;
    }

    static double cape(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z),edge=z-.09*sin(6*x)+.05*n, h=0;
        double rim=1-smooth(.59,.89,r);
        switch(v){
            case 0 -> h=mesa(abs(edge+.19),.42)*(.81+.14*cos(7*x)+.08*n)*rim;
            case 1 -> {
                double a=x*14,b=z*14,high=0;
                for(int j=(int)floor(b)-1;j<=b+1;j++){
                    int i=(int)round(a-(j&1)*.5);
                    double u=abs(a-i-(j&1)*.5),w=abs(b-j);
                    if(max(u,w*.85+.46*u)<.50)
                        high=max(high,(.53+.30*rand(hash(516,i,j))+.16*sin(.63*i))*rim);
                }
                h=max(high, .22*rim)*mesa(abs(edge+.09),.42);
            }
            case 2 -> {
                double v0=z-.24*sin(4*x);
                h=(.13+.93*pow(.5+.5*cos(27*x),.52))*pow(cone(abs(v0),.17),.47)*rim;
            }
            case 3 -> {
                double d=xy(x,(z-.32)*1.12);
                h=mesa(abs(d-.61),.22)*(.87+.10*sin(7*atan2(z-.32,x))+.10*n)*rim;
            }
            case 4 -> h=pow(cone(xy(x*.75,(z+.06)*1.04),.67),.65)*(1-smooth(.13,.19,edge+.11*x))*(.96+.07*n);
            case 5,7 -> {
                double q=v==5?abs(x+.045*n)/.35:abs(x-.355*round(x/.355))/.138;
                if(v==7&&abs(x)>.51)q=2;
                double cliff=v==5?.285:.185;
                if(abs(edge)>cliff)return 0;
                h=rim*(.92+.065*cos(8*x)+.065*n-.13*abs(edge)/cliff);
                if(q<1&&h>.04)c.gap(0,h*.79*sqrt(1-q*q));
            }
            case 6 -> {
                double u=abs(x-.07*sin(6*z)+.03*n);
                h=mesa(abs(u-.37),.27)*rim*(.78+.16*cos(5*z)+.08*n);
                h=floor(h*14)/14;
            }
        }
        return max(0,h*(1+.023*f));
    }

    static double crystals(int v,double x,double z,double n,double f,WonderColumn c){
        double r=xy(x,z), base=.16*cone(r,.88);
        if(v==4||v==7)base=.16*mesa(abs(r-.5),.26);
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
                case 2 -> {angle=i<4?PI:0;cx=(i-4)*.086;cz=.035*sin(7*i);lean=abs(i-4)*.11;h=1-.045*pow(abs(i-4),1.48);color=13;rad=.086;}
                case 3 -> {cx=copySign(.25+abs(cx)*.56,cx);color=14;lean*=.47;}
                case 4 -> {angle=i*.309+.4;cx=.54*cos(angle);cz=.54*sin(angle);h=.73+.22*cos(angle*3);rad=.092;lean=.13;color=i%3==0?12:10;}
                case 5 -> {cx=i==0?-.42:.42;cz=0;lean=.48;angle=i==0?0:PI;h=1;rad=.135;color=i==0?10:12;}
                case 6 -> {cx=(i%7-3)*.186;cz=.19*sin(6*cx)+(i/7-.5)*.25;angle=1.23;lean=.17;h=1-.14*abs(i%7-3)-.18*(i/7);rad=.115;color=i<7?12:10;}
                case 7 -> {if(i>0){cx=.47*cos(angle);cz=.47*sin(angle);}color=10+(i+1)%5;lean*=.53;}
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
            double rock=max(0,base+.042*n+.065*sin(x*13+3*z)*cos(7*z)*base+.023*f-.018);
            if(low>rock+.012)c.gap(rock,min(top-.026,low));
        }
        return top;
    }
    private static final double[] NX={1,.5,-.5,-1,-.5,.5};
    private static final double[] NZ={0,.8660254,.8660254,0,-.8660254,-.8660254};
}
