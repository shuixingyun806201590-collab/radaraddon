package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/** The first four families of continental relief. All dimensions are fractions of the
 * local radius and elevation range. Columns are independent of chunk visitation order. */
final class WonderMassifs {
    private WonderMassifs() {}

    static final String[] NAMES = {
        "白昼之冠", "双刃冰川", "锯齿天脊", "裂镜冰原", "七曜雪峰", "长舌冰瀑", "北风孤角", "雪山剧场",
        "余烬天池", "并火双环", "断壁熔湖", "黑岩管风琴", "灰烬列岛", "赤脉盾山", "灰脊山口", "雷鸣裂隙",
        "赤沙长峡", "王座孤台", "落日马蹄湾", "万卷崖", "大地指纹", "荒漠舰队", "针塔谷地", "螺旋天坑",
        "云阙天门", "双月石廊", "悬空石脊", "回声岩窗", "群峰长廊", "巨象汲水", "天琴裂拱", "交错天桥"
    };
    static final String[] NOTES = {
        "四条锋利的雪脊从白色主峰放射展开，峰脚埋进深灰色岩坡。",
        "蓝色冰川从两列陡峭的雪峰间蜿蜒流出，谷口宽得像一片湖。",
        "狭长的刀脊上依次升起高低错落的尖峰，背坡也有一列短脊。",
        "高处的冰原裂成数道深蓝冰缝，陡直的冰壁朝山脚逐级退去。",
        "七座雪峰沿冰斗错落分布，两道低鞍给林间留出进山的路。",
        "冰舌从高处积雪槽伸出，翻过几道陡坎后在山口铺成扇形。",
        "岩角一侧近乎直立，另一侧拖着弯曲的积雪山梁伸向山脚。",
        "马蹄形雪壁围住宽阔的冰斗，冰斗前方两条山梁夹成谷口。",
        "火山口内壁层层下陷，黑色环脊深处露出仍然发亮的凝固熔岩。",
        "两个相互咬合的火口共用一段狭窄山脊，侧峰上也有暗红的余烬。",
        "半圈火山壁被撕开一道缺口，冷却的熔岩沿缺口向平地摊开。",
        "熔岩冷却后留下深色岩塞，石柱沿山脊两侧高低错落，像一架管风琴。",
        "一串大小火山锥沿断裂带升起，彼此之间只有低缓的灰烬坡。",
        "盾形山体山顶较平，几道赤红岩脉顺着放射状沟槽伸向山脚。",
        "火山一侧坍塌，裸露的黑岩尖峰夹住余烬谷，山口外几条石脊渐次沉入林地。",
        "黑色断崖分列裂谷两侧，深处的赤色岩缝从山脚一路伸向远方。",
        "红岩台地被弯曲峡谷切成两半，层层退台露出黄白相间的岩带。",
        "宽肩石台上叠着两层更小的台地，突出的岩柱守在左右两侧。",
        "一道马蹄形深谷绕过高耸的红色岩芯，留下狭长的陆桥。",
        "几片高大的砂岩墙彼此平行，陡壁间只留下一线蜿蜒的通路。",
        "弯曲的红岩层时隐时现，深沟截断了几道平行的岩脊。",
        "长短不一的平顶石山散落在旱原上，最长的一座向前伸出尖角。",
        "谷地中央耸立一簇细长石笋，岩柱顶端是侵蚀后留下的坚硬石帽。",
        "一条红色坡道从外缘盘旋向下，尽头藏着一处低洼的岩盆。",
        "两列倾斜山脊在高处交汇，灰白岩梁下的拱洞直通山后的幽谷。",
        "大小两道红色石拱共用中央岩柱，远看像两轮并排的弯月。",
        "两面相对的峭壁间横着一条细长石脊，桥面随着岩层起伏。",
        "岩脊深处留着一扇透光的天然石窗，低处的石阶向两侧山脚散开。",
        "连续三座石拱撑起一整条长岭，拱下各有一条通往山后的路。",
        "红色岩山向侧面探出一条弯曲的长鼻，鼻尖一直落到谷底。",
        "三根尖峰托着两道高而窄的石拱，阳光从弦缝般的深谷穿过。",
        "两道天然石梁斜向交会，中央的岩墩把桥下分成几条通道。"
    };

