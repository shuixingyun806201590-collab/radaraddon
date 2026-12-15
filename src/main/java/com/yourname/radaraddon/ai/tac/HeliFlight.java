package com.yourname.radaraddon.ai.tac;

/** Persistent mission state. Pure Java, also driven by the offline flight checks. */
public final class HeliFlight {
    public final HeliRoute route=new HeliRoute();
    public TacV waypoint(){return aim;}
    public String phase="待命";
    public boolean arrived;
    public double remaining;
    public int recoveries;
    private TacV last, aim, offset=TacV.ZERO,avoid=TacV.ZERO;
    private long job=Long.MIN_VALUE,check,plan,settle=-1,columnUntil;
    private double heading, cruise, floor, limit, escapeY;
    private long escapeUntil;
    private boolean retry;
    private String action="";
    public static TacV yieldTo(long me,long other,TacV relative,TacV velocity,double radius){
        double t=Math.max(0,Math.min(2.8,-relative.dot(velocity)/Math.max(.01,velocity.dot(velocity))));
        TacV projected=relative.add(velocity.scale(t));
        double gap=projected.len()-radius;
        if(gap>=19)return TacV.ZERO;
        TacV out=projected.flat().unit();
        if(out.len()<.5)out=new TacV(me<other?1:-1,0,0);
        return out.scale(Math.min(20,(19-gap)*.85)*(me<other?.85:1));
    }

