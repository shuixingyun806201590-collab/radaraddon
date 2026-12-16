package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/** The first four families of continental relief. All dimensions are fractions of the
 * local radius and elevation range. Columns are independent of chunk visitation order. */
final class WonderMassifs {
    private WonderMassifs() {}

    static final String[] NAMES = {
        "白昼之冠", "双刃冰川", "锯齿天脊", "裂镜冰原", "七曜雪峰", "长舌冰瀑", "北风孤角", "雪山剧场",
        "余烬天池", "并火双环", "断壁熔湖", "黑曜巨柱", "灰烬列岛", "赤脉盾山", "冷却之眼", "雷鸣裂隙",
        "赤沙长峡", "王座孤台", "落日马蹄湾", "万卷崖", "大地指纹", "荒漠舰队", "针塔谷地", "螺旋天坑",
        "云阙天门", "双月石廊", "悬空石脊", "回声岩窗", "群峰长廊", "巨象汲水", "天琴裂拱", "交错天桥"
    };
    static final String[] NOTES = {
        "四条锋利的雪脊从白色主峰放射展开，峰脚埋进深灰色岩坡。",
        "蓝色冰川从两列陡峭的雪峰间蜿蜒流出，谷口宽得像一片湖。",
        "狭长的刀脊上依次升起高低错落的尖峰，背坡也有一列短脊。",
        "高处的冰原裂成数道深蓝冰缝，陡直的冰壁朝山脚逐级退去。",
        "七座雪峰围绕一片冰盆错落分布，近处的低鞍留出进山的路。",
        "冰舌从高处积雪槽伸出，翻过几道陡坎后在山口铺成扇形。",
        "岩角一侧近乎直立，另一侧拖着弯曲的积雪山梁伸向山脚。",
        "马蹄形雪壁围住宽阔的冰斗，冰斗前方两条山梁夹成谷口。",
        "火山口内壁层层下陷，黑色环脊深处露出仍然发亮的凝固熔岩。",
        "两个相互咬合的火口共用一段狭窄山脊，侧峰上也有暗红的余烬。",
        "半圈火山壁被撕开一道缺口，冷却的熔岩沿缺口向平地摊开。",
        "锥形山麓中央伸出巨大的深色岩塞，四周像管风琴一样高低参差。",
        "一串大小火山锥沿断裂带升起，彼此之间只有低缓的灰烬坡。",
        "盾形山体山顶较平，几道赤红岩脉顺着放射状沟槽伸向山脚。",
        "外圈环山内还有一座陡峭的火山锥，山脚围着一道暗红色岩环。",
        "黑色断崖分列裂谷两侧，深处的赤色岩缝从山脚一路伸向远方。",
        "红岩台地被弯曲峡谷切成两半，层层退台露出黄白相间的岩带。",
        "宽肩石台上叠着两层更小的台地，突出的岩柱守在左右两侧。",
        "一道马蹄形深谷绕过高耸的红色岩芯，留下狭长的陆桥。",
        "几片高大的砂岩墙彼此平行，陡壁间只留下一线蜿蜒的通路。",
        "弯曲的岩层在山坡上形成一串同心的凸脊，像地表留下的指纹。",
        "长短不一的平顶石山散落在旱原上，最长的一座向前伸出尖角。",
        "谷地中央耸立一簇细长石笋，岩柱顶端是侵蚀后留下的坚硬石帽。",
        "一条红色坡道从外缘盘旋向下，尽头藏着一处低洼的岩盆。",
        "两座青灰山峰在高空连为一体，下面留出一扇贯通山体的大门。",
        "大小两道红色石拱共用中央岩柱，远看像两轮并排的弯月。",
        "两面相对的峭壁间横着一条细长石脊，桥面随着岩层起伏。",
        "圆形巨窗悬在深色山墙中间，窗底还有一道能走上去的石台。",
        "连续三座石拱撑起一整条长岭，拱下各有一条通往山后的路。",
        "红色岩山向侧面探出一条弯曲的长鼻，鼻尖一直落到谷底。",
        "三根尖峰托着两道高而窄的石拱，阳光从弦缝般的深谷穿过。",
        "两道天然石梁斜向交会，中央的岩墩把桥下分成几条通道。"
    };