    static double shape(int id,double x,double z,double noise,double fine,WonderColumn col) {
        // Broad folds push valleys off axis. Avoid a second sharp warp on the
        // arches, where the underside and the piers must share their footprint.
        double detail=.058*noise+.024*fine;
        if(id<24){
            x+=.067*WonderSite.noise(1057+id,3.9*x,3.6*z)+.018*WonderSite.noise(737+id,13*x,8*z);
            z+=.066*WonderSite.noise(4612+id,3.2*x,3.8*z)+.019*WonderSite.noise(296+id,9*x,14*z);
        }
        double h=switch(id/8) {
            case 0 -> ice(id,x,z,detail,col);
            case 1 -> basalt(id,x,z,detail,col);
            case 2 -> desert(id,x,z,detail,col);
            case 3 -> bridge(id,x,z,detail,col);
            default -> throw new IllegalArgumentException("Massif "+id);
        };
        if(h<=0)return 0;
        if(id>=24)return min(1.10,h);
        double grooves=abs(WonderSite.noise(731+id,x*19+z*3.7,z*8-x*2.2));
        double cut=(.42-grooves)*(id<16?.105:.067)+.015*fine;
        return min(1.10,max(0,h*(1+detail)+cut*fade(.02,.34,h)));
    }

    private static double sq(double x) {return x*x;}
    private static double len(double x,double z) {return sqrt(x*x+z*z);}
    private static double cone(double x,double z,double a,double b) {return max(0,1-len(x/a,z/b));}
    private static double fade(double start,double end,double t) {
        double v=max(0,min(1,(t-start)/(end-start)));
        return v*v*(3-2*v);
    }
    private static double table(double x,double z,double a,double b,double shoulder) {
        return 1-fade(shoulder,1,len(x/a,z/b));
    }
    private static double ridge(double d,double width) {return max(0,1-abs(d)/width);}
    private static double bow(double d) {return sqrt(max(0,1-d*d));}
    // Broken spurs radiate from a summit. The height vanishes before the
    // bounding ellipse so independent spurs can be combined without a rim.
    private static double spur(double x,double z,double width,double depth,double tilt){
        double u=(x+tilt*z)/width, v=z/depth;
        double r=len(u,v);
        if(r>=1.38)return 0;
        double a=atan2(u,v);
        double fan=.117*sin(5*a+.65)+.071*sin(9*a+tilt*23)+.049*sin(17*a-2*r)+.024*sin(27*a+r);
        double q=r*(1+fan*fade(.02,.51,r));
        return max(0,1-.85*pow(q,.91))*(1-fade(.64,1.38,r));
    }
    private static double ice(int id,double x,double z,double d,WonderColumn col) {
        double r=len(x,z), a=atan2(z,x);
        double h;
        switch(id) {
            case 0 -> {
                double rib=abs(cos(2*a+.28+r*.45));
                h=max(spur(x,z,.73,.71,-.15),1.03*max(0,1-r*(1.96-.83*pow(rib,4))));
                h=max(h,.58*spur(x+.37,z+.19,.46,.43,.48));
                h=max(h,.73*spur(x-.42,z+.16,.41,.44,-.27));
                h=max(h,.41*spur(x+.20,z-.46,.37,.32,.21));
                if(rib>.88&&h>.44)col.paint(4);
            }
            case 1 -> {
                double u=x-.086*sin(5.7*z)-.044*z;
                double valley=.074+.086*fade(-.57,.66,z)+.026*sin(9*z);
                double left=max(1.035*spur(u+.337,z+.21,.39,.69,.03),.81*spur(u+.39,z-.26,.35,.43,-.21));
                double right=max(.93*spur(u-.33,z+.05,.37,.73,-.06),.84*spur(u-.29,z+.46,.42,.33,.31));
                double crest=.61-.28*z+.14*cos(26*z+1.1)+.089*sin(17*z);
                double blade=crest*ridge(abs(u)-.327,.162)*(1-fade(.38,.75,abs(z)));
                h=max(blade,max(left,right))*fade(.56*valley,1.29*valley,abs(u));
                double moraine=abs(u)+.011*cos(19*z)+.006*sin(41*z);
                double stream=(.54-.50*fade(-.59,.80,z))*table(u,z,valley*1.36,.83,.75);
                if(stream>h) {
                    h=stream+.024*abs(sin(u*44+z))+min(0,.022*cos(z*67+u*9)-.011);
                    col.paint(moraine>valley*.87?4:6);
                }
            }
            case 2 -> {
                double ridge=z-.18*sin(3.6*x);
                double teeth=.86-.21*abs(sin(x*13.0+.7))+.14*cos(11*x)+.096*sin(49*x);
                h=max(0,teeth+(.12-.35*abs(x))-abs(ridge)*(2.28+.84*cos(22*x+z*6)));
                h*=1-fade(.46,.91,abs(x));
                h=max(h,.72*spur(x+.09,z+.39,.74,.32,.37));
                h=max(h,.62*spur(x-.25,z-.42,.49,.29,-.16));
                h=max(h,.57*spur(x+.46,z-.21,.38,.44,.32));
                if(h>.43&&abs(ridge)<.083)col.paint(4);
            }
            case 3 -> {
                double g=z-.14*sin(4*x)-d;
                double floor=.80-.15*g-.13*fade(.04,.1,g)-.19*fade(.31,.39,g)-.16*fade(.49,.57,g);
                double fissure=abs(sin(x*13+z*2.12+sin(7*z)*.43+2.8*x*x));
                double ice=table(x+.08*g,z,.79,.76,.48)*(floor-(.28-.1*g)*(1-fade(.08,.33,fissure)));
                double peaks=max(.96*spur(x+.41,z+.41,.42,.43,.17),.87*spur(x-.46,z+.23,.36,.62,-.22));
                h=max(peaks,ice);
                if(ice>=peaks)col.paint(fissure<.44?6:4);
            }
            case 4 -> {
                h=.28*table(x,z,.73,.65,.61);
                for(int i=0;i<7;i++){
                    double q=i*2*PI/7-.2+.18*cos(4*i);
                    double u=x-(.48+.13*sin(8*i))*cos(q),v=z-(.42+.079*cos(3*i))*sin(q);
                    h=max(h,(.84-.19*sin(q)+.082*cos(3*q))*spur(u,v,.39,.47,.37*sin(3*i)));
                }
                double saddle=ridge(x+.043*sin(7*z),.176)*fade(.23,.63,z);
                h*=1-.67*saddle;
                if(h<=.31&&r<.41)col.paint(6);
            }
            case 5 -> {
                double u=x-.11*sin(4*z), f=abs(u), sill=z+.35*u+.42*d;
                double lip=.84-.12*fade(-.47,-.36,sill)-.27*fade(-.24,-.14,sill)-.23*fade(.09,.18,sill)-.17*fade(.39,.53,sill);
                double width=.116+.174*fade(.13,.70,z)+.031*sin(11*z);
                double tongue=lip*table(u,z,width,.8,.71)-.053*abs(sin(37*u-5*z));
                h=max(1.02*spur(u-.32,z+.42,.43,.62,-.12),.91*spur(u+.34,z+.19,.43,.76,.08));
                h=max(h,.67*spur(u-.31,z-.17,.38,.65,-.36));
                if(tongue>h){h=tongue;col.paint(f<.09||lip<.5?6:4);}
            }
            case 6 -> {
                double u=x+.23-.52*sq(z+.13);
                h=max(0,1.09-abs(z+.11)*1.67-max(-u*1.67,u*6.4));
                h=max(h,.82*spur(x-.13,z+.26,.58,.44,.36));
                h=max(h,.64*spur(u+.09,z-.29,.36,.56,-.15));
                h=max(h,.49*spur(x-.45,z+.19,.41,.51,-.55));
                if(u<0&&h>.39)col.paint(4);
            }
            default -> {
                double ring=ridge(r-.54-.039*sin(6*a),.35);
                h=ring*(.89-.15*sin(a)+.08*cos(7*a))*(1-fade(.04,.6,z));
                h=max(h,.29*table(x,z,.48,.62,.58));
                h=max(h,.97*spur(x-.16,z+.51,.46,.32,-.45));
                h=max(h,.91*spur(x+.51,z+.07,.37,.51,.18));
                if(r<.38&&h<.33)col.paint(6);
            }
        }
        return h+max(0,.073-.13*r+.73*d);
    }

