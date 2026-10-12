package com.yourname.radaraddon.munition;

/**
 * 挂架内存表键。必须是独立顶层类：挂在 {@link MunitionLoad} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code NoClassDefFoundError}
 *（{@code MunitionLoad$WatchKey}），退世界 / 切维直接打崩。
 */
public final class MunitionLoadWatchKey {
    public final int dim;
    public final long pos;

    public MunitionLoadWatchKey(int dim, long pos) {
        this.dim = dim;
        this.pos = pos;
    }

    public int dim() {
        return dim;
    }

    public long pos() {
        return pos;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MunitionLoadWatchKey k)) return false;
        return dim == k.dim && pos == k.pos;
    }

    @Override
    public int hashCode() {
        return 31 * dim + Long.hashCode(pos);
    }
}
