package dev.bedrockshare;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs MCXboxBroadcast (GPL-3.0) as a separate child JVM. It is not bundled: keeping it out of
 * our jar avoids GPL entanglement, isolates its crashes, and lets us cap its heap separately.
 * It publishes the world on Xbox Live so Bedrock friends see it under the Friends tab.
 *
 * <p>The output pump must never die: if it stops, sign-in codes and session errors are lost.</p>
 */
public final class BroadcasterProcess {
    private static final String JAR_URL =
            "https://github.com/MCXboxBroadcast/Broadcaster/releases/download/166/MCXboxBroadcastStandalone.jar";
    private static final String JAR_SHA256 =
            "35d65fbab3c280f6824e9b5c5867adc6f8fcf744ba89276f7603556543af4a20";

    /** "open the page https://www.microsoft.com/link and enter the code XXXXXXXX". */
    private static final Pattern DEVICE_CODE =
            Pattern.compile("microsoft\\.com/link.*?code\\s+([A-Z0-9]{6,12})", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE_ONLY =
            Pattern.compile("\\benter the code ([A-Z0-9]{6,12})\\b", Pattern.CASE_INSENSITIVE);

    private final String geyserHost;
    private final int geyserPort;
    private final Path dir;
    private Process process;
    private Thread pump;

    public BroadcasterProcess(String geyserHost, int geyserPort) {
        this.geyserHost = geyserHost;
        this.geyserPort = geyserPort;
        this.dir = Tools.dir("broadcaster");
    }

    public void start() throws Exception {
        Path jar = dir.resolve("MCXboxBroadcastStandalone.jar");
        Tools.ensureFile(jar, JAR_URL, JAR_SHA256);
        writeConfig();

        List<String> cmd = new ArrayList<>();
        cmd.add(javaExecutable());
        cmd.add("-Xms32m");
        cmd.add("-Xmx256m");
        cmd.add("-XX:+UseSerialGC");
        cmd.add("-jar");
        cmd.add(jar.toAbsolutePath().toString());

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dir.toFile());
        pb.redirectErrorStream(true);
        process = pb.start();
        pump = new Thread(this::pumpOutput, "bedrockshare-broadcaster-log");
        pump.setDaemon(true);
        pump.start();
        BedrockShareClient.LOGGER.info("started MCXboxBroadcast (pid {}) -> {}:{}",
                process.pid(), geyserHost, geyserPort);
    }

    private void writeConfig() throws Exception {
        Files.createDirectories(dir.resolve("config"));
        // The session tells the console where to connect, so this must be the LAN address - a
        // loopback address is unreachable from any other device.
        String yaml = """
                session:
                  remote-address: %s
                  remote-port: %d
                """.formatted(geyserHost, geyserPort);
        Files.writeString(dir.resolve("config").resolve("config.yml"), yaml, StandardCharsets.UTF_8);
    }

    /** Reads the child's output forever, appending to a log and surfacing the sign-in code. */
    private void pumpOutput() {
        Path logPath = dir.resolve("latest.log");
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter log = Files.newBufferedWriter(logPath, StandardCharsets.UTF_8)) {
            String raw;
            while ((raw = reader.readLine()) != null) {
                String line = Tools.stripAnsi(raw);
                BedrockShareClient.LOGGER.info("[broadcaster] {}", line);
                try {
                    log.write(line);
                    log.newLine();
                    log.flush();
                } catch (Exception ignored) {
                    // logging must never stop the pump
                }
                try {
                    react(line);
                } catch (Exception e) {
                    BedrockShareClient.LOGGER.warn("broadcaster line handling failed: {}", e.toString());
                }
            }
        } catch (Exception e) {
            BedrockShareClient.LOGGER.warn("broadcaster output pump stopped: {}", e.toString());
        }
    }

    private void react(String line) {
        Matcher byLink = DEVICE_CODE.matcher(line);
        Matcher byCode = CODE_ONLY.matcher(line);
        if (byLink.find()) {
            Tools.chat("sign in: https://www.microsoft.com/link with code " + byLink.group(1));
        } else if (byCode.find()) {
            Tools.chat("sign in: https://www.microsoft.com/link with code " + byCode.group(1));
        } else if (line.contains("Failed to ping server")) {
            Tools.chat("the world is not answering yet - press F9 to stop, then F9 again");
        } else if (line.contains("Successfully authenticated") || line.contains("Authenticated as")) {
            Tools.chat("signed in - publishing your world to the Friends tab");
        }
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
        pump = null;
    }

    private static String javaExecutable() {
        String home = System.getProperty("java.home");
        String name = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(home, "bin", name).toString();
    }
}
