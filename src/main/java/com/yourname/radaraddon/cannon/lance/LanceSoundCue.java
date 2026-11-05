package com.yourname.radaraddon.cannon.lance;

/**
 * 光矛声音事件（LANCE-2，sounds.json light_lance_*）。顶层枚举，纯 Java。
 * 音源：美术成品（Forts 来源，用户 11-06 同意仅本服内部用）转单声道；ready/overload/vent 为同批原始素材截段（见 install_light_lance_sounds.py）。
 */
public enum LanceSoundCue {
    /** laser_charge_ready 3.5 s，进入前摇时。 */
    CHARGE(LanceSoundEmitter.MUZZLE, false, 0),
    /** laser_fire_start 4.29 s，出束时一次，停火截断。 */
    FIRE_START(LanceSoundEmitter.MUZZLE, false, 0),
    /** laser_fire_loop 3.573 s 循环，起音之后 86 tick 接上。 */
    FIRE_LOOP(LanceSoundEmitter.MUZZLE, true, 86),
    /** laser_impact_ready，命中期间循环，挂命中点。 */
    IMPACT_LOOP(LanceSoundEmitter.HIT, true, 0),
    /** laser_stop_ready，停火瞬间。 */
    STOP(LanceSoundEmitter.MUZZLE, false, 0),
    /** post_fire 第二股嘶声截段（降调），热量 ≥0.5 停火时随第一股白烟从散热片排出。 */
    VENT(LanceSoundEmitter.RADIATOR, false, 2),
    /** reload 末段机械咔哒，冷却结束、可再次开火。 */
    READY(LanceSoundEmitter.MUZZLE, false, 0),
    /** reload 中段咔哒升调，过载期间每秒一声。 */
    OVERLOAD(LanceSoundEmitter.MUZZLE, false, 0);

    public final LanceSoundEmitter emitter;
    public final boolean loop;
    public final int delayTicks;

    LanceSoundCue(LanceSoundEmitter emitter, boolean loop, int delayTicks) {
        this.emitter = emitter;
        this.loop = loop;
        this.delayTicks = delayTicks;
    }
}
