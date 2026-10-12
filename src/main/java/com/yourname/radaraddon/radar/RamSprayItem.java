package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;

/** 吸波喷雾。满耐久 500 格，喷到的外表面方块 48 小时内吸波。 */
public class RamSprayItem extends Item {
    public static final int CAPACITY = 500;

    public RamSprayItem() {
        super(new Properties().durability(CAPACITY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(12.0));
        WorldShipRayHit hit = WorldShipRayClip.clip(sl, eye, end, 0L);
        if (hit == null || hit.miss() || hit.shipId() == 0L) {
            player.displayClientMessage(Component.literal("§7对准船体表面"), true);
            return InteractionResultHolder.fail(stack);
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(sl, hit.shipId());
        if (ship == null) ship = VS2ReflectionHelper.getShipById(sl, hit.shipId());
        if (ship == null) return InteractionResultHolder.fail(stack);
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
        if (yard == null) return InteractionResultHolder.fail(stack);
        Vec3 yEye = VS2ReflectionHelper.worldPosToShipyard(ship, eye.x, eye.y, eye.z);
        Vec3 yHit = VS2ReflectionHelper.worldPosToShipyard(ship, hit.location().x, hit.location().y, hit.location().z);
        if (yEye == null || yHit == null) return InteractionResultHolder.fail(stack);
        BlockPos center = BlockPos.containing(yHit.x, yHit.y, yHit.z);
        int axis = dominant(yHit.x - yEye.x, yHit.y - yEye.y, yHit.z - yEye.z);
        int left = stack.getMaxDamage() - stack.getDamageValue();
        if (player.getAbilities().instabuild) left = 9;
        if (left <= 0) return InteractionResultHolder.fail(stack);

        RamCoatLedger ledger = RamCoatLedger.get(sl.getServer());
        long expiry = RamCoatLedger.now(sl.getServer()) + RamCoatLedger.LIFE_TICKS;
        ledger.bindDim(hit.shipId(), sl.dimension().location().toString());
        int painted = 0;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (painted >= left || painted >= 9) break;
                BlockPos pos = tangent(center, axis, a, b);
                if (!solid(yard, pos)) continue;
                ledger.paint(hit.shipId(), pos, expiry);
                Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (world != null) {
                    sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, world.x, world.y, world.z,
                            3, 0.15, 0.15, 0.15, 0.01);
                }
                painted++;
            }
        }
        if (painted <= 0) {
            player.displayClientMessage(Component.literal("§7这一面喷不到"), true);
            return InteractionResultHolder.fail(stack);
        }
        EchoBake.dirty(hit.shipId());
        if (!player.getAbilities().instabuild) {
            stack.hurtAndBreak(painted, player, p -> p.broadcastBreakEvent(hand));
        }
        player.getCooldowns().addCooldown(this, 5);
        sl.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35f, 1.6f);
        int remain = player.getAbilities().instabuild ? CAPACITY : Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
        player.displayClientMessage(Component.literal("§7吸波 §f" + remain), true);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        int left = stack.getMaxDamage() - stack.getDamageValue();
        lines.add(Component.literal("§7喷船体表面，每格 48 小时"));
        lines.add(Component.literal("§7剩余 §f" + left + "§7/§f" + CAPACITY));
    }

    private static int dominant(double x, double y, double z) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        if (ax >= ay && ax >= az) return 0;
        if (ay >= ax && ay >= az) return 1;
        return 2;
    }

    private static BlockPos tangent(BlockPos c, int axis, int a, int b) {
        if (axis == 0) return new BlockPos(c.getX(), c.getY() + a, c.getZ() + b);
        if (axis == 1) return new BlockPos(c.getX() + a, c.getY(), c.getZ() + b);
        return new BlockPos(c.getX() + a, c.getY() + b, c.getZ());
    }

    private static boolean solid(ServerLevel yard, BlockPos pos) {
        if (pos.getY() < yard.getMinBuildHeight() || pos.getY() >= yard.getMaxBuildHeight()) return false;
        BlockState state = yard.getBlockState(pos);
        if (state.isAir()) return false;
        if (!state.getFluidState().isEmpty() && !state.blocksMotion()
                && state.getCollisionShape(yard, pos).isEmpty()) {
            return false;
        }
        return state.blocksMotion() || !state.getCollisionShape(yard, pos).isEmpty();
    }
}
