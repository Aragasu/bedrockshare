package dev.bedrockshare;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Small helpers: paths, chat output, verified downloads, port probing.
 *
 * <p>Minecraft is not thread safe, so anything that touches the game (chat messages, server
 * state) goes through {@link #post(Runnable)} and is executed on the render thread from
 * {@link Poller}. Background threads never call into the game directly.</p>
 */
public final class Tools {
    private static final ConcurrentLinkedQueue<Runnable> CLIENT_TASKS = new ConcurrentLinkedQueue<>();

    private Tools() {
    }

    /** Queues work to run on the client thread (drained every tick). Safe from any thread. */
    public static void post(Runnable task) {
        CLIENT_TASKS.add(task);
    }

    public static void drainClientTasks() {
        Runnable task;
        while ((task = CLIENT_TASKS.poll()) != null) {
            try {
                task.run();
            } catch (Exception e) {
                BedrockShareClient.LOGGER.warn("client task failed: {}", e.toString());
            }
        }
    }

    public static Path root() {
        Path base = Minecraft.getInstance().gameDirectory.toPath();
        Path p = base.resolve("bedrockshare");
        // Carries the cached Xbox token and the downloaded jars over from the pre-rename build,
        // so upgrading does not force another sign-in or a re-download.
        Path legacy = base.resolve("switchshare");
        if (!Files.exists(p) && Files.isDirectory(legacy)) {
            try {
                Files.move(legacy, p);
            } catch (Exception ignored) {
                // worst case: a fresh directory, which only means signing in once more
            }
        }
        createDirs(p);
        return p;
    }

    public static Path dir(String name) {
        Path p = root().resolve(name);
        createDirs(p);
        return p;
    }

    private static void createDirs(Path p) {
        try {
            Files.createDirectories(p);
        } catch (Exception e) {
            throw new IllegalStateException("cannot create " + p, e);
        }
    }

    public static void chat(String message) {
        BedrockShareClient.LOGGER.info("[BedrockShare] {}", message);
        post(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("[BedrockShare] " + message));
            }
        });
    }

    /** Downloads to {@code target} unless it is already present with the expected hash. */
    public static void ensureFile(Path target, String url, String expectedSha256) throws Exception {
        if (Files.isRegularFile(target) && expectedSha256.equalsIgnoreCase(sha256(target))) {
            return;
        }
        chat("downloading " + target.getFileName() + " (one time)");
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", "BedrockShare");
        try (InputStream in = conn.getInputStream(); OutputStream out = Files.newOutputStream(tmp)) {
            in.transferTo(out);
        }
        String actual = sha256(tmp);
        if (!actual.equalsIgnoreCase(expectedSha256)) {
            Files.deleteIfExists(tmp);
            throw new IllegalStateException("checksum mismatch for " + target.getFileName()
                    + ": expected " + expectedSha256 + " but got " + actual);
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    public static String sha256(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[16 * 1024];
            int read;
            while ((read = in.read(buf)) > 0) {
                md.update(buf, 0, read);
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }

    public static boolean portOpen(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 300);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Removes ANSI colour codes so log lines can be matched and shown. */
    public static String stripAnsi(String line) {
        return line.replaceAll("\\u001B\\[[;\\d]*m", "");
    }
}
