package com.yourname.radaraddon.vs2;

/** 船坞（ship-local）点 → 世界点。客户端实现 = 该船本帧渲染变换；拿不到返回 null。顶层接口，纯 Java。 */
public interface ShipPointTransform {
    double[] point(double x, double y, double z);
}
