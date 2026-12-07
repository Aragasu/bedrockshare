package dev.bedrockshare;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;

/**
 * Owns the share lifecycle. The client thread only does the fast bits that touch the game
 * (publishing to LAN, flipping authentication, restoring both). Everything slow - downloads,
 * Geyser boot, starting the broadcaster - runs on a worker thread so the game never freezes.
 */
public final class ShareSession {
    private enum State { IDLE, STARTING, ACTIVE, STOPPING }

    private static final int[] LAN_PORTS = {25565, 25566, 25567, 25568, 0};

    private static State state = State.IDLE;
    private static GeyserProcess geyser;
    private static BroadcasterProcess broadcaster;
    private static volatile boolean cancelRequested;
    private static boolean geyserGui;
    private static int lanPort;
    private static String advertisedHost = "127.0.0.1";

    private ShareSession() {
    }

    public static boolean isSharing() {
        return state == State.STARTING || state == State.ACTIVE;
    }

    /** Address a Bedrock client is told to connect to, e.g. 192.168.0.76:19132. */
    public static String advertisedAddress() {
        String host = advertisedHost == null ? Net.localIpv4() : advertisedHost;
        return host + ":" + GeyserProcess.BEDROCK_PORT;
    }

    public static void status() {
        if (state == State.IDLE) {
            Tools.chat("not sharing. use /bedrockshare start [gui]");
            return;
        }
        Tools.chat("state=" + state + " lanPort=" + lanPort + " advertised=" + advertisedHost
                + ":" + GeyserProcess.BEDROCK_PORT + " geyserGui=" + geyserGui
                + " geyserAlive=" + (geyser != null && geyser.isAlive())
                + " broadcasterAlive=" + (broadcaster != null && broadcaster.isAlive()));
    }

    /** Last-resort cleanup for JVM shutdown: never leave child processes behind. */
    public static void shutdown() {
        cancelRequested = true;
        BroadcasterProcess b;
        GeyserProcess g;
        synchronized (ShareSession.class) {
            b = broadcaster;
            g = geyser;
            broadcaster = null;
            geyser = null;
        }
        if (b != null) {
            b.stop();
        }
        if (g != null) {
            g.stop();
        }
    }

    public static void start(Minecraft mc, boolean gui) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            Tools.chat("load a singleplayer world first");
            return;
        }

        int javaPort = server.getPort();
        synchronized (ShareSession.class) {
            if (state != State.IDLE) {
                Tools.chat("already sharing - /bedrockshare stop first");
                return;
            }
            if (!server.isPublished()) {
                javaPort = publish(server);
            }
            if (javaPort <= 0) {
                Tools.chat("could not open the world to LAN (is the world still loading?)");
                return;
            }
            // Bedrock guests have no Java account, so Geyser can only pass them on to a server
            // that does not demand one. Sharing is opt-in and only advertised to your friends.
            server.setUsesAuthentication(false);
            cancelRequested = false;
            geyserGui = gui;
            lanPort = javaPort;
            advertisedHost = Net.localIpv4();
            state = State.STARTING;
        }

        int port = javaPort;
        Tools.chat("world open on 127.0.0.1:" + port + " - starting Geyser"
                + (gui ? " with its console window" : " headless") + " in the background");
        Thread worker = new Thread(() -> runStart(port, gui), "bedrockshare-start");
        worker.setDaemon(true);
        worker.start();
    }

    /** Slow path, never on the render thread. */
    private static void runStart(int javaPort, boolean gui) {
        GeyserProcess g = null;
        try {
            g = new GeyserProcess(javaPort, gui);
            g.start();
            if (cancelRequested) {
                g.stop();
                return;
            }
            if (!g.awaitReady(120_000) || cancelRequested) {
                Tools.chat("Geyser did not open 19132 - see bedrockshare/geyser/latest.log");
                g.stop();
                restore();
                return;
            }
            Tools.chat("Geyser is up on 19132 (NetherNet) for " + advertisedHost);

            BroadcasterProcess b = new BroadcasterProcess(advertisedHost, GeyserProcess.BEDROCK_PORT);
            b.start();
            synchronized (ShareSession.class) {
                if (cancelRequested) {
                    b.stop();
                    g.stop();
                    return;
                }
                geyser = g;
                broadcaster = b;
                state = State.ACTIVE;
            }
            Tools.chat("publishing to Xbox Live - open microsoft.com/link if a code appears");
        } catch (Exception e) {
            BedrockShareClient.LOGGER.error("share start failed", e);
            Tools.chat("failed: " + e.getMessage());
            if (g != null) {
                g.stop();
            }
            restore();
        }
    }

    private static int publish(IntegratedServer server) {
        for (int port : LAN_PORTS) {
            if (server.publishServer(MinecraftServer.MultiplayerScope.LAN, false, port)) {
                return server.getPort();
            }
        }
        return -1;
    }

    public static void stop() {
        synchronized (ShareSession.class) {
            if (state == State.IDLE) {
                return;
            }
            cancelRequested = true;
            state = State.STOPPING;
        }
        Thread worker = new Thread(() -> {
            BroadcasterProcess b;
            GeyserProcess g;
            synchronized (ShareSession.class) {
                b = broadcaster;
                g = geyser;
                broadcaster = null;
                geyser = null;
            }
            if (b != null) {
                b.stop();
            }
            if (g != null) {
                g.stop();
            }
            restore();
            Tools.chat("stopped sharing");
        }, "bedrockshare-stop");
        worker.setDaemon(true);
        worker.start();
    }

    /** Puts the world back to normal on the client thread. */
    private static void restore() {
        Tools.post(() -> {
            Minecraft mc = Minecraft.getInstance();
            IntegratedServer server = mc.getSingleplayerServer();
            if (server != null) {
                server.setUsesAuthentication(true);
                if (server.isPublished()) {
                    server.unpublishServer();
                }
            }
            synchronized (ShareSession.class) {
                state = State.IDLE;
                cancelRequested = false;
            }
        });
    }
}
