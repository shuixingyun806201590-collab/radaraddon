package com.yourname.radaraddon.contraption.weapon;

import com.mojang.logging.LogUtils;

/** Class metadata only; top-level to keep transformed/runtime implementations independently loadable. */
final class TaovCompanionFieldCache extends ClassValue<TaovCompanionFields> {
    @Override protected TaovCompanionFields computeValue(Class<?> type) {
        try {return new TaovCompanionFields(type);}
        catch(Throwable failure) {
            // ClassValue retries on every access if computeValue throws, including linkage failures.
            LogUtils.getLogger().warn("[contraption-weapons] Unsupported TAOV companion layout for {}. Using native pose.",type.getName(),failure);
            return TaovCompanionFields.UNSUPPORTED;
        }
    }
}
