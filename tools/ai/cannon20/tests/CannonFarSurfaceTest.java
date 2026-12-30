package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.CannonFarSurface.*;

/** The mock exposes no chunk loading API. Exact sweeps are forbidden anywhere in the gap. */
public final class CannonFarSurfaceTest implements CannonFlight.Space {
    private int exact, terrain, queries;
    private boolean water;
    private Contact contact;

    private static void require(boolean ok) { if (!ok) throw new AssertionError(); }
    public boolean loaded(int x,int z) { return x==0 || x==2; }
    public boolean sweep(AutocannonShot shot,Vec3 a,Vec3 b) {
        require(Math.min(a.x,b.x)>=0 && (Math.max(a.x,b.x)<=16 || Math.min(a.x,b.x)>=32));
        exact++;
        return false;
    }
    public boolean far(AutocannonShot shot,Vec3 a,Vec3 b) {
        terrain++;
        contact=first((x,z)->{
            require(x>=4 && x<=7);
            queries++;
            return pack(water ? 41 : 77,63);
        },a,b,1);
        return contact!=null;
    }
    private void cross(boolean sea) {
        water=sea;
        int top=sea?63:77;
        Vec3 a=new Vec3(9,top+15.25,1), b=new Vec3(41,top-16.75,1);
        var manager=new AutocannonBallisticsManager(null);
        var shot=manager.launch(a,b.subtract(a),0,null,AircraftCannonProfile.HEAVY,CannonAmmo.HEI,true);
        require(manager.advance(this,-64)==0 && shot.isRemoved());
        require(terrain==1 && exact==1 && queries>0 && contact.water()==sea);
        require(contact.point().y==top && Math.abs(contact.point().x-24.25)<.0002);
        System.out.println("PASS loaded -> missing "+(sea?"water":"earth")+" at "+contact.point()+" exact="+exact+" samples="+queries);
    }
    public static void main(String[] args) {
        new CannonFarSurfaceTest().cross(false);
        new CannonFarSurfaceTest().cross(true);
        var open=new CannonFarSurfaceTest();
        require(!CannonFlight.walk(open,null,new Vec3(7,100,0),new Vec3(43,100,0)));
        require(open.terrain==1 && open.exact==2);
        var negative=first((x,z)->pack(x==-2?80:-30,-20),new Vec3(0,72,-1),new Vec3(-12,69,-13),1);
        require(negative.point().x==-4 && negative.point().y==80 && !negative.water());
        var proxy=first((x,z)->pack(60,63),new Vec3(0,66,0),new Vec3(0,57,0),.25);
        require(proxy==null);
        int checks=0;
        for (var gun:AircraftCannonProfile.values()) for(int height:new int[]{400,800,1200}) {
            var manager=new AutocannonBallisticsManager(null);
            var shot=manager.launch(new Vec3(20,63+height,2),new Vec3(0,-gun.speed(CannonAmmo.HEI),0),
                    0,null,gun,CannonAmmo.HEI,true);
            var target=new CannonFarSurfaceTest();
            target.water=true;
            while(manager.advance(target,-64)>0) require(shot.tickCount<CannonFlight.FAR_TICKS);
            require(shot.isRemoved() && target.contact!=null && target.contact.point().y==63 && target.exact==0);
            checks++;
        }
        System.out.println("PASS reentry, negative boundary, earlier proxy, "+checks+" dives 400/800/1200, no gap exact sweeps");
    }
}
