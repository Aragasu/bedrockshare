package dev.bedrockshare;

import net.minecraft.client.Minecraft;

/**
 * Client-side command, intercepted before it is sent to the server.
 *
 * <pre>
 *   /bedrockshare            current state
 *   /bedrockshare start      share with Geyser running headless (no window)
 *   /bedrockshare start gui  share with the Geyser console window open
 *   /bedrockshare stop       stop sharing
 *   /bedrockshare friends    open the friends screen
 *   /bedrockshare login      (re)sign in to Xbox Live
 * </pre>
 */
public final class ShareCommand {
    private static final String ROOT = "/bedrockshare";

    private ShareCommand() {
    }

    /** @return true when the message was one of ours and must not be sent to the server. */
    public static boolean handle(String raw) {
        if (raw == null) {
            return false;
        }
        String message = raw.trim();
        if (!message.equals(ROOT) && !message.startsWith(ROOT + " ")) {
            return false;
        }
        String rest = message.substring(ROOT.length()).trim().toLowerCase();
        Minecraft mc = Minecraft.getInstance();
        switch (rest) {
            case "", "status" -> ShareSession.status();
            case "start", "on", "start nogui", "on nogui" -> ShareSession.start(mc, false);
            case "start gui", "on gui", "gui" -> ShareSession.start(mc, true);
            case "stop", "off" -> ShareSession.stop();
            case "friends", "friend" -> mc.setScreenAndShow(new FriendsScreen(mc.gui.screen()));
            case "login", "signin" -> XboxLive.beginLogin(code -> Tools.chat("sign in: " + code));
            default -> Tools.chat("usage: /bedrockshare start [gui] | stop | friends | login | status");
        }
        return true;
    }
}
