package com.yourname.radaraddon.mixin.taov;

import net.minecraft.core.QuartPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * TAOV 0.7.21 舵机横摇：昼夜/天气/靠岸/群系系数叠在振幅上。
 * 先剥掉 TAOV 自带雨×1.2 / 雷×1.45，再按白天×0.3、黑夜×0.6、雨×1.1、雷×1.5、
 * 靠岸约 10 格×0.6、浅海×0.8、深海×1.1。
 * 织进 taov 禁止硬引用其它 radaraddon 类。缺 {@code setRollAmplitude} 的旧 TAOV 由 plugin 跳过。
 */
@Pseudo
@Mixin(targets = "com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity", remap = false)
public abstract class MixinTaovHelmPendulumWeather {

	@Unique
	private static final double DAY = 0.3;
	@Unique
	private static final double NIGHT = 0.6;
	@Unique
	private static final double RAIN = 1.1;
	@Unique
	private static final double THUNDER = 1.5;
	@Unique
	private static final double TAOV_RAIN = 1.2;
	@Unique
	private static final double TAOV_THUNDER = 1.45;
	@Unique
	private static final double SHORE = 0.6;
	@Unique
	private static final double SHALLOW = 0.8;
	@Unique
	private static final double DEEP = 1.1;
	@Unique
	private static final int SHORE_R = 10;
	@Unique
	private static final int GEO_TTL = 80;
	@Unique
	private static final int[] RING_X = {10, 7, 0, -7, -10, -7, 0, 7};
	@Unique
	private static final int[] RING_Z = {0, 7, 10, 7, 0, -7, -10, -7};

	@Unique
	private static boolean radar$posTried;
	@Unique
	private static Method radar$posM;

	@Unique
	private int radar$cacheWx = Integer.MIN_VALUE;
	@Unique
	private int radar$cacheWz = Integer.MIN_VALUE;
	@Unique
	private long radar$cacheGt = Long.MIN_VALUE;
	@Unique
	private double radar$cacheMul = 1.0;

	@Inject(method = "getEnvironmentalCoef", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radar$stripTaovWeather(ServerLevel level, Vector3d pos,
			CallbackInfoReturnable<Double> cir) {
		Double v = cir.getReturnValue();
		if (v == null || level == null) return;
		try {
			double coef = v.doubleValue();
			if (level.isThundering()) {
				coef /= TAOV_THUNDER;
			} else if (level.isRaining()) {
				coef /= TAOV_RAIN;
			}
			cir.setReturnValue(coef);
		} catch (Throwable ignored) {
		}
	}

	@ModifyVariable(method = "setRollAmplitude", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
	private double radar$scaleRollAmp(double amplitude) {
		try {
			Level level = ((BlockEntity) (Object) this).getLevel();
			if (level == null) return amplitude;
			return amplitude * radar$timeMul(level) * radar$weatherMul(level) * radar$geoMul(level);
		} catch (Throwable t) {
			return amplitude;
		}
	}

	@Unique
	private static double radar$timeMul(Level level) {
		long t = level.getDayTime() % 24000L;
		if (t < 0L) t += 24000L;
		return t < 12000L ? DAY : NIGHT;
	}

	@Unique
	private static volatile java.lang.reflect.Method radar$localWeather;

    @Unique
    private double radar$weatherMul(Level level) {
        if(level instanceof ServerLevel){
            try{
                var lookup=radar$localWeather;
                if(lookup==null)radar$localWeather=lookup=Class.forName("com.yourname.radaraddon.weather.WeatherPath")
                        .getMethod("multiplier",BlockEntity.class,double.class,double.class,boolean.class);
                double value=(Double)lookup.invoke(null,(BlockEntity)(Object)this,RAIN,THUNDER,true);
                if(Double.isFinite(value))return value;
            }catch(ReflectiveOperationException unavailable){
                // Fallback for a host that cannot resolve the optional weather adapter.
            }
        }
		if (level.isThundering()) return THUNDER;
		if (level.isRaining()) return RAIN;
		return 1.0;
	}

	@Unique
	private double radar$geoMul(Level level) {
		if (!(level instanceof ServerLevel sl)) return 1.0;
		Vector3d pos = radar$worldPos();
		if (pos == null || !Double.isFinite(pos.x) || !Double.isFinite(pos.z)) return 1.0;
		int wx = (int) Math.floor(pos.x);
		int wz = (int) Math.floor(pos.z);
		long gt = sl.getGameTime();
		int dx = wx - radar$cacheWx;
		int dz = wz - radar$cacheWz;
		if (radar$cacheGt != Long.MIN_VALUE && gt - radar$cacheGt < GEO_TTL && dx * dx + dz * dz < 16) {
			return radar$cacheMul;
		}
		radar$cacheWx = wx;
		radar$cacheWz = wz;
		radar$cacheGt = gt;
		double mul = radar$biomeMul(sl, wx, wz);
		if (radar$nearLand(sl, wx, wz)) mul *= SHORE;
		radar$cacheMul = mul;
		return mul;
	}

	@Unique
	private Vector3d radar$worldPos() {
		if (!radar$posTried) {
			radar$posTried = true;
			try {
				radar$posM = this.getClass().getMethod("position");
			} catch (Throwable ignored) {
				radar$posM = null;
			}
		}
		if (radar$posM == null) return null;
		try {
			Object o = radar$posM.invoke(this);
			return o instanceof Vector3d v ? v : null;
		} catch (Throwable t) {
			return null;
		}
	}

	@Unique
	private static double radar$biomeMul(ServerLevel sl, int wx, int wz) {
		Holder<Biome> h = radar$biomeNow(sl, wx, wz);
		if (h == null) return 1.0;
		if (h.is(BiomeTags.IS_DEEP_OCEAN)) return DEEP;
		if (h.is(BiomeTags.IS_OCEAN)) return SHALLOW;
		return 1.0;
	}

	/** 约 10 格圆环 8 点；只读已加载 chunk 的海床高度图，不生成、不拉 BE。 */
	@Unique
	private static boolean radar$nearLand(ServerLevel sl, int wx, int wz) {
		int sea = sl.getSeaLevel();
		for (int i = 0; i < RING_X.length; i++) {
			if (radar$columnLand(sl, wx + RING_X[i], wz + RING_Z[i], sea)) return true;
		}
		return false;
	}

	@Unique
	private static boolean radar$columnLand(ServerLevel sl, int x, int z, int sea) {
		ChunkAccess chunk = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return false;
		int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
		if (floor < sea) return false;
		Holder<Biome> h = radar$biomeOf(chunk, x, sea, z);
		if (h == null) return true;
		if (h.is(BiomeTags.IS_BEACH)) return true;
		if (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN) || h.is(BiomeTags.IS_RIVER)) {
			return false;
		}
		return true;
	}

	@Unique
	private static Holder<Biome> radar$biomeNow(ServerLevel sl, int x, int z) {
		ChunkAccess chunk = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return null;
		return radar$biomeOf(chunk, x, sl.getSeaLevel(), z);
	}

	@Unique
	private static Holder<Biome> radar$biomeOf(ChunkAccess chunk, int x, int y, int z) {
		try {
			return chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
		} catch (Throwable t) {
			return null;
		}
	}
}
