package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;

/** A real Forge-patched Explosion descriptor with an explicit damage source. No world access. */
public final class PostBlastChecks {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var p = new SupplyPost(new UUID(1,2), new UUID(3,4), true);
        p.core = new BlockPos(-17,64,-1);
        for (int i = 0; i < 4; i++) {
            var start = p.core.offset(4 + 16*i,0,0);
            p.zone[i] = SupplyZone.of(start,start.offset(14,7,14));
        }
        Vec3 center = Vec3.atCenterOf(p.core);
        Vec3 edge = center.add(96,0,0);
        check(PostBlasts.inBounds(p,0) && PostBlasts.inBounds(p,1), "admitted secondary sites");
        var warehouse = p.zone[1];
        p.zone[1] = SupplyZone.of(warehouse.min().offset(120,0,0),warehouse.max().offset(120,0,0));
        check(!PostBlasts.inBounds(p,1), "a stale warehouse outside the field must not detonate");
        p.zone[1] = warehouse;
        check(PostBlasts.hit(p,edge,8)==0,"unfinished site");
        p.commissioned = true;
        // The descriptor never performs damage or touches a type. A real DamageType
        // would bootstrap the entire sound registry outside Forge.
        var source = new DamageSource(null);
        for (float strength : new float[]{0f, 1.5f, 5f, Math.nextUp(5f), 8f}) {
            var explosion = new Explosion(null,null,source,null,edge.x,edge.y,edge.z,strength,false,Explosion.BlockInteraction.KEEP);
            check(PostBlasts.power(explosion)==strength,"real descriptor power");
            int damage = PostBlasts.hit(p,explosion.getPosition(),PostBlasts.power(explosion));
            check(damage==(strength > 5 ? 100 : 0),"strict threshold at edge");
        }
        check(PostBlasts.hit(p,center,5f)==15,"direct low-strength hit");
        check(PostBlasts.hit(p,center,Float.NaN)==0 && PostBlasts.hit(p,center,Float.POSITIVE_INFINITY)==0,"invalid strength");
        check(PostBlasts.hit(p,edge.add(.01,0,0),6f)==0 && PostBlasts.hit(p,center.add(0,96.1,0),6f)==0,"outside");
        check(PostBlasts.hit(p,center.add(-64,95,-64),6f)==100,"valid corner");
        int cells = 0;
        for (BlockPos point : BlockPos.betweenClosed(p.core.offset(-1,-1,-1),p.core.offset(2,2,2)))
            if (PostBlasts.coreCell(p.core,point)) cells++;
        check(cells==8,"exact 2x2x2 lifetime");
        p.hp=0;
        check(PostBlasts.hit(p,center,8f)==0,"no duplicate damage after destruction");
        var rear = new SupplyPost(new UUID(5,6),p.owner,false);
        rear.barracks=p.core;
        check(PostBlasts.hit(rear,center,8f)==0,"rear excluded");
        System.out.println("PostBlastChecks PASS " + checks);
    }
}
