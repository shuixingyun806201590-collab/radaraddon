package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;
import static com.yourname.radaraddon.cannon.CannonImpact.*;
import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;
import static com.yourname.radaraddon.sfx.hit.HitSfxMaterial.*;
import static com.yourname.radaraddon.sfx.hit.HitSfxKind.*;
import java.util.Set;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import java.util.TreeSet;

public class CannonImpactTest {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    private static void deflections() {
        var gun=AircraftCannonProfile.SINGLE_30;
        Vec3 up=new Vec3(0,1,0), grazing=new Vec3(8,-.4,0);
        check(bounceChance(gun,HEI,8,.01,1,9)==0 && burst(HEI,false,false)==Burst.CONTACT);
        check(bounceChance(gun,VT,8,.01,1,9)==0);
        for (var ammo : new CannonAmmo[]{APDS,API,APHE}) {
            check(bounceChance(gun,ammo,8,1,1,9)==0);
            check(bounceChance(gun,ammo,8,.05,1,1)==0); // overmatch
            check(bounceChance(gun,ammo,8,.5,1,9)==0);  // normal momentum opens plate
            double chance=bounceChance(gun,ammo,8,.05,gun.penetration(ammo)+.5,9);
            check(Math.abs(chance-.5*(1-.05/.70)) < 1e-9);
            check(rebound(grazing,up,chance,.99,.55,0)==null);
            check(rebound(grazing,up,chance,.01,.55,0).distanceTo(new Vec3(4.4,.22,0))<1e-9);
            check(rebound(new Vec3(1.1,-.1,0),up,chance,.01,.55,0)==null);
            var shot=new AutocannonShot(73,null,new Vec3(0,20,0),grazing,0,null,gun,ammo,true);
            var plates=new CannonFlight.Space() {
                public boolean loaded(int x,int z){return true;}
                public boolean sweep(AutocannonShot s,Vec3 start,Vec3 end) {
                    if (!s.canBounce()) return true;
                    Vec3 n=s.tickCount==1 ? up : up.scale(-1);
                    Vec3 at=start.lerp(end,.5);
                    Vec3 out=rebound(s.getDeltaMovement(),n,chance,.1,.55,.8);
                    check(out.dot(n)>0 && Math.abs(out.length()/s.getDeltaMovement().length()-.55)<1e-9);
                    var trace=s.continueAfterBounce(at,n,out);
                    check(trace.id()==73 && trace.remainingTicks()==gun.lifetime()-s.tickCount);
                    check(trace.muzzle().distanceTo(at.add(n.scale(.05)))<1e-9);
                    check(trace.muzzle().equals(s.position()) && trace.velocity().equals(s.getDeltaMovement()));
                    return true;
                }
            };
            shot.advance(plates,null,-64);
            check(!shot.isRemoved() && !shot.fuseArmed() && shot.canBounce());
            shot.advance(plates,null,-64);
            check(!shot.isRemoved() && !shot.fuseArmed() && !shot.canBounce());
            shot.advance(plates,null,-64);
            check(shot.isRemoved() && shot.tickCount==3);
            var expired=new AutocannonShot(74,null,Vec3.ZERO,grazing,0,null,gun,ammo,true);
            expired.tickCount=expired.maxAge()-1;
            expired.advance(plates,null,-64);
            check(expired.isRemoved() && !expired.canBounce());
        }
        System.out.println("Ricochet PASS normal / overmatch / force / roll / mirror / 0.05 offset / two-bounce cap / lifetime");
    }

    public static void main(String[] args) {
        deflections();
        Set<String> routes = new TreeSet<>();
        for (var gun: AircraftCannonProfile.values()) {
            int mm=gun.caliberMm;
            var c=caliber(mm);
            for (var ammo: new CannonAmmo[]{APDS,API}) {
                for (boolean arm : new boolean[]{true,false}) for (boolean prox : new boolean[]{true,false})
                    check(burst(ammo,arm,prox)==Burst.NONE);
                check(contact(ammo,STEEL,false,.15)==NONPEN); // No actual rebound, no ricochet cue.
                check(contact(ammo,STEEL,false,1)==NONPEN);
                check(contact(ammo,STEEL,true,1)==PENETRATE);
                for (var material : HitSfxMaterial.values()) {
                    if (material!=STEEL) check(contact(ammo,material,false,.1)==SURFACE);
                    for (var k : HitSfxKind.values()) {
                        if ((k==SURFACE)==(material==STEEL)) continue;
                        int cue=cue(k,material);
                        check(kind(cue)==k);
                        for(var layer : new HitSfxLayer[]{HitSfxLayer.NEAR,HitSfxLayer.MID,HitSfxLayer.FAR}) {
                            String name=event(cue,mm,layer);
                            check(name.equals(HitSfxRules.eventName(k,c,material,layer)));
                            check(!name.contains("blast") && !name.contains("explode"));
                            routes.add(name);
                        }
                    }
                }
                check(HitSfxRules.flybyKind(gun.speed(ammo))==FLYBY_SUPER);
            }
            check(contact(APHE,STEEL,true,1)==PENETRATE && burst(APHE,false,false)==Burst.NONE);
            check(burst(APHE,true,false)==Burst.INTERNAL && burst(HEI,false,false)==Burst.CONTACT);
            if(gun.accepts(VT)) check(burst(VT,false,true)==Burst.AIR);
        }
        check(routes.size()==81);
        var packet=new CannonHitPacket(new ResourceLocation("minecraft","overworld"),73,
                AircraftCannonProfile.SINGLE_40,APDS,5,ShipAnchorPoint.world(32,64,-108),
                RICOCHET,STEEL,new Vec3(0,0,-1),new Vec3(1,0,0),Burst.NONE,true,false);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            CannonHitPacket.encode(packet,buf);
            var decoded=CannonHitPacket.decode(buf);
            check(decoded.kind()==RICOCHET && decoded.ammo()==APDS && decoded.burst()==Burst.NONE
                    && decoded.normal().equals(packet.normal()) && decoded.flight().equals(packet.flight()) && buf.readableBytes()==0);
        } finally { buf.release(); }
        System.out.println("CannonImpactTest PASS APDS/API blast=NONE, steel penetrate/nonpen/ricochet, wood/earth/concrete/water, flyby_super, 81 routes; APHE contact -> delayed INTERNAL; VT AIR");
    }
}