    /** Craters have independent inner and outer slopes. The solid red bed is always
     * below the rim, so the hot-rock inlay cannot leak down the outer scree. */
    private static double crater(double r,double rim,double reach,double floor) {
        return r<rim ? floor+(1-floor)*fade(.52*rim,rim,r) : pow(max(0,(reach-r)/(reach-rim)),1.44);
    }

    private static double basalt(int id,double x,double z,double d,WonderColumn col) {
        double a=atan2(z,x);
        double r=len(x+.11*z,z*1.09);
        double ravine=abs(sin(7*a+.53*sin(13*a+2*r)+1.5*r));
        r+=r*(.079*sin(5*a)+.037*cos(12*a)+.077*ravine)*fade(.08,.61,r);
        double h;
        switch(id) {
            case 8 -> {
                double rim=.29+.023*sin(6*a);
                h=crater(r,rim,1,.46)*(.85-.086*sin(a)+.093*cos(3*a)+.047*cos(9*a));
                if(r<.18+d*.35)col.paint(3);
                if(r>rim)h*=1-.12*sq(sin(7*a+3*r))*fade(.36,.52,r);
            }
            case 9 -> {
                double l=len(x+.288,z+.08-.24*x)*(1+.09*sin(11*x+14*z));
                double s=len(x-.27,z-.09+.23*x)*(1+.085*cos(15*x-13*z));
                h=max(crater(l,.203,.69,.49)*(.93+.09*cos(14*z)),.76*crater(s,.183,.64,.35)*(1-.15*x+.07*cos(17*x)));
                if(l<.114||s<.098)col.paint(3);
            }
            case 10 -> {
                double u=x-.17*sin(4*z+.35);
                double vent=fade(.09,.25,abs(u));
                h=crater(r,.428,.91,.38)*(1-.85*(1-vent)*fade(.1,.39,z));
                double flow=(.37-.35*fade(.06,.86,z))*table(u,z,.14,.88,.64);
                if(z>0 && flow>=h)h=flow;
                if(r<.24||z>.09&&abs(u)<.073+.025*cos(16*z)&&z<.77)col.paint(3);
            }
            case 11 -> {
                double plug=.209+.025*cos(11*a)+.037*cos(5*a);
                h=.53*spur(x,z,.90,.74,-.25)+(.48+.12*sin(x*24+4*z))*(1-fade(plug*.54,plug,r));
                for(int i=-5;i<=5;i++){
                    double u=x-.119*i-.055*cos(i*4.6),v=z-.195*sin(i*2.9)-.35*x;
                    double pillar=.81-.086*abs(i)+.123*cos(i*4.3);
                    h=max(h,pillar*table(u-.23*v,v,.121,.14,.57));
                }
                if(r<plug)col.paint(1);
            }
            case 12 -> {
                double l=len(x+.48,z+.22), m=len(x-.01,z+.065), s=len(x-.45,z-.18);
                h=max(.69*crater(l,.124,.43,.53),crater(m,.15,.52,.54));
                h=max(h,.61*crater(s,.13,.39,.51));
                h=max(h,.4*crater(len(x+.34,z-.36),.078,.31,.5));
                if(l<.07||m<.089||s<.068)col.paint(3);
            }
            case 13 -> {
                double veins=abs(sin(4*a+.85*sin(9*r)+1.1*r));
                h=.95*(1-fade(.11,.92,r))+.073*cos(5*a)*r;
                h-=.052*(1-fade(.07,.21,veins));
                if((veins<.135&&r<.79)||r<.11)col.paint(3);
                if(veins<.18&&r>.81)h=0;
            }
            case 14 -> {
                // The young cone cuts an older broken caldera. Its open face
                // drains down a wandering ash-filled gully between two spurs.
                double u=x-.065+.18*z, v=z+.19;
                double ring=len(u/.595,v/.427)+d;
                double floor=.204*(1-fade(.64,1.45,ring));
                double arc=(.53+.117*cos(5*a)+.089*cos(11*a)+d)*ridge(ring-.93,.45);
                h=(arc+floor)*(1-fade(.054,.427,v));
                h=max(h,1.033*spur(u-.048,v-.025,.43,.54,-.15));
                h=max(h,.827*spur(u+.29,v+.105,.36,.36,.37));
                h=max(h,.726*spur(u-.366,v-.106,.31,.42,-.19));
                h=max(h,.623*spur(x+.506,z+.074,.37,.61,.35));
                h=max(h,.585*spur(x-.523,z-.18,.32,.57,-.31));
                double run=abs(x-.051-.083*sin(7*z));
                double cut=fade(.035,.21,run)*fade(.04,.22,z);
                h=max(h,.46*cut*max(0,1-len(x/.57,(z-.14)/.62)));
                if(z>.116 && z<.37 && run<.018+.22*d && h<.24)col.paint(3);
            }
            default -> {
                double u=x-.139*sin(z*6.5)-.05*cos(z*8);
                double shoulder=abs(u);
                h=(.73-.14*z+.19*cos(10*z))*table(x,z,.73,.82,.37);
                h*=.144+.856*fade(.083,.151,shoulder);
                if(shoulder<.056&&abs(z)<.73)col.paint(3);
                else if(shoulder<.26)col.paint(1);
            }
        }
        h*=1-.125*(1-fade(0,.47,ravine))*fade(.16,.48,r);
        return h+.053*spur(x,z,.96,.89,.21);
    }

