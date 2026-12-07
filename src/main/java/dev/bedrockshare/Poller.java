package dev.bedrockshare;

import net.minecraft.client.Minecraft;

/**
 * Runs on the render thread every client tick: drains work queued by background threads and
 * stops sharing if the world goes away. Sharing itself is driven by {@link ShareCommand}
 * (/bedrockshare ...), not by a key.
 */
public final class Poller {
    private static boolean loggedHook;

    private Poller() {
    }

    public static void tick() {
        Tools.drainClientTasks();

        if (!loggedHook) {
            loggedHook = true;
            BedrockShareClient.LOGGER.info("BedrockShare ready - use /bedrockshare start [gui] in a world");
        }

        Minecraft mc = Minecraft.getInstance();

        // Leaving the world (or quitting to the title screen) must never leave Geyser and the
        // broadcaster running in the background.
        if (ShareSession.isSharing() && mc.getSingleplayerServer() == null) {
            BedrockShareClient.LOGGER.info("world closed - stopping the share automatically");
            ShareSession.stop();
        }
    }
}
