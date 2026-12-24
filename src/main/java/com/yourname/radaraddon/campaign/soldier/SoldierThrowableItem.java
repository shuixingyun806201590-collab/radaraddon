package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Hold to increase reach. Releasing launches once, with no live fuse while in the player's inventory. */
public final class SoldierThrowableItem extends Item {
    public SoldierThrowableItem() { super(new Item.Properties().stacksTo(8)); }
    @Override public int getUseDuration(ItemStack stack) { return 72000; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var stack = user.getItemInHand(hand);
        if (user.isSpectator() || user.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        user.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.radaraddon.infantry_throw.hint"));
        if (this == SoldierContent.SMOKE_PROP) lines.add(Component.translatable("item.radaraddon.infantry_throw.smoke"));
    }

    @Override public void releaseUsing(ItemStack stack, Level world, LivingEntity actor, int remaining) {
        if (!(world instanceof ServerLevel level) || !(actor instanceof Player player) || !player.isAlive()
                || player.isSpectator() || stack.isEmpty() || !stack.is(this) || player.getCooldowns().isOnCooldown(this)
                || player.getItemInHand(player.getUsedItemHand()) != stack) return;
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        boolean right = player.getUsedItemHand() == InteractionHand.MAIN_HAND
                == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
        Vec3 offset = Vec3.directionFromRotation(0, player.getYRot() + (right ? 90 : -90)).scale(.24);
        Vec3 from = eye.add(look.scale(.31)).add(offset).add(0,-.05,0);
        var clear = SoldierGrenadeWorld.clip(level, eye, from);
        if (clear == null || !clear.miss()) return;
        double charge = Math.min(1, Math.max(0, getUseDuration(stack)-remaining) / 18.0);
        Vec3 velocity = launch(level, from, eye, look, charge);
        if (!SoldierGrenadeWorld.loaded(level, from, from.add(velocity), 1)) return;
        var projectile = new SoldierGrenadeEntity(level, player, stack);
        projectile.setPos(from.x,from.y,from.z);
        projectile.setDeltaMovement(velocity);
        if (!level.addFreshEntity(projectile)) return;
        player.swing(player.getUsedItemHand(), true);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, .7f, .9f);
        player.awardStat(Stats.ITEM_USED.get(this));
        player.getCooldowns().addCooldown(this, 12);
        if (!player.getAbilities().instabuild) stack.shrink(1);
    }

    private static Vec3 launch(ServerLevel level, Vec3 from, Vec3 eye, Vec3 look, double charge) {
        double reach = 5 + 25 * charge;
        Vec3 end = eye.add(look.scale(reach));
        var hit = SoldierGrenadeWorld.clip(level, eye, end);
        if (hit != null && !hit.miss()) {
            Vec3 target = hit.location().subtract(look.scale(.05));
            Vec3 d = target.subtract(from);
            double distance = Math.hypot(d.x, d.z);
            if (distance > 1) for (boolean high : new boolean[]{false, true}) {
                double[] arc = SoldierGrenadeBallistics.lob(distance, d.y, high);
                if (arc == null) continue;
                Vec3 v = new Vec3(d.x/distance*arc[0],arc[1],d.z/distance*arc[0]);
                if (unobstructed(level, from, v, target, arc[2])) return v;
            }
        }
        // The reticle is in the sky or outside the reachable envelope. Retain the player's chosen direction.
        return look.add(0, .23, 0).normalize().scale(.48 + .97 * charge);
    }

    private static boolean unobstructed(ServerLevel level, Vec3 at, Vec3 velocity, Vec3 target, double flight) {
        for (int n=0; n < flight; n++) {
            Vec3 next = at.add(velocity);
            var block = SoldierGrenadeWorld.clip(level, at, next);
            if (block == null) return false;
            if (!block.miss()) return block.location().distanceToSqr(target) < 1;
            at = next;
            velocity = velocity.scale(SoldierGrenadeBallistics.DRAG).add(0,-SoldierGrenadeBallistics.GRAVITY,0);
        }
        return true;
    }
}
