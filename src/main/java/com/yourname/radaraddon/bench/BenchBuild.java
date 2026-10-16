package com.yourname.radaraddon.bench;

import java.io.InputStream;
import java.util.Properties;

public final class BenchBuild {
    private BenchBuild() {}

    public static String identity() {
        Properties p = new Properties();
        try (InputStream in = BenchBuild.class.getClassLoader().getResourceAsStream("radaraddon/build.properties")) {
            if (in != null) p.load(in);
        } catch (Exception ignored) {}
        String commit = p.getProperty("commit", "unknown");
        boolean dirty = Boolean.parseBoolean(p.getProperty("dirty", "false"));
        return dirty ? commit + "+dirty" : commit;
    }
}