    private static double mesa(double x,double z,double width,double depth) {
        double u=x/width, v=z/depth;
        double r=len(u-.24*v,v);
        double shelf=r+.06*sin(9*u+7*v)+.044*sin(15*v-4*u);
        return .30*(1-fade(.26,1.12,r))+.47*(1-fade(.46,.66,shelf))+.23*(1-fade(.27,.45,r+.11*v));
    }

    private static double desert(int id,double x,double z,double d,WonderColumn col) {
        double r=len(x,z), a=atan2(z,x), h;
        switch(id) {
            case 16 -> {
                double u=abs(x-.144*sin(6*z)-.087*sin(3.9*z))-.29*d;
                double bank=.016+.32*fade(.072,.126,u)+.28*fade(.15,.27,u)+.29*fade(.29,.42,u);
                double wash=1-.34*ridge(z+.11*sin(7*x)+.34*d,.13)*fade(.09,.29,x);
                h=bank*table(x+.18*z,z,.935,.884,.57)*(.94-.18*z+.061*sin(x*8))*wash;
            }
            case 17 -> {
                h=mesa(x+.06,z+.07,.76,.69);
                h=max(h,.67*mesa(x-.48,z,.276,.31));
                h=max(h,.51*mesa(x+.5,z-.23,.185,.27));
                h=max(h,.38*mesa(x-.24,z-.41,.234,.229));
            }
            case 18 -> {
                double u=x+.083*sin(5*z)+.023;
                double valley=abs(len(u,min(z+.072,0))-.319-.035*sin(z*6));
                h=(.048+.59*fade(.063,.134,valley)+.19*fade(.16,.27,valley))*table(x-.15*z,z,.89,.885,.59);
                h*=.92-.28*z;
                if(valley<.05&&z<.61)col.paint(2);
            }
            case 19 -> {
                double u=z+.103*sin(5*x)+.15*x;
                h=0;
                for(int i=-2;i<=2;i++){
                    double t=u-.232*i+.041*sin(8*x+1.9*i);
                    double slab=table(x-.09*i,t,.831-.09*abs(i),.118,.49);
                    h=max(h,slab*(.84-.11*i+.093*cos(x*7+i*3.1)-.3*abs(x)));
                }
            }
            case 20 -> {
                double u=len(x+.22*z,1.16*z)+.044*sin(a*4+r*4)+.03*sin(a*7);
                double layers=.53+.47*sq(cos(u*17+.9*sin(a*2)));
                double rift=abs(x+.17*sin(6*z)-.35*z);
                h=layers*max(0,1.07-u)*(.39+.61*fade(.02,.115,rift));
                h=max(h,.96*mesa(x,z,.19,.197));
            }
            case 21 -> {
                h=mesa(x,z+.09,.189,.756);
                h=max(h,.74*mesa(x+.326,z+.205,.223,.551));
                h=max(h,.51*mesa(x-.324,z-.26,.19,.46));
                h=max(h,.63*mesa(x-.37,z+.367,.289,.423));
                h=max(h,.401*mesa(x+.58,z+.12,.154,.373));
            }
            case 22 -> {
                h=0;
                for(int i=0;i<14;i++){
                    double u=i*2.4, spread=.157*sqrt(i);
                    double dist=len(x-spread*cos(u),z-spread*sin(u));
                    double width=.095+.022*sin(i*4.1);
                    double taper=.27*ridge(dist,width*2.1)+.55*(1-fade(.42*width,width,dist));
                    double cap=.18*(1-fade(.36*width,.53*width,dist));
                    double needle=(1.02-.94*spread+.13*sin(u))*(taper+cap);
                    h=max(h,needle+.076*ridge(dist,width*1.65));
                    if(dist<.49*width&&i%3==2)col.paint(2);
                }
                h=max(h,.22*cone(x,z,.91,.83));
            }
            default -> {
                double path=r*2.56-a/(2*PI);
                double frac=path-floor(path);
                double steps=frac-fade(.89,.998,frac);
                double mantle=table(x+.12*z,z,.937,.85,.59);
                double breach=1-.81*ridge(x+.089*sin(z*7),.256)*fade(.13,.6,z);
                h=(.084+.89*fade(.03,.59,r)+.227*(steps-.39)*fade(.05,.22,r))*mantle*breach;
            }
        }
        return h+.069*spur(x,z,.97,.88,.12);
    }

