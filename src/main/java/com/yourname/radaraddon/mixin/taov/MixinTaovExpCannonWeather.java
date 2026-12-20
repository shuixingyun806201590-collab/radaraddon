package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.experimental_naval.weapon.big_cannon.ExperimentalBigCannonControllerBlockEntity;
import com.verr1.taov.util.VariableTicker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * 0.7.21 实验海军主炮：昼夜/天气叠在散布偏移上。
 * 织进 taov 禁止硬引用其它 radaraddon 类。缺类由 plugin 跳过。
 */
@Mixin(value = ExperimentalBigCannonControllerBlockEntity.class, remap = false)
public abstract class MixinTaovExpCannonWeather {

	@Unique
	private static final double MORNING = 1.00;
	@Unique
	private static final double NOON = 0.72;
	@Unique
	private static final double EVENING = 1.28;
	@Unique
	private static final double NIGHT = 1.80;
	@Unique
	private static final double RAIN = 1.18;
	@Unique
	private static final double THUNDER = 1.45;

	@Unique
	private static Field radar$yaw;
	@Unique
	private static Field radar$pitch;
	@Unique
	private static boolean radar$fieldsTried;

	@Unique
	private double radar$y0;
	@Unique
	private double radar$p0;

	@Inject(method = "scheduleFire", at = @At("HEAD"), remap = false, require = 0)
	private void radar$snapSpread(VariableTicker.TickCallback callback, CallbackInfo ci) {
		radar$y0 = radar$get(this, radar$yaw());
		radar$p0 = radar$get(this, radar$pitch());
	}

	@Inject(method = "scheduleFire", at = @At("RETURN"), remap = false, require = 0)
	private void radar$weatherSpread(VariableTicker.TickCallback callback, CallbackInfo ci) {
		try {
			Level level = ((BlockEntity) (Object) this).getLevel();
			if (!(level instanceof ServerLevel sl)) return;
			double y = radar$get(this, radar$yaw());
			double p = radar$get(this, radar$pitch());
			if (y == radar$y0 && p == radar$p0) return;
			double mul = radar$timeMul(sl) * radar$weatherMul(sl);
			if (mul == 1.0) return;
			radar$scale(this, radar$yaw(), mul);
			radar$scale(this, radar$pitch(), mul);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static double radar$timeMul(Level level) {
		long t = level.getDayTime() % 24000L;
		if (t < 0L) t += 24000L;
		if (t >= 23000L || t < 4500L) return MORNING;
		if (t < 7500L) return NOON;
		if (t < 13000L) return EVENING;
		return NIGHT;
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
                double value=(Double)lookup.invoke(null,(BlockEntity)(Object)this,RAIN,THUNDER,false);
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
	private static Field radar$yaw() {
		radar$fields();
		return radar$yaw;
	}

	@Unique
	private static Field radar$pitch() {
		radar$fields();
		return radar$pitch;
	}

	@Unique
	private static void radar$fields() {
		if (radar$fieldsTried) return;
		radar$fieldsTried = true;
		radar$yaw = radar$find("yawSpreadOffset");
		radar$pitch = radar$find("pitchSpreadOffset");
	}

	@Unique
	private static Field radar$find(String name) {
		Class<?> c = ExperimentalBigCannonControllerBlockEntity.class;
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (Throwable ignored) {
			}
			c = c.getSuperclass();
		}
		return null;
	}

	@Unique
	private static void radar$scale(Object be, Field f, double mul) {
		if (f == null) return;
		try {
			Object v = f.get(be);
			if (v instanceof Double d) f.set(be, d.doubleValue() * mul);
			else if (v instanceof Float fl) f.set(be, (float) (fl.floatValue() * mul));
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static double radar$get(Object be, Field f) {
		if (f == null) return 0.0;
		try {
			Object v = f.get(be);
			if (v instanceof Number n) return n.doubleValue();
		} catch (Throwable ignored) {
		}
		return 0.0;
	}
}
