package com.yourname.radaraddon.deadlystrike;

/**
 * 可视化编程实现此接口，由 GUI 路 {@link DsHooks#setProgram} 挂上。
 * 节点不要自己刷弹。
 */
public interface DsProgram {

	DsIntent tick(DsWorldView view);
}
