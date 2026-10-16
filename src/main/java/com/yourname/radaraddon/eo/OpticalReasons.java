package com.yourname.radaraddon.eo;

public final class OpticalReasons {
    private OpticalReasons(){}
    public static String explain(String code){
        if(code==null)return "";
        return switch(code){
            case "clear","surface","surface_estimate","hull_bounds" -> "观测清晰";
            case "resolution" -> "目标过小，请放大或接近";
            case "terrain_pending","ship_geometry_pending" -> "观测数据准备中";
            case "target_missing","anchor_destroyed" -> "选中部位已消失，请重新捕获";
            case "range" -> "超出设备观测范围";
            case "smoke" -> "烟雾遮挡";
            case "low_contrast" -> "对比度不足，尝试热成像或缩短距离";
            case "own_platform" -> "本载具结构遮挡视线";
            case "occluded" -> "目标被遮挡";
            case "water" -> "水面遮挡";
            case "glass" -> "玻璃遮挡热成像";
            case "no_surface","no_hit" -> "未测得有效表面";
            case "angular_size" -> "目标过小，请放大或接近";
            case "invalid_input","invalid_target" -> "等待有效设备或目标数据";
            default -> "观测暂不可用";
        };
    }
}
