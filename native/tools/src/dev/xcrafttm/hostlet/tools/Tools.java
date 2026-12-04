package dev.xcrafttm.hostlet.tools;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Enumeration;

/**
 * Helpers that run inside the same Java runtime as a server (compiled for Java 8, runs on 8–25).
 *
 * <pre>
 * truststore OUT DIR...   JKS trust store = the runtime's cacerts + PEM certificates from DIRs
 *                         (Android's system CA folders), password "changeit"
 * netcheck                checks DNS + HTTPS to the services Minecraft servers need
 * </pre>
 */
public final class Tools {
    private Tools() {}

    public static void main(String[] args) throws Exception {
        if (args.length >= 2 && args[0].equals("truststore")) {
            truststore(args);
        } else if (args.length == 1 && args[0].equals("netcheck")) {
            System.exit(netcheck() ? 0 : 1);
        } else {
            System.err.println("usage: truststore OUT DIR... | netcheck");
            System.exit(2);
        }
    }

    private static void truststore(String[] args) throws Exception {
        KeyStore out = KeyStore.getInstance("JKS");
        out.load(null, null);
        int fromRuntime = 0;
        File cacerts = new File(System.getProperty("java.home"), "lib/security/cacerts");
        if (cacerts.isFile()) {
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            try (InputStream in = new FileInputStream(cacerts)) {
                ks.load(in, null);
            } catch (IOException e) {
                ks = KeyStore.getInstance("JKS");
                try (InputStream in = new FileInputStream(cacerts)) {
                    ks.load(in, null);
                }
            }
            for (Enumeration<String> e = ks.aliases(); e.hasMoreElements(); ) {
                String alias = e.nextElement();
                Certificate c = ks.getCertificate(alias);
                if (c != null) {
                    out.setCertificateEntry("jre-" + alias, c);
                    fromRuntime++;
                }
            }
        }
        int fromSystem = 0;
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        for (int i = 2; i < args.length; i++) {
            File[] files = new File(args[i]).listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                X509Certificate cert;
                try {
                    cert = (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(pem(f)));
                } catch (Exception e) {
                    continue; // not a certificate
                }
                out.setCertificateEntry("android-" + f.getName(), cert);
                fromSystem++;
            }
        }
        File target = new File(args[1]);
        File tmp = new File(target.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(tmp)) {
            out.store(o, "changeit".toCharArray());
        }
        if (!tmp.renameTo(target)) {
            target.delete();
            if (!tmp.renameTo(target)) throw new IOException("cannot write " + target);
        }
        System.out.println("truststore " + fromRuntime + " runtime + " + fromSystem + " system certificates");
    }

    /** The first PEM block of a file (Android's CA files have a text dump after it). */
    private static byte[] pem(File f) throws IOException {
        byte[] all = new byte[(int) f.length()];
        try (InputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < all.length) {
                int n = in.read(all, off, all.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        String s = new String(all, StandardCharsets.US_ASCII);
        int b = s.indexOf("-----BEGIN CERTIFICATE-----");
        int e = s.indexOf("-----END CERTIFICATE-----");
        if (b < 0 || e < b) return all;
        return s.substring(b, e + 25).getBytes(StandardCharsets.US_ASCII);
    }

    /** Services a server needs: login/skins, libraries and downloads, content stores. */
    private static final String[][] CHECKS = {
        {"auth", "https://sessionserver.mojang.com/session/minecraft/hasJoined?username=hostlet&serverId=hostlet"},
        {"skins", "https://sessionserver.mojang.com/session/minecraft/profile/069a79f444e94726a5befca90e38aaf5?unsigned=false"},
        {"profiles", "https://api.minecraftservices.com/minecraft/profile/lookup/name/Notch"},
        {"profiles", "https://api.mojang.com/users/profiles/minecraft/Notch"},
        {"textures", "https://textures.minecraft.net/texture/292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680"},
        {"keys", "https://api.minecraftservices.com/publickeys"},
        {"versions", "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"},
        {"libraries", "https://libraries.minecraft.net/"},
        {"downloads", "https://piston-data.mojang.com/"},
        {"paper", "https://fill.papermc.io/v3/projects"},
        {"maven", "https://repo.papermc.io/repository/maven-public/"},
        {"maven", "https://repo1.maven.org/maven2/"},
        {"fabric", "https://maven.fabricmc.net/"},
        {"forge", "https://maven.minecraftforge.net/"},
        {"neoforge", "https://maven.neoforged.net/releases/"},
        {"modrinth", "https://api.modrinth.com/v2/"},
    };

    /** Prints one line per check: `OK|FAIL <name> <host> <status|error> <ms>`. */
    private static boolean netcheck() {
        boolean allOk = true;
        for (String[] check : CHECKS) {
            long start = System.nanoTime();
            String host = "?";
            try {
                URL url = new URL(check[1]);
                host = url.getHost();
                InetAddress.getAllByName(host);
                HttpURLConnection c = (HttpURLConnection) url.openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "XC-Hostlet-netcheck");
                c.setInstanceFollowRedirects(false);
                int code = c.getResponseCode();
                c.disconnect();
                // Any HTTP answer proves DNS, routing and TLS work; 5xx means the service is down.
                boolean ok = code < 500;
                allOk &= ok;
                System.out.println((ok ? "OK " : "FAIL ") + check[0] + " " + host + " " + code + " " + ms(start));
            } catch (Exception e) {
                allOk = false;
                String msg = (e.getClass().getSimpleName() + ": " + e.getMessage()).replace('\n', ' ');
                System.out.println("FAIL " + check[0] + " " + host + " " + msg + " " + ms(start));
            }
        }
        return allOk;
    }

    private static long ms(long start) {
        return (System.nanoTime() - start) / 1_000_000L;
    }
}
