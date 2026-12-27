package com.yourname.radaraddon.vs2;

/** Validate unbound handles in the presence of server-only and multiple live ship implementations. */
public final class TrackLookupChecks {
    public static class ServerShip {
        Object current = new Object();
        public Object getTransform() { return current; }
    }
    public static class ClientShip extends ServerShip {
        public Object getRenderTransform() { return current; }
    }
    public static class OtherShip {
        public String getRenderTransform() { return "second"; }
    }
    public static void main(String[] args) {
        var lookup = new RenderTransformLookup("getRenderTransform");
        var sim = new RenderTransformLookup("getTransform");
        var client = new ClientShip();
        var server = new ServerShip();
        var other = new OtherShip();
        for (int i = 0; i < 10000; i++) {
            client.current = new Object();
            if (lookup.read(client) != client.current || lookup.read(server) != null
                    || sim.read(client) != client.current || sim.read(server) != server.current
                    || !"second".equals(lookup.read(other)) || lookup.read(null) != null)
                throw new AssertionError(i);
        }
        System.out.println("Live ship transforms PASS 10000 changes");
    }
}
