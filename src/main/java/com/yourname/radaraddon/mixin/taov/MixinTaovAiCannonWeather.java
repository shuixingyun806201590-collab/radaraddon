package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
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
 * AI 船主炮：昼夜/天气叠在 TAOV 散布偏移上（不改蓝图 NBT）。
 * 正午最准，早晨一般，傍晚更差，夜里最差；雨差一点，雷暴更差。
 * 织进 taov 禁止硬引用其它 radaraddon 类。
 */
@Mixin(value = AIBigCannonControllerBlockEntity.class, remap = false)
public abstract class MixinTaovAiCannonWeather {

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
	private static Field radar$randh;
	@Unique
	private static Field radar$randy;
	@Unique
	private static boolean radar$fieldsTried;

	@Unique
	private double radar$h0;
	@Unique
	private double radar$y0;

	@Inject(method = "scheduleFire", at = @At("HEAD"), remap = false, require = 0)
	private void radar$snapSpread(VariableTicker.TickCallback callback, CallbackInfo ci) {
		radar$h0 = radar$get(this, radar$randh());
		radar$y0 = radar$get(this, radar$randy());
	}

	@Inject(method = "scheduleFire", at = @At("RETURN"), remap = false, require = 0)
	private void radar$weatherSpread(VariableTicker.TickCallback callback, CallbackInfo ci) {
		try {
			Level level = ((BlockEntity) (Object) this).getLevel();
			if (!(level instanceof ServerLevel sl)) return;
			double h = radar$get(this, radar$randh());
			double y = radar$get(this, radar$randy());
			if (h == radar$h0 && y == radar$y0) return;
			double mul = radar$spreadMul(sl);
			if (mul == 1.0) return;
			radar$scale(this, radar$randh(), mul);
			radar$scale(this, radar$randy(), mul);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private double radar$spreadMul(Level level) {
		return radar$timeMul(level) * radar$weatherMul(level);
	}

	/** 游戏钟：0=6:00。早晨一般、正午最准、傍晚差于早晨、夜里最差。 */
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
	private static Field radar$randh() {
		radar$fields();
		return radar$randh;
	}

	@Unique
	private static Field radar$randy() {
		radar$fields();
		return radar$randy;
	}

	@Unique
	private static void radar$fields() {
		if (radar$fieldsTried) return;
		radar$fieldsTried = true;
		radar$randh = radar$find("randh");
		radar$randy = radar$find("randy");
	}

	@Unique
	private static Field radar$find(String name) {
		Class<?> c = AIBigCannonControllerBlockEntity.class;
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
