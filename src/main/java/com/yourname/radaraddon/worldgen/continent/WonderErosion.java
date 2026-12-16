package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.WonderSite.*;

/** A jointed ridge cut from both sides. Local X runs along the outcrop and V
 * across it. The two mouths, the narrowest section and the crest have separate
 * profiles. The shape is sampled in constant space, with no neighbour reads. */
final class WonderErosion {
    private WonderErosion(){}

    private static double rib(double x,double width){return max(0,1-abs(x)/width);}
    // An inclined rock spur, with a shallow scree fan below the steeper face.
    private static double spur(double x,double z,double w,double d,double skew){
        double a=(x+skew*z)/w,b=z/d;
        double r=sqrt(a*a+b*b);
        if(r>=1.36)return 0;
        return .63*(1-smooth(.13,.87,r))+.37*max(0,1-r/1.36);
    }
    // A break in the cap rock, bounded by two sets of inclined fracture planes.
    // The lean moves the throat sideways. Faster erosion at the ends exposes
    // the ledges inside and opens one bank more than the other.
    private static double arch(double x,double v,double cx,double left,double right,
                               double rise,double lean,double dip){
        double u=x-cx+lean*v;
        double t=u/(u<0?left:right);
        double edge=abs(t);
        double slit=min(1+dip*t-.125*edge,min(1.32-.82*edge,3.18*(1-edge)));
        return rise*slit;
    }
    static double shape(int id,double x,double z,double n,double f,WonderColumn c){
        boolean sea=id>47;
        // Both rock and void follow the same fault system. Small-scale erosion
        // has a shorter reach than the broad bends of the outcrop.
        long key=23117L+id*173;
        double fault=noise(key,x*8.3+z*2.7,z*5.1);
        double joint=noise(key+53,x*21-z*6,z*9+x*4);
        double scale=noise(key+172,x*49+z*17,z*25);
        double cleft=1-smooth(.03,.23,abs(joint+.22*fault));
        // Long inclined beds cut across a wall instead of tracing each vertical column.
        c.shift=(int)floor(17*x+5*z+4*fault+2.6*n+1.3*f);
        double chip=.031*f+.022*joint+.014*scale+.012*c.vein;
        x+=.014*noise(key+34,7*x,1.75*z)+.006*noise(key+17,22*x,2*z);
        z+=.035*noise(key+11,x*6.1,z*1.4)+.011*noise(key+31,x*18,z*2.3);
        double fold=noise(key+73,8*x,1.3*z);
        double v,depth,crest,cap,flank,base,ceiling;
        // Steep fracture faces need a slower transverse warp. At the outer
        // bend of a diagonal fin the nearest support can be a diagonal voxel away.
        double u=x+.009*joint+.007*f+.003*scale;
        switch(id){
            case 24 -> {
                // A limestone fin above the abbey. One side of the valley
                // has a broken buttress, the opposite wall is set farther back.
                v=z+.082+.11*x-.38*x*x-.045*sin(7*x);
                depth=.164+.045*cos(12*x-.9)+.023*fold;
                crest=.767-.16*x+.073*sin(16*x-.6)+.057*cos(29*x);
                cap=smooth(.82,.37,abs(x));
                flank=max(1.047*spur(x+.338,v-.056,.304,.39,.37),
                        .92*spur(x-.417,v+.07,.282,.418,-.34));
                flank=max(flank,.63*spur(x+.623,v-.063,.292,.501,-.15));
                flank=max(flank,.768*spur(x-.632,v+.071,.223,.473,-.21));
                base=max(.337*spur(x+.255,v-.14,.172,.243,-.27),.235*spur(x-.331,v-.204,.244,.339,-.27));
                ceiling=arch(u,v,.101,.277,.176,.59,-.066,.128);
                ceiling+=.066*rib(u-.142-.11*v,.058)-.103*rib(u+.061+.25*v,.082);
            }
            case 25 -> {
                // The western span collapsed into an open saddle. The smaller window survives.
                v=z+.16*x-.065*cos(7*x+.53);
                depth=.127+.036*sin(13*x)+.03*fold;
                crest=.732-.23*x+.071*sin(x*12)+.062*cos(26*x+.13);
                cap=smooth(.84,.56,abs(x));
                flank=max(.93*spur(x+.531,v-.022,.29,.378,-.39),
                        .721*spur(x-.503,v+.065,.317,.431,.27));
                flank=max(flank,.891*spur(x-.045,v-.038,.207,.271,.26));
                base=max(.336*spur(x+.472,v-.133,.263,.276,-.53),.24*spur(x-.063,v-.159,.232,.30,.11));
                base=max(base,.184*spur(x-.46,v-.148,.196,.302,.29));

                double collapse=smooth(-.396,-.24,u-.15*v)*smooth(-.094,-.221,u-.15*v);
                cap*=1-collapse;
                flank*=1-.925*collapse;
                flank=max(flank,.398*spur(x+.321,v-.119,.089,.152,-.29));
                flank=max(flank,.641*spur(x+.632,v-.151,.214,.285,.453));
                flank=max(flank,.782*spur(x+.447,v+.01,.155,.316,.38));
                base=max(base,.26*spur(x+.217,v+.002,.141,.164,-.083));
                base=max(base,.147*spur(x+.231,v-.163,.164,.227,-.26));
                ceiling=arch(u,v,.286,.113,.168,.49,-.19,.302)-.092*rib(u+.104+.19*v,.068);
            }
            case 26 -> {
                // An isolated ribbon of resistant slate between two spurs.
                v=z-.128*sin(x*4.51)-.033*cos(9*x);
                depth=.103+.027*cos(16*x)+.025*fold;
                crest=.69-.147*x+.056*sin(12*x)+.021*cos(36*x);
                cap=smooth(.85,.52,abs(x));
                flank=max(.96*spur(x+.466,v+.069,.361,.472,-.26),
                        .815*spur(x-.49,v-.122,.331,.517,-.28));
                flank=max(flank,.618*spur(x+.637,v-.19,.258,.393,.09));
                base=max(.319*spur(x+.355,v-.245,.244,.269,.233),.214*spur(x-.444,v-.206,.243,.368,-.26));
                ceiling=arch(u,v,-.036,.31,.422,.598,-.08,-.15);
                ceiling=max(ceiling,arch(u,v,.175,.318,.167,.512,.21,-.05));
                ceiling-=.057*rib(u-.039+.16*v,.113);
            }
            case 27 -> {
                // A high window above a slumped shelf rather than a path at grade.
                v=z-.059*sin(x*6.74)+.105*x;
                depth=.189+.046*cos(11*x+.6)+.025*fold;
                crest=.87-.168*x+.053*cos(8*x)+.09*sin(17*x-.26);
                cap=smooth(.81,.43,abs(x));
                flank=max(.902*spur(x+.451,v+.089,.404,.461,-.35),
                        .806*spur(x-.421,v-.101,.426,.393,-.08));
                base=(.234+.061*sin(11*x)+.049*cos(23*x-.17))*spur(x+.061,v,.56,.416,-.34);
                base=max(base,.371*spur(x-.336,v-.128,.28,.412,-.32));
                ceiling=arch(u,v,-.104,.224,.444,.685,.31,.251)+.064*rib(u-.068,.092);
            }
            case 28 -> {
                // Separate holes at three elevations along a folded escarpment.
                v=z+.094+.107*cos(5.8*x+.45);
                depth=.139+.049*cos(11*x-1)+.032*fold;
                crest=.78+.127*cos(6*x)+.092*sin(15*x-.41)-.04*sin(32*x);
                cap=smooth(.921,.646,abs(x));
                flank=max(.792*spur(x+.693,v-.069,.284,.309,.19),
                        .711*spur(x-.707,v+.067,.312,.371,.32));
                flank=max(flank,1.018*spur(x+.218,v-.051,.204,.321,-.38));
                flank=max(flank,.875*spur(x-.267,v+.078,.21,.36,.31));
                base=max(.28*spur(x+.206,v-.098,.204,.287,-.13),.32*spur(x-.276,v-.105,.184,.269,.34));
                double left=arch(u,v,-.508,.127,.189,.444,.163,-.17);
                double right=arch(u,v,.495,.119,.177,.368,-.156,.117);
                ceiling=max(max(left,right),arch(u,v,.064,.237,.134,.664,.062,.16));
            }
            case 29 -> {
                // The upturned end of a dipping sandstone layer stands on a narrow toe.
                v=z-.112*sin(4*x)+.087*x;
                depth=.147+.045*cos(x*7)+.032*fold;
                crest=.752-.376*x+.061*cos(12*x)-.034*sin(27*x);
                cap=smooth(.677,.457,x)*smooth(-.841,-.401,x);
                flank=max(.966*spur(x+.324,v,.599,.608,.237),.56*spur(x-.522,v-.007,.173,.291,.17));
                flank=max(flank,.802*spur(x+.149,v-.184,.316,.416,.43));
                base=max(.328*spur(x+.152,v-.283,.262,.269,.26),.184*spur(x-.474,v-.165,.166,.298,-.1));
                ceiling=arch(u,v,.143,.197,.295,.468,.116,-.116)-.092*rib(u-.341,.103);
            }
            case 30 -> {
                // Two sheared slits with a leaning spine between them.
                v=z+.079*sin(8.14*x)-.113*x;
                depth=.129+.033*sin(x*16)+.018*fold;
                crest=.771+.067*sin(12*x)+.112*cos(7*x-1.15);
                cap=smooth(.774,.48,abs(x));
                flank=max(1.047*spur(x+.023,v,.185,.42,-.28),.896*spur(x+.467,v+.046,.307,.424,.36));
                flank=max(flank,.92*spur(x-.453,v-.097,.273,.387,.11));
                base=max(.311*spur(x-.057,v-.207,.165,.321,-.23),.314*spur(x+.396,v-.15,.24,.329,.34));
                ceiling=max(arch(u,v,-.207,.196,.117,.516,.179,.22),
                        arch(u,v,.227,.132,.155,.671,-.24,-.23));
                ceiling+=.06*rib(u-.154+.19*v,.062);
            }
            case 31 -> {
                // Diagonal rock ribs meet in a single knuckle above the valley.
                double a=z-.53*x,b=z+.648*x+.043*sin(8*x);
                v=abs(a)<abs(b)?a:b;
                depth=.126+.022*cos(14*x)+.023*fold;
                crest=.746-.102*z+.089*cos(10*x+3*z)+.048*sin(23*x);
                cap=smooth(.812,.513,abs(x));
                flank=max(.816*spur(x+.611,v,.27,.371,.26),.775*spur(x-.565,v,.303,.344,.18));
                flank=max(flank,.985*spur(x+.047,z-.017,.232,.379,.27));
                base=max(.375*spur(x+.568,v-.143,.236,.319,.25),.236*spur(x-.529,v-.214,.255,.216,-.26));
                ceiling=max(arch(u,v,-.333,.167,.215,.468,-.046,-.1),
                        arch(u,v,.368,.262,.136,.582,.127,.209));
            }
            case 53 -> {
                // Deep inlet beside a broken headland. A fault slopes down to
                // the ebb pool on the left. A shorter shelf survives on the right.
                v=z-.122*sin(x*5.9)-.154*x;
                depth=.162+.05*sin(8*x+.3)+.028*fold;
                crest=.62+.21*cos(6*x+1.2)+.094*sin(13*x-1)+.056*sin(24*x);
                cap=smooth(.87,.48,abs(x));
                flank=max(1.01*spur(x+.44,v-.047,.393,.37,-.33),
                        .86*spur(x-.45,v+.027,.366,.42,.32));
                flank=max(flank,.58*spur(x+.604,z-.194,.284,.377,-.13));
                base=max(.35*spur(x+.36,v-.21,.23,.27,.13),.32*spur(x-.366,v-.224,.32,.24,-.43));
                base=max(base,.137*spur(x+.146,z-.336,.09,.143,.07));
                base=max(base,.164*spur(x+.24,z-.281,.087,.203,-.23));
                flank=max(flank,.202*spur(x+.209,z-.303,.085,.139,.18));
                base=max(base,.091*spur(x-.292,z-.412,.116,.076,-.62));
                ceiling=arch(u,v,.136,.431,.132,.445,-.169,.277);
                ceiling-=.123*rib(u-.121+.3*v,.091)*smooth(-.21,.14,v);
                ceiling+=.068*rib(u+.133,.047);
            }
            case 55 -> {
                // The eastern bay has lost its roof. A sea stack, partly drowned
                // rubble and a notch in the far headland mark the old shoreline.
                v=z-.089*sin(6*x+.5)+.21*x;
                depth=.177+.044*cos(10*x+.35)+.047*fold;
                crest=.711-.16*x+.187*cos(8*x+1.1)+.058*cos(17*x)-.07*sin(31*x);
                cap=smooth(.87,.56,abs(x))*smooth(.264,.105,x);
                flank=max(.96*spur(x+.54,v-.017,.31,.399,.18),.83*spur(x-.673,v+.157,.215,.39,-.32));
                flank=max(flank,.851*spur(x+.263,v-.008,.213,.367,-.125));
                flank=max(flank,.49*spur(x-.151,v-.077,.123,.221,-.20));
                double drift=x-.31-.32*z;
                double stack=.354*spur(drift,z-.248,.086,.124,.14);
                stack=max(stack,.187*spur(drift+.056,z-.255,.057,.119,-.273));
                flank=max(flank,stack);
                base=max(.254*spur(x+.238,v-.133,.172,.318,.12),.24*spur(x-.143,v-.11,.15,.255,-.08));
                base=max(base,.101*spur(drift,z-.223,.12,.143,.16));
                base=max(base,.18*spur(x+.567,z-.23,.149,.163,-.53));
                base=max(base,.12*spur(x-.643,z-.044,.167,.164,.06));
                base=max(base,.056*spur(x-.22,z-.344,.092,.1,.6));
                base=max(base,.081*spur(x-.515,z-.262,.056,.075,-.32));
                double cleftLeft=arch(u,v,-.414,.117,.075,.364,.167,.132);
                double main=arch(u,v,-.112,.132,.293,.505,-.193,-.33)+.061*rib(u+.124+.11*v,.053);
                ceiling=max(main,cleftLeft);
            }
            default -> throw new IllegalArgumentException("erosion "+id);
        }

        // Transverse section. The ridge falls away on a slope before the cut
        // intersects it. The last few metres of the roof turn up at the outer lip.
        double side=abs(v)/max(.077,depth);
        double ridge=crest*cap*(1-smooth(.165,1.62,side));
        double outcrop=max(ridge,flank);
        double slope=smooth(.03,.39,outcrop);
        double h=outcrop+slope*(.082*n+.056*fault+chip-.063*cleft);
        double jointing=.033*fault+.026*joint+.016*f+.012*scale;
        double talus=base*(1+.28*n+.22*f+.12*joint)+max(0,.032+.044*fault+.035*f+.023*scale);
        talus*=smooth(.92,.58,hypot(x,z))*(sea?smooth(.016,.19,base):1);
        if(sea && talus>0){
            double spray=smooth(.085,.025,talus);
            talus=max(0,talus+spray*(.024*joint+.016*scale-.012));
        }
        double opening=ceiling+jointing+.086*smooth(.17,1.22,side)+.034*cleft;
        double footing=max(talus,max(0,h)*smooth(.268,-.026,opening)*.58);
        h=max(h,talus);
        // Keep a continuous web along the spine. Its thickness ends in a
        // bevel, so the sides do not expose the entire height of the ridge.
        double exposure=smooth(.23,.99,side)*smooth(-.21,.155,opening);
        if(side>=1)return max(footing,h*smooth(.155,-.21,opening));
        // Only the three breached ridges use this thinner lip. Preserve the
        // original thickness on intact spans, including the two intersecting ribs.
        double web=sea||id==25
                ?.037+.204*(1-side)+.016*abs(joint)+.01*fault
                :.052+.14*(1-side)+.024*abs(joint)+.012*fault;
        web+=.06*smooth(.44,.165,opening);
        double gapTop=max(footing,opening);
        double lip=gapTop+web;
        h=h+(min(h,lip)-h)*exposure;
        if(opening>footing){
            h=max(h,lip);
            c.gap(footing,opening);
        }
        return h;
    }
}