    public boolean planning(long now,HeliOrder order){
        return now>=plan || order.id()!=job || !action.equals(order.action());
    }
    public static double brake(double distance,double max,boolean heavy){
        return Math.min(max,Math.min(distance*.5,Math.sqrt((heavy?4:6)*distance)));
    }
    public void update(HeliOrder order,HeliPicture p,HeliTerrain world,long now,boolean heavy,boolean budget,TacV traffic,HeliCommand c){
        boolean changed=order.id()!=job || !action.equals(order.action());
        if(changed){
            job=order.id();action=order.action();route.reset();check=now;last=p.pos;heading=p.yaw;
            arrived=retry=false;recoveries=0;escapeUntil=0;settle=-1;plan=0;columnUntil=0;aim=null;
            offset=order.destination(false).sub(order.point());
        }
        double beam=heavy?6:5;
        double raw=order.point().sub(p.pos).flat().len();
        boolean column=now<columnUntil && raw>145 && !order.landing();
        TacV desired=order.destination(column).sub(order.point());
        TacV change=desired.sub(offset);
        offset=offset.add(change.len()>.65?change.unit().scale(.65):change);
        TacV dest=order.point().add(offset);
        remaining=dest.sub(p.pos).flat().len();
        boolean pad=order.landing() && remaining<10;
        if(now-check>=100){
            boolean approaching=order.landing()?remaining>=10:remaining>=12;
            retry=approaching && !arrived && p.pos.sub(last).len()<4;
            if(retry){
                // A blocked approach can balance horizontal avoidance exactly. Change height
                // before replanning, while keeping unknown terrain and separation checks active.
                if(!route.unknown && p.agl<110 && now>=escapeUntil){
                    escapeY=p.pos.y+18;
                    escapeUntil=now+110;
                }
                route.reset();recoveries++;plan=0;
            }
            check=now;last=p.pos;
        }
        if(budget && planning(now,order)){
            plan=now+10;
            double h=world.height(p.pos.x,p.pos.z);
            if(!Double.isFinite(h))h=p.pos.y-p.agl;
            double destH=remaining<110?world.height(dest.x,dest.z):Double.NaN;
            cruise=Math.max(h,Double.isFinite(destH)?destH:h)+(heavy?55:75);
            if(order.landing() && remaining<125)cruise=Math.max(h+21,order.landingY()+Math.min(55,remaining*.55));
            aim=route.next(world,p.pos,new TacV(dest.x,cruise,dest.z),beam,now,retry);
            if(route.tight)columnUntil=now+80;
            if(aim.sub(p.pos).flat().len()<1 && remaining<1)aim=dest;
        }
        if(aim==null){aim=p.pos;cruise=p.pos.y;}
        if(!pad && !route.blocked && remaining<85 && !route.tight && aim.sub(dest).flat().len()<12)aim=dest;
        if(changed || now%2==0){
            // Check both the commanded turn and the swept velocity, including the two shoulders.
            double speed=p.vel.flat().len();
            floor=0;limit=heavy?28:34;
            TacV f=aim.sub(p.pos).flat().unit();
            double preview=Math.min(128,Math.max(20,speed*speed/(heavy?7:10)+speed*.5+14));
            for(int k=0;k<2;k++){
                TacV dir=k==0?f:p.vel.flat().unit();
                if(dir.len()<.5 || k==1 && dir.dot(f)>.98)continue;
                TacV side=new TacV(-dir.z*beam,0,dir.x*beam);
                for(double d=1;d<=preview;d+=1){
                    double ground=world.strip(p.pos.add(dir.scale(d)),side);
                    if(!Double.isFinite(ground)){
                        limit=Math.min(limit,Math.sqrt(Math.max(0,d-10)*(heavy?5:7)));
                        break;
                    }
                    double rise=ground+18-p.pos.y;
                    if(rise<=0)continue;
                    floor=Math.max(floor,rise);
                    if(rise>(d-8)*8/Math.max(1,speed))
                        limit=Math.min(limit,Math.sqrt(Math.max(0,d-10)*(heavy?5:7)));
                }
            }
        }
        double max=Math.min(limit,order.pace());
        double lift=pad?order.landingY():(aim.y>p.pos.y+1?Math.max(cruise,aim.y):cruise);
        if(!pad && now<escapeUntil)lift=Math.max(lift,escapeY);
        if(!pad && floor>0)lift=Math.max(lift,p.pos.y+floor);
        if(!pad && p.agl<24)lift=Math.max(lift,p.pos.y+24-p.agl);
        if(!pad && p.agl<18)max=0;
        if(!pad && remaining>30 && route.blocked)max=0;
        if(pad || remaining<12 && !route.blocked)aim=dest;
        TacV d=aim.sub(p.pos).flat();
        boolean slow=p.vel.flat().len()<2;
        boolean stable=order.landing()?pad && remaining<1.4 && Math.abs(p.pos.y-lift)<.55 && p.vel.len()<.5:
            remaining<12 && slow && p.agl>=18 && Math.abs(p.vel.y)<3;
        if(stable){
            if(settle<0)settle=now;
            if(now-settle>=32)arrived=true;
        }else{settle=-1;if(remaining>18 || !slow || order.landing())arrived=false;}
        if("跟随".equals(action))arrived=false;
        String mode=pad?(arrived?"已着陆":"降落"):arrived?"到位":now<escapeUntil?"爬升脱困":retry?"恢复航线":route.blocked && route.unknown?"预载航路":
            p.agl<18?"起飞":remaining<75?"接近":action;
        phase=mode+order.formation(column);
        double speed=brake(d.len(),max,heavy);
        if(pad)speed=Math.min(3,d.len()*.6);
        if(d.len()>18 && !pad)heading=Math.atan2(d.x,d.z);
        // Keep heading on short corrections. This permits reversing and side-slip.
        avoid=avoid.scale(.84).add(traffic.scale(.16));
        TacV flat=d.unit().scale(speed).add(pad?TacV.ZERO:avoid);
        if(arrived && !pad)flat=flat.add(new TacV(.12*Math.sin(p.t*.56+job%41),0,.1*Math.cos(p.t*.51)));
        double ramp=Math.min(1,Math.max(0,(now-check+1)/25.));
        double vy=Math.max(heavy?-6:-9,Math.min(heavy?8:11,(lift-p.pos.y)*.55));
        if(p.agl<9 && !pad)vy=Math.max(1,vy*ramp);
        c.vel=new TacV(flat.x,vy,flat.z);c.yaw=heading;c.pitch=pad?0:Double.NaN;c.why=phase;
    }
}
