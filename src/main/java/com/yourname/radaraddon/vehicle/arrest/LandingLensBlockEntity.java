package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.ArrestRegistry;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 菲涅尔透镜方块实体（AG-1，新 ID {@code radaraddon:landing_lens}；只在多方块的根格上）。顶层类。
 * <p>
 * 服务端每 0.5 s：汇总同一块甲板上的阻拦索（{@link ArrestRegistry}）——就绪几根、有没有未就绪 / 钩着飞机（= 甲板未就绪，复飞灯闪）；
 * 登记透镜朝向（{@link LandingLensIndex}，阻拦索按它从舰尾往前编号）。光球由客户端渲染器按本机尾钩算。
 * 旧版单格透镜（没有 {@code LensBuilt}）：每 2 s 往空气格里补齐部件，补齐后记为已建好；被挡住的格不动，护目镜提示缺几格。
 * 新 NBT：{@code LensGlide}（下滑角档）、{@code LensBuilt}（多方块已建好）；其余为客户端同步字段。
 */
public class LandingLensBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	private int glideIdx = ArrestTuning.DEFAULT_GLIDE_INDEX;
	private boolean foul;
	private int ready, total, missing;
	private boolean built;

	public LandingLensBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.LANDING_LENS_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof LandingLensBlock ? st.getValue(LandingLensBlock.FACING) : Direction.SOUTH;
	}

	public double glideDeg() { return ArrestTuning.GLIDE_DEGS[glideIdx]; }
	public boolean foul() { return foul; }
	public int ready() { return ready; }
	public int total() { return total; }

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide || !VsPhysics.isLiveLevel(level)) return;
		long gt = level.getGameTime();
		if (gt % 10 != 0) return;
		BlockState st = getBlockState();
		if (st.getBlock() instanceof LandingLensBlock block) {
			if (!built && gt % 40 == 0 && block.completeLegacy(level, worldPosition, st)) markBuilt();
			int miss = block.missingParts(level, worldPosition, st.getValue(LandingLensBlock.FACING));
			if (miss != missing) {
				missing = miss;
				sendData();
			}
		}
		Object ship = VsPhysics.shipAt(level, worldPosition);
		long shipId = ship == null ? 0 : Math.max(0, VsPhysics.shipId(ship));
		long wk = CatapultHookIndex.worldKey(level);
		LandingLensIndex.put(shipId > 0 ? shipId : wk, facing(), gt);
		int r = 0, n = 0;
		boolean f = false;
		for (com.yourname.radaraddon.vehicle.arrest.ArrestLink l : ArrestRegistry.all()) {
			if (!l.alive() || l.deckId() != shipId || (shipId == 0 && l.worldKey() != wk)) continue;
			n++;
			ArrestPhase p = l.phase();
			if (p == ArrestPhase.READY) r++;
			else f = true;
		}
		if (f != foul || r != ready || n != total) {
			foul = f;
			ready = r;
			total = n;
			sendData();
		}
	}

	/** 多方块已建好（放置时整组放下 / 旧版补齐后）：不再补格。 */
	public void markBuilt() {
		built = true;
		setChanged();
	}

	public int missingParts() { return missing; }

	public void cycleGlide(Player player) {
		glideIdx = (glideIdx + 1) % ArrestTuning.GLIDE_DEGS.length;
		setChanged();
		sendData();
		player.displayClientMessage(Component.translatable("radaraddon.arrest.lens.glide_set", glideDeg()), true);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("LensGlide", glideIdx);
		tag.putBoolean("LensBuilt", built);
		if (!clientPacket) return;
		tag.putInt("Missing", missing);
		tag.putBoolean("Foul", foul);
		tag.putInt("Ready", ready);
		tag.putInt("Total", total);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		glideIdx = tag.contains("LensGlide")
				? Math.max(0, Math.min(ArrestTuning.GLIDE_DEGS.length - 1, tag.getInt("LensGlide"))) : ArrestTuning.DEFAULT_GLIDE_INDEX;
		built = tag.getBoolean("LensBuilt");
		if (!clientPacket) return;
		missing = tag.getInt("Missing");
		foul = tag.getBoolean("Foul");
		ready = tag.getInt("Ready");
		total = tag.getInt("Total");
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(4, 0, 4).expandTowards(0, 3, 0);   // 7 × 3 格的整座透镜（任意朝向）
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.lens.title")));
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.lens.glide", glideDeg())));
		tooltip.add(Component.literal("    ").append(Component.translatable(foul ? "radaraddon.arrest.lens.foul" : "radaraddon.arrest.lens.clear",
				ready, total)));
		if (missing > 0) tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.lens.incomplete", missing)));
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.lens.help")));
		return true;
	}
}
