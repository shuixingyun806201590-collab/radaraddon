package com.yourname.radaraddon.airc.game;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * AIRC: the bilge pump's working part. Driven by Create's rotation: at 64 RPM it moves the config's pumpRate (m3 a second),
 * in proportion at other speeds (Create's fastest, 256 RPM: four times that), out of the chambers that touch the block. Its
 * load on the network is the config's pumpStress for every RPM, as Create reckons loads; a network that cannot bear it
 * stands still, and so does the pump (an overstressed part has no speed).
 */
public final class AircPumpBlockEntity extends KineticBlockEntity {
	private static final int EVERY = 2;
	private static final float FULL = 64.0f;
	private int wait;

	public AircPumpBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public float calculateStressApplied() {
		float impact = (float) AircConfig.pumpStress();
		this.lastStressApplied = impact;
		return impact;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level instanceof ServerLevel server) || ++wait < EVERY) return;
		wait = 0;
		float rpm = Math.abs(getSpeed());
		if (!(rpm > 0) || !AircConfig.enabled()) return;
		AircWorld world = AircWorld.peek(server);
		if (world == null) return;
		double took = world.pump(worldPosition, AircConfig.pumpRate() * rpm / FULL * EVERY * 0.05);
		if (!(took > 0)) return;
		// it is heard and seen working only while it really moves water
		if (server.getGameTime() % 16 < EVERY) server.playSound(null, worldPosition, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.5f, 0.7f + server.random.nextFloat() * 0.2f);
		if (server.random.nextInt(3) == 0) server.sendParticles(ParticleTypes.SPLASH, worldPosition.getX() + 0.5, worldPosition.getY() + 1.05, worldPosition.getZ() + 0.5, 3, 0.2, 0.0, 0.2, 0.02);
	}
}
