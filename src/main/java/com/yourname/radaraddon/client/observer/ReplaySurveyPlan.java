package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayClip;
import com.yourname.radaraddon.client.worldmap.WorldMapSurveyFocus;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;

/** The small portion of a verified recording needed for online GPS surveying. */
public record ReplaySurveyPlan(String mapKey, String dimension, List<Long> areas) {
    public String unavailableReason(String currentKey, String currentDimension) {
        if (mapKey.isEmpty()) return "录像缺少世界标识。服务器片段请从原服录像库重新下载。";
        if (currentKey.isEmpty()) return "尚未取得当前世界的 GPS 标识。";
        if (!mapKey.equals(currentKey)) return "请进入录制这段录像的世界再补绘。";
        if (!dimension.equals(currentDimension)) return "请进入录像所在维度 " + dimension + " 再补绘。";
        if (areas.isEmpty()) return "录像没有可测绘的载具或弹药位置。";
        return "";
    }

    /** Sample across the whole timeline, prioritising area crossings over parked hulls. */
    public static ReplaySurveyPlan from(ReplayClip clip) {
        var moving = new LinkedHashSet<Long>();
        var shots = new LinkedHashSet<Long>();
        var visited = new LinkedHashSet<Long>();
        var previous = new HashMap<Long,Long>();
        var frames = clip.frames();
        int slices = Math.min(128,frames.size());
        for (int i=0; i<slices && moving.size()<128; i++) {
            var frame = frames.get(i*(frames.size()-1)/Math.max(1,slices-1));
            for (var pose : frame.poses()) {
                var p = pose.position();
                if (!WorldMapSurveyFocus.valid(p.x(),p.z())) continue;
                long area = WorldMapSurveyFocus.area(p.x(),p.z());
                Long prior = previous.put(pose.id(),area);
                if (prior!=null && prior!=area) {
                    moving.add(prior);
                    if (moving.size()<128) moving.add(area);
                }
                if (visited.size()<128) visited.add(area);
                if (moving.size()>=128) break;
            }
            for (var shot : frame.projectiles()) {
                if (shots.size()>=128) break;
                var p = shot.position();
                if (WorldMapSurveyFocus.valid(p.x(),p.z())) shots.add(WorldMapSurveyFocus.area(p.x(),p.z()));
            }
        }
        for (long area : shots) {
            if (moving.size()>=128) break;
            moving.add(area);
        }
        for (long area : visited) {
            if (moving.size()>=128) break;
            moving.add(area);
        }
        return new ReplaySurveyPlan(clip.mapKey(), clip.dimension(), List.copyOf(moving));
    }
}
