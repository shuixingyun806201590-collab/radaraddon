package com.yourname.radaraddon.eventveh;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/**
 * PL-010 蓝图存取层接口（当前实现：{@link EventVehVModBackend}，VMod 服务器蓝图）。
 * capture/spawn 是异步的：VMod 在自己的服务端队列里分 tick 完成，结果在服务端主线程回调。
 * 顶层接口。
 */
public interface EventVehBackend {

    /** 后端可用（VMod 已装且接口签名对得上）；不可用时返回原因，可用返回 null。 */
    String unavailableReason();

    /** 采集 ship（及与其相连的船）。立即失败返回原因；否则 null，完成时回调（失败时 result.error 非空）。 */
    String capture(ServerLevel level, Object ship, Consumer<EventVehSchem> done);

    /** 读字节里的元数据（半尺寸、船数），不放置。坏数据返回 error。 */
    EventVehSchem inspect(byte[] data);

    /** 以 center 为中心、绕竖轴 yawRad 放出。立即失败返回原因；否则 null，完成时回调新船 id 列表（空 = 失败）。 */
    String spawn(ServerLevel level, byte[] data, Vec3 center, double yawRad, Consumer<List<Long>> done);
}
