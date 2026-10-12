package com.yourname.radaraddon.client.lesson;

import java.util.ArrayList;
import java.util.List;

/** 一场思索的静态数据。 */
public final class LessonSpec {
    public final String id;
    public final String title;
    public final List<LessonCell> cells = new ArrayList<>();
    public final List<LessonCue> cues = new ArrayList<>();
    public final List<LessonActor> actors = new ArrayList<>();
    public float yaw = 38f;
    public float pitch = 28f;
    public float zoom = 1f;
    public float spinX;
    public float spinY;
    public float spinZ;
    public boolean hasSpin;

    public LessonSpec(String id, String title) {
        this.id = id == null ? "" : id;
        this.title = title == null ? id : title;
    }

    public LessonSpec add(LessonCell cell) {
        cells.add(cell);
        return this;
    }

    public LessonSpec cue(LessonCue cue) {
        cues.add(cue);
        return this;
    }

    public LessonSpec actor(LessonActor actor) {
        actors.add(actor);
        return this;
    }

    public int lastTick() {
        int t = 80;
        for (LessonCue c : cues) t = Math.max(t, c.at + 280);
        return t;
    }
}