    static double shape(int id,double x,double z,double noise,double fine,WonderColumn col) {
        double detail=.045*noise+.018*fine;
        double h=switch(id/8) {
            case 0 -> ice(id,x,z,detail,col);
            case 1 -> basalt(id,x,z,detail,col);
            case 2 -> desert(id,x,z,detail,col);
            case 3 -> bridge(id,x,z,detail,col);
            default -> throw new IllegalArgumentException("Massif "+id);
        };
        return min(1.10,max(0,h*(1+detail)));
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
    private static double ice(int id,double x,double z,double d,WonderColumn col) {
        double r=len(x,z), a=atan2(z,x);
        double h;
        switch(id) {
            case 0 -> {
                double rib=abs(cos(2*a+.28+r*.45));
                h=1.09*max(0,1-r*(1.92-.84*pow(rib,4)));
                h=max(h,.47*cone(x+.37,z+.19,.46,.43));
                h=max(h,.58*cone(x-.42,z+.16,.41,.44));
                if(rib>.88&&h>.44)col.paint(4);
            }
            case 1 -> {
                double u=x-.105*sin(z*5.7);
                double valley=.105+.115*fade(-.63,.64,z);
                h=max(1.06*cone(u+.334,z+.24,.54,.78),.94*cone(u-.35,z,.42,.81));
                h=max(h,.68*cone(u+.46,z-.29,.34,.56));
                h=max(h,.76*cone(u-.27,z+.44,.45,.36));
                double stream=(.48-.43*fade(-.48,.74,z))*table(u,z,valley*1.46,.81,.79);
                if(stream>h||abs(u)<valley&&stream>.04) {
                    h=stream+.025*abs(cos(u*39+z)); col.paint(6);
                }
            }
            case 2 -> {
                double ridge=z-.18*sin(3.6*x);
                double teeth=.76+.21*cos(x*24.0+.7)+.095*cos(11*x);
                h=max(0,teeth*.78+(.31-.45*abs(x))-abs(ridge)*2.8);
                h*=1-fade(.59,.9,abs(x));
                h=max(h,.72*cone(x+.09,z+.39,.83,.32));
                if(h>.43&&abs(ridge)<.083)col.paint(4);
            }
            case 3 -> {
                double floor=.88-.12*z-.14*fade(.04,.1,z)-.14*fade(.31,.37,z)-.18*fade(.49,.56,z);
                double fissure=abs(sin(x*15+z*2.12+sin(7*z)*.39));
                h=table(x,z,.82,.76,.73)*(floor-(.43-.11*z)*(1-fade(.08,.39,fissure)));
                col.paint(fissure<.45?6:4);
            }
            case 4 -> {
                h=.31*table(x,z,.73,.65,.61);
                for(int i=0;i<7;i++){
                    double q=i*2*PI/7-.2;
                    double u=x-.48*cos(q),v=z-.42*sin(q);
                    h=max(h,(.88-.22*sin(q)+.08*cos(3*q))*cone(u,v,.33,.39));
                }
                if(h<=.31&&r<.41)col.paint(6);
            }
            case 5 -> {
                double u=x-.11*sin(4*z), f=abs(u);
                double lip=.94-.19*fade(-.44,-.38,z)-.25*fade(-.19,-.11,z)-.24*fade(.13,.2,z)-.2*fade(.42,.5,z);
                double tongue=lip*table(u,z,.17+.26*fade(-.2,.72,z),.81,.85);
                h=max(1.06*cone(u-.32,z+.42,.39,.61),.88*cone(u+.39,z+.19,.39,.78));
                if(tongue>h){h=tongue;col.paint(f<.09||lip<.5?6:4);}
            }
            case 6 -> {
                double u=x+.23-.52*sq(z+.13);
                h=max(0,1.09-abs(z+.11)*1.67-max(-u*1.67,u*6.4));
                h=max(h,.82*cone(x-.13,z+.26,.58,.44));
                h=max(h,.64*cone(u+.09,z-.29,.36,.66));
                if(u<0&&h>.39)col.paint(4);
            }
            default -> {
                double ring=ridge(r-.54-.039*sin(6*a),.35);
                h=ring*(.89-.15*sin(a)+.08*cos(7*a))*(1-fade(.04,.6,z));
                h=max(h,.29*table(x,z,.48,.62,.58));
                if(r<.38&&h<.33)col.paint(6);
            }
        }
        return h+max(0,.11-.16*r+abs(d));
    }

    /** Craters have independent inner and outer slopes. The solid red bed is always
     * below the rim, so the hot-rock inlay cannot leak down the outer scree. */
    private static double crater(double r,double rim,double reach,double floor) {
        return r<rim ? floor+(1-floor)*fade(.52*rim,rim,r) : max(0,(reach-r)/(reach-rim));
    }

    private static double basalt(int id,double x,double z,double d,WonderColumn col) {
        double r=len(x,z), a=atan2(z,x);
        double h;
        switch(id) {
            case 8 -> {
                double rim=.325+.019*sin(6*a);
                h=crater(r,rim,.91,.47)*(.93+.08*cos(3*a)+.035*cos(9*a));
                if(r<.18+d*.35)col.paint(3);
                if(r>rim)h*=1-.12*sq(sin(7*a+3*r))*fade(.36,.52,r);
            }
            case 9 -> {
                double l=len(x+.288,z+.08),s=len(x-.27,z-.09);
                h=max(crater(l,.203,.64,.49),.76*crater(s,.183,.62,.35));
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
                double plug=.214+.028*cos(11*a)+.034*cos(5*a);
                h=.35*cone(x,z,.93,.91)+(.64+.066*cos(9*a))*(1-fade(plug*.83,plug,r));
                for(int i=0;i<8;i++){
                    double q=i*PI/4;
                    h=max(h,(.42+.14*cos(i*4.3))*table(x-.36*cos(q),z-.31*sin(q),.095,.103,.78));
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
                double outer=crater(r,.58,.9,.24)*(.68-.17*sin(a)+.091*cos(a*5));
                h=max(outer,1.065*cone(x+.047,z+.04,.325,.32));
                if(r>.292 && r<.35+.4*d)col.paint(3);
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
        return h+.064*cone(x,z,.96,.94);
    }

    private static double mesa(double x,double z,double width,double depth) {
        double r=len(x/width,z/depth);
        return .24*(1-fade(.48,1,r))+.56*(1-fade(.51,.63,r))+.2*(1-fade(.28,.38,r));
    }

    private static double desert(int id,double x,double z,double d,WonderColumn col) {
        double r=len(x,z), a=atan2(z,x), h;
        switch(id) {
            case 16 -> {
                double u=abs(x-.137*sin(6*z)-.107*sin(3.9*z));
                double bank=.05+.32*fade(.052,.1,u)+.28*fade(.17,.22,u)+.29*fade(.25,.35,u);
                h=bank*table(x,z,.935,.823,.74)*(.92-.18*z+.06*sin(x*8));
            }
            case 17 -> {
                h=mesa(x+.06,z+.07,.76,.69);
                h=max(h,.67*mesa(x-.48,z,.276,.31));
                h=max(h,.51*mesa(x+.5,z-.23,.185,.27));
                h=max(h,.38*mesa(x-.24,z-.41,.234,.229));
            }
            case 18 -> {
                double u=abs(x)-.315+.045*sin(6*z);
                double valley=z<-.072 ? abs(len(x,z+.072)-.32) : abs(u);
                h=(.17+.63*fade(.064,.126,valley)+.12*fade(.16,.21,valley))*table(x,z,.89,.885,.73);
                h*=.92-.28*z;
                if(valley<.05&&z<.61)col.paint(2);
            }
            case 19 -> {
                double u=z+.103*sin(5*x)+.15*x;
                h=0;
                for(int i=-2;i<=2;i++){
                    double t=u-.23*i;
                    double slab=table(x-.09*i,t,.831-.09*abs(i),.103,.68);
                    h=max(h,slab*(.84-.11*i+.093*cos(x*7+i*3.1)-.3*abs(x)));
                }
            }
            case 20 -> {
                double u=r+.055*sin(a*4+r*4)+.035*sin(a*7);
                double layers=.45+.55*sq(cos(u*19+.8*sin(a*2)));
                h=layers*max(0,1.05-u)*table(x,z,.932,.91,.73);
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
                    double needle=(1.05-.98*spread+.105*sin(u))*(1-fade(.61*width,width,dist));
                    h=max(h,needle+.08*ridge(dist,width*1.65));
                    if(dist<.49*width&&i%3==2)col.paint(2);
                }
                h=max(h,.22*cone(x,z,.91,.83));
            }
            default -> {
                double path=r*2.56-a/(2*PI);
                double frac=path-floor(path);
                double steps=frac-fade(.89,.998,frac);
                h=(.125+.91*fade(.06,.71,r)+.225*(steps-.4)*fade(.05,.22,r))*table(x,z,.937,.94,.777);
            }
        }
        return h+.067*cone(x,z,.968,.95);
    }

    /**
     * Arch profile in the local longitudinal section. The underside is independent
     * of the span's thickness in z, so its mouth stays open at both ends.
     * Nearby piers always have material down to the original terrain.
     */
    private static double bridge(int id,double x,double z,double d,WonderColumn col) {
        double h, low=0, high=0;
        switch(id) {
            case 24 -> {
                double u=x+.028*sin(9*z);
                double w=.228-.32*d;
                double sides=max(cone(u-.39,z,.49,.5),.89*cone(u+.42,z,.48,.57));
                double cap=.757+.18*abs(u)+.064*cos(12*u)-.68*abs(z);
                if(abs(u)<.5&&abs(z)<.179+.012*cos(14*u)) {
                    h=max(sides,cap);
                    high=.54*bow(u/w);
                } else h=sides*fade(.152,.27,abs(u));
            }
            case 25 -> {
                double v=z-.07*sin(5*x);
                double u=x<.073 ? (x+.246)/.294 : (x-.346)/.213;
                double l=bow(u);
                h=max(.67*cone(x+.6,v,.364,.423),.78*cone(x-.652,v,.311,.428));
                h=max(h,.72*cone(x-.092,v,.181,.391));
                if(abs(x)<.71 && abs(v)<.129+.035*cos(14*x)) {
                    h=max(h,.41+.48*l-.17*x-.45*abs(v));
                }
                high=(x<.073?.608:.485)*l;
            }
            case 26 -> {
                double v=z-.16*sin(x*4.37);
                h=max(mesa(x+.552,z+.136,.427,.662),.844*mesa(x-.544,z-.11,.523,.52));
                if(abs(x)<.57&&abs(v)<.076+.026*cos(15*x)){
                    double beam=.698-.097*x-.024*cos(12*x);
                    h=max(h,beam+.07-.19*abs(v));
                    high=(beam-.083)*(1-fade(.257,.444,abs(x)));
                }
            }
            case 27 -> {
                double u=x+.025*sin(z*8);
                double q=bow(u/.292);
                h=max(.83*cone(u+.45,z,.416,.523),.67*cone(u-.462,z,.424,.516));
                if(abs(u)<.591&&abs(z)<.184+.058*cos(10*u)){
                    h=max(h,.84+.19*cos(4*u)-.42*abs(z));
                    low=.44-.335*q;
                    high=.44+.335*q;
                }
            }
            case 28 -> {
                double v=z+.091*cos(6*x);
                double u=(x<-.263?x+.506:x>.263?x-.506:x);
                double window=bow(u/(abs(x)<.263?.19:.15));
                h=.83*cone(abs(x)-.738,v,.281,.346);
                h=max(h,.685*cone(abs(x)-.246,v,.206,.343));
                if(abs(x)<.813&&abs(v)<.129+.032*sin(17*x)){
                    h=max(h,.87+.119*cos(4*x)-.63*abs(v));
                    high=(abs(x)<.263?.67:.45)*window;
                }
            }
            case 29 -> {
                double v=z-.109*sin(5*x);
                double q=(x-.244)/.292;
                h=max(mesa(x+.335,z,.649,.725),.49*cone(x-.595,v,.261,.356))*fade(.128,.234,abs(x-.244));
                if(x>-.416&&x<.686&&abs(v)<.155-.084*x+.061*cos(9*x)){
                    h=max(h,.795-.408*x+.069*cos(11*x)-.7*abs(v));
                    high=.438*bow(q);
                }
            }
            case 30 -> {
                double v=z+.04*sin(x*10);
                double u=(abs(x)-.245)/.169;
                h=max(1.058*cone(x,v,.22,.439),(.96-.15*x)*cone(abs(x)-.498,v,.325,.41))*fade(.085,.175,abs(abs(x)-.245));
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
        if(high>low&&h>low+.055)col.gap(low,min(h-.046,high));
        return h;
    }
}
