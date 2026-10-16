package sealtool;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Seals kernel class files inside the production jar. Not shipped. */
public final class SealJar {
    private static final Map<String, String> SEAL = new LinkedHashMap<>();
    private static final String[] CANARY = {"K_EQ", "integrateAero", "rainKa", "cfarMean"};

    static {
        SEAL.put("com/yourname/radaraddon/sensor/RadarKernelWork.class", "assets/radaraddon/seal/r.dat");
        SEAL.put("com/yourname/radaraddon/sensor/PropagationChannelWork.class", "assets/radaraddon/seal/p.dat");
        SEAL.put("com/yourname/radaraddon/flight/FlightKernelWork.class", "assets/radaraddon/seal/f.dat");
    }

    private SealJar() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            throw new IllegalArgumentException("jar path");
        }
        byte[] key = loadKey();
        try {
            for (String arg : args) {
                Path jar = Path.of(arg);
                if (!Files.isRegularFile(jar)) {
                    System.out.println("skip missing " + jar);
                    continue;
                }
                seal(jar, key);
                selfTest(jar);
                System.out.println("sealed " + jar);
            }
        } finally {
            java.util.Arrays.fill(key, (byte) 0);
        }
    }

    static byte[] loadKey() throws Exception {
        String path = System.getProperty("ewSealKeyFile");
        if (path == null || path.isBlank()) {
            throw new IllegalStateException("缺 ewSealKeyFile，不能出可部署包");
        }
        Path file = Path.of(path);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("缺 ewSealKeyFile，不能出可部署包");
        }
        byte[] key = Files.readAllBytes(file);
        if (key.length != 32) {
            throw new IllegalStateException("ewSealKeyFile must be 32 bytes");
        }
        return key;
    }

    private static void seal(Path jar, byte[] key) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry entry = it.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    entries.put(entry.getName(), in.readAllBytes());
                }
            }
        }
        int sealed = 0;
        for (Map.Entry<String, String> item : SEAL.entrySet()) {
            byte[] plain = entries.remove(item.getKey());
            if (plain == null) {
                throw new IllegalStateException("missing " + item.getKey() + " in " + jar);
            }
            if (plain.length < 8 || (plain[0] & 0xFF) != 0xCA || (plain[1] & 0xFF) != 0xFE) {
                throw new IllegalStateException("not a class " + item.getKey());
            }
            entries.put(item.getValue(), encrypt(plain, key));
            sealed++;
        }
        if (sealed != SEAL.size()) {
            throw new IllegalStateException("seal count " + sealed);
        }
        Path tmp = jar.resolveSibling(jar.getFileName().toString() + ".sealing");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        Files.move(tmp, jar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        byte[] packed = Files.readAllBytes(jar);
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry entry = it.nextElement();
                if (!entry.getName().endsWith(".class")) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
                    for (String canary : CANARY) {
                        if (text.contains(canary)) {
                            throw new IllegalStateException(canary + " still in " + entry.getName());
                        }
                    }
                }
            }
        }
        for (String canary : CANARY) {
            if (canary.length() < 6) {
                continue;
            }
            if (indexOf(packed, canary.getBytes(java.nio.charset.StandardCharsets.US_ASCII)) >= 0) {
                throw new IllegalStateException(canary + " still in jar bytes");
            }
        }
    }

    private static byte[] encrypt(byte[] plain, byte[] key) throws Exception {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        byte[] body = cipher.doFinal(plain);
        byte[] out = new byte[4 + nonce.length + body.length];
        out[0] = 'R';
        out[1] = 'K';
        out[2] = 'S';
        out[3] = 'L';
        System.arraycopy(nonce, 0, out, 4, nonce.length);
        System.arraycopy(body, 0, out, 16, body.length);
        return out;
    }

    private static void selfTest(Path jar) throws Exception {
        URL url = jar.toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{url}, ClassLoader.getSystemClassLoader())) {
            Class<?> radar = loader.loadClass("com.yourname.radaraddon.sensor.RadarKernel");
            Method unamb = radar.getMethod("unambRange", double.class);
            float range = (Float) unamb.invoke(null, 2000.0d);
            if (Math.abs(range - 1500f) > 0.01f) {
                throw new IllegalStateException("unambRange " + range);
            }
            Class<?> snap = loader.loadClass("com.yourname.radaraddon.sensor.SensorSnapshot");
            Class<?> prop = loader.loadClass("com.yourname.radaraddon.sensor.PropagationChannel");
            Method climate = prop.getMethod("climate", snap);
            if (climate.invoke(null, new Object[]{null}) == null) {
                throw new IllegalStateException("climate");
            }
            Method band = prop.getMethod("bandGhz", double.class);
            double ghz = (Double) band.invoke(null, 0.03d);
            if (Math.abs(ghz - 10.0d) > 0.001d) {
                throw new IllegalStateException("bandGhz " + ghz);
            }
            Class<?> flight = loader.loadClass("com.yourname.radaraddon.flight.FlightKernel");
            Class<?> sample = loader.loadClass("com.yourname.radaraddon.flight.FlightSample");
            Method integrate = flight.getMethod("integrate", sample, int.class);
            if (integrate.invoke(null, null, 1) == null) {
                throw new IllegalStateException("integrate");
            }
        }
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        if (needle.length == 0 || hay.length < needle.length) {
            return -1;
        }
        for (int i = 0; i <= hay.length - needle.length; i++) {
            boolean match = true;
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return i;
            }
        }
        return -1;
    }
}
