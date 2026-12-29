package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.network.SiegeFxPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class TracerCheck {
    public static void main(String[] args) {
        Vec3 muzzle = new Vec3(201, 67, -43);
        for (double distance : new double[]{2, 5}) {
            for (int flags : new int[]{0, SiegeFxPacket.MG, SiegeFxPacket.DELEGATED}) {
                var box = new AABB(muzzle.add(distance,-1,-1), muzzle.add(distance+1,1,1));
                var shot = new SiegeFxPacket(SiegeFxPacket.SHOT, flags, muzzle, muzzle.add(distance+10,0,0), 0);
                var p = BattleEffect.clip(shot, box.clip(muzzle, shot.to()).orElseThrow());
                var effect = new BattleEffect(p);
                assert effect.span <= distance && effect.span > distance-.02;
                effect.age = 1;
                double first = effect.progress(.62f);
                assert effect.point(first).equals(muzzle) && effect.tail(first).equals(muzzle);
                for (int i=0; i<=100; i++) {
                    double t = i / 100.;
                    Vec3 a = effect.tail(t), z = effect.point(t);
                    assert a.x >= muzzle.x && a.x <= z.x && z.x <= muzzle.x+distance;
                    assert box.clip(a,z).isEmpty();
                }
                var open = new BattleEffect(BattleEffect.clip(shot,null));
                assert open.point(.9).distanceTo(open.tail(.9)) <= (open.mg ? 4.501 : 2.801);
            }
        }
        System.out.println("PASS muzzle first frame, 2/5 block walls, 606 clipped segments, open tail caps");
    }
}
