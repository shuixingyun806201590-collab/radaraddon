package com.yourname.radaraddon.client.perf;

/** Timestamp operations; availability must be checked before either result is read. */
interface MapUploadQueries {
    int create();
    void stamp(int query);
    boolean available(int query);
    long result(int query);
    void delete(int query);
}
