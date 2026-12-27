package com.yourname.radaraddon.client;

/** Exercise actual tick state and partial-tick presentation without loading a client. */
public final class FalloutExposureChecks {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        var film = new FalloutExposure();
        for (float level : new float[]{ .005f, .25f, .45f, .98f, 1f }) {
            film.reset();
            require(film.sample(.5f) == 0);
            for (int i = 0; i < 60; i++) film.tick(level);
            require(film.sample(1) == level);
            float prior = level;
            for (int i = 1; i <= 35; i++) {
                film.tick(0);
                float now = film.sample(1);
                require(Math.abs(film.sample(0)-prior)<1e-6f && now < prior);
                require(film.sample(.5f) >= now && film.sample(.5f) <= prior);
                require((i < 35) == (now > 0));
                prior = now;
            }
            film.tick(0);
            require(film.sample(0) == 0 && film.sample(1) == 0);
            film.tick(level);
            float atEdge = film.sample(1);
            film.tick(0);
            film.tick(1);
            require(film.sample(1) > atEdge);
        }
        System.out.println("PASS 35 ticks, 5 intensity levels, interpolation, re-entry, reset");
    }
}
