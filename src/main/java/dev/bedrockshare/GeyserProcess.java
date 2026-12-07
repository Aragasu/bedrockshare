package dev.bedrockshare;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs Geyser Standalone as a child JVM (256 MB cap) so a Geyser crash or leak can never take
 * the game down with it, and so Geyser's Java version support is independent of ours.
 *
 * <p>Every method here is called from a background thread; nothing touches the game.</p>
 */
public final class GeyserProcess {
    /** Bedrock players reach this port: TCP for NetherNet signaling, UDP for WebRTC media. */
    public static final int BEDROCK_PORT = 19132;

    private static final String JAR_URL =
            "https://download.geysermc.org/v2/projects/geyser/versions/2.12.1/builds/1318/downloads/standalone";
    private static final String JAR_SHA256 =
            "69dcba8030a479032f68895c13e5c24face21a925d93a0ad792d60a80ab1984f";

    private final int javaPort;
    private final boolean gui;
    private final Path dir;
    private Process process;

    public GeyserProcess(int javaPort, boolean gui) {
        this.javaPort = javaPort;
        this.gui = gui;
        this.dir = Tools.dir("geyser");
    }

    public void start() throws Exception {
        Path jar = dir.resolve("Geyser-Standalone.jar");
        Tools.ensureFile(jar, JAR_URL, JAR_SHA256);
        writeConfig();

        List<String> cmd = new ArrayList<>();
        cmd.add(javaExecutable());
        cmd.add("-Xms32m");
        cmd.add("-Xmx256m");
        cmd.add("-XX:+UseSerialGC");
        cmd.add("-DgeyserTransport=nethernet");
        cmd.add("-DgeyserUdpPort=" + BEDROCK_PORT);
        cmd.add("-DgeyserSignalingPort=" + BEDROCK_PORT);
        cmd.add("-jar");
        cmd.add(jar.toAbsolutePath().toString());
        // Must come after the jar (program arguments, not JVM options). Headless unless the user
        // asked for the console window with /bedrockshare start gui.
        cmd.add(gui ? "--gui" : "--nogui");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dir.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(new File(dir.toFile(), "latest.log"));
        pb.redirectInput(ProcessBuilder.Redirect.from(new File(isWindows() ? "NUL" : "/dev/null")));
        process = pb.start();
        BedrockShareClient.LOGGER.info("started Geyser (pid {}) for java port {}", process.pid(), javaPort);
    }

    private void writeConfig() throws Exception {
        // Geyser fills in every key we omit from its own defaults, so a minimal file is enough.
        String yaml = """
                bedrock:
                  address: 0.0.0.0
                  port: %d
                  transport: nethernet
                  signaling:
                    mode: builtin
                    # Needs to stay enabled: with it off Geyser only advertises the LAN
                    # address, so a player on another network has no route to try.
                    stun-discovery: true
                remote:
                  address: 127.0.0.1
                  port: %d
                  auth-type: offline
                """.formatted(BEDROCK_PORT, javaPort);
        Files.writeString(dir.resolve("config.yml"), yaml, StandardCharsets.UTF_8);
    }

    /** Waits for Geyser's NetherNet signaling port to accept TCP connections. */
    public boolean awaitReady(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (process != null && !process.isAlive()) {
                return false;
            }
            if (Tools.portOpen("127.0.0.1", BEDROCK_PORT)) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    public boolean isAlive() {
        return process != null && process.isAlive();
    }

    public void stop() {
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        process = null;
    }

    private static String javaExecutable() {
        String home = System.getProperty("java.home");
        String name = isWindows() ? "java.exe" : "java";
        return Path.of(home, "bin", name).toString();
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
