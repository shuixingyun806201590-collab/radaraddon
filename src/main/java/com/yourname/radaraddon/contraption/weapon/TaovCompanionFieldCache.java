package com.yourname.radaraddon.contraption.weapon;

/** Class metadata only; top-level to keep transformed/runtime implementations independently loadable. */
final class TaovCompanionFieldCache extends ClassValue<TaovCompanionFields> {
    @Override protected TaovCompanionFields computeValue(Class<?> type) {
        try {return new TaovCompanionFields(type);}
        catch(ReflectiveOperationException failure){throw new IllegalStateException("Unsupported TAOV companion layout",failure);}
    }
}