    /**
     * Arch profile in the local longitudinal section. The underside is independent
     * of the span's thickness in z, so its mouth stays open at both ends.
     * Nearby piers always have material down to the original terrain.
     */
    private static double bridge(int id,double x,double z,double d,WonderColumn col) {
        double h, low=0, high=0;
        // Gentle warping keeps the span continuous and lets the contours of
        // the pier and its opening follow the same folds.
        x+=.023*sin(7*z+.42*id)+.009*sin(17*z+.4);
        z+=.022*sin(9*x+.7*id)+.008*cos(19*x);
        switch(id) {
            case 24 -> {
                // An inclined limestone spine. The lower flanks reach into the
                // valley, but stop short of the through-route along local Z.
                double u=x-.044+.117*z+.021*sin(8*z);
                double v=z-.37*x*x+.12*x-.023*sin(11*x);
                double w=.251-.16*d+.013*sin(19*v);
                double drape=.017*sin(22*x+2*z)+.014*sin(37*x+4*v);
                double left=spur(u+.394,z+.04,.28,.454,.33);
                double right=spur(u-.361,z-.04,.264,.396,-.23);
                double spurL=spur(x+.63,z-.138,.31,.53,.31);
                double spurR=spur(x-.649,z+.13,.25,.491,-.17);
                h=max(max(1.08*left,.984*right),max(.744*spurL,.82*spurR));
                double shoulder=max(ridge(u+.408,.26),ridge(u-.375,.236));
                double thick=.105+.122*abs(u)+.023*sin(18*u)+.168*d+.009*sin(51*u);
                // Fluted secondary crests break the straight skyline of the old span.
                double crest=.046*sin(17*x+3*v)+.027*cos(39*x)+.023*sin(61*x-3*v);
                double apron=.77*pow(shoulder,.52)*(1-fade(.106,.444,abs(v)));
                h=max(h,apron)*fade(.159,.279,abs(u));
                if(abs(u)<.52 && abs(v)<thick){
                    double cap=.76-.092*u+drape+.173*shoulder+crest;
                    cap+=.075*fade(.16,.33,abs(u))*cos(7*v);
                    h=max(h,cap-.088*sq(v/thick));
                    double bore=sqrt(max(0,1-pow(abs(u/w),1.45)));
                    high=(.513+.18*d)*bore+.068*fade(0,.39,bore);
                }
            }
            case 25 -> {
                double v=z-.07*sin(5*x);
                double u=x<.073 ? (x+.246)/.294 : (x-.346)/.213;
                double l=bow(u);
                h=max(.67*spur(x+.6,v,.364,.423,.14),.78*spur(x-.652,v,.311,.428,-.12));
                h=max(h,.72*spur(x-.092,v,.181,.391,.09));
                if(abs(x)<.71 && abs(v)<.129+.035*cos(14*x)) {
                    h=max(h,.47+.37*l-.17*x-.46*abs(v)+.046*sin(23*x));
                }
                high=(x<.073?.608:.485)*l;
            }
            case 26 -> {
                double v=z-.16*sin(x*4.37);
                h=max(mesa(x+.552,z+.136,.427,.662),.844*mesa(x-.544,z-.11,.523,.52));
                h=max(h,.68*spur(x+.50,z-.27,.34,.54,-.3));
                if(abs(x)<.57&&abs(v)<.076+.026*cos(15*x)){
                    double beam=.698-.097*x-.024*cos(12*x);
                    h=max(h,beam+.07-.19*abs(v));
                    high=(beam-.083)*(1-fade(.257,.444,abs(x)));
                }
            }
            case 27 -> {
                double u=x+.025*sin(z*8);
                double q=bow((u+.35*d)/.292);
                h=max(.83*spur(u+.45,z,.416,.523,.20),.67*spur(u-.462,z,.424,.516,-.14));
                if(abs(u)<.591&&abs(z)<.184+.058*cos(10*u)){
                    h=max(h,.84+.19*cos(4*u)-.42*abs(z));
                    low=.436-.316*q+.038*sin(12*x);
                    high=.436+.335*q+.038*sin(12*x);
                }
            }
            case 28 -> {
                double v=z+.091*cos(6*x);
                double u=(x<-.263?x+.506:x>.263?x-.506:x);
                double window=bow(u/(abs(x)<.263?.19:.15));
                h=.83*spur(abs(x)-.738,v,.281,.346,.18);
                h=max(h,.685*spur(abs(x)-.246,v,.206,.343,-.14));
                if(abs(x)<.813&&abs(v)<.129+.032*sin(17*x)){
                    h=max(h,.87+.119*cos(4*x)-.63*abs(v));
                    high=(abs(x)<.263?.67:.45)*window;
                }
            }
            case 29 -> {
                double v=z-.109*sin(5*x);
                double q=(x-.244)/.292;
                h=max(mesa(x+.335,z,.649,.725),.49*spur(x-.595,v,.261,.356,.17))*fade(.128,.234,abs(x-.244));
                if(x>-.416&&x<.686&&abs(v)<.155-.084*x+.061*cos(9*x)){
                    h=max(h,.795-.408*x+.069*cos(11*x)-.7*abs(v));
                    high=.438*bow(q);
                }
            }
            case 30 -> {
                double v=z+.04*sin(x*10);
                double u=(abs(x)-.245)/.169;
                h=max(1.058*spur(x,v,.22,.439,-.05),(.96-.15*x)*spur(abs(x)-.498,v,.325,.41,.15))*fade(.085,.175,abs(abs(x)-.245));
                if(abs(x)<.545&&abs(v)<.106+.026*sin(x*15)){
                    h=max(h,.842+.083*cos(x*10)-abs(v)*.363);
                    high=.643*sqrt(bow(u));
                }
            }
            default -> {
                // Two crossed spans share the central plug. One arch per column.
                double v=min(abs(z-.57*x),abs(z+.64*x));
                double u=(abs(x)-.325)/.228;
                double wing=len(abs(x)-.581,abs(z)-.354);
                h=max(mesa(x,z,.349,.403),(.82-.34*z)*mesa(wing,0,.318,.3))*fade(.095,.184,abs(abs(x)-.325));
                if(abs(x)<.66&&v<.116+.028*sin(18*x)) {
                    h=max(h,.75+.056*cos(9*x)-.15*z-.18*v);
                    high=.518*bow(u);
                }
            }
        }
        double flute=(.047*sin(24*x+8*z)+.025*sin(41*x+3*z))*(id==24?.53:1);
        // Protect the roof after adding the surface folds, so a deep groove
        // cannot slice the span down to a single isolated voxel.
        h=min(1.10,h*(1+d)+flute*fade(.15,.65,h));
        if(high>low&&h>low+.089)col.gap(low,min(h-.083,high));
        return h;
    }
}
