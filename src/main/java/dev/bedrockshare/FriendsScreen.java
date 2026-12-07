package dev.bedrockshare;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Bedrock-style friends screen: list friends, select one, invite it, remove it, add a new
 * gamertag, and start/stop hosting - all from the pause menu.
 *
 * <p>Rows are buttons on purpose: it needs no raw text rendering API, which keeps it robust
 * across menu rewrites.</p>
 *
 * <p>Layout is computed from the screen height so the friend rows and the control rows never
 * overlap, whatever GUI scale the player uses.</p>
 */
public class FriendsScreen extends Screen {
    private static final int ROW_H = 22;
    private static final int MAX_ROWS = 8;
    /** Horizontal band used by every control, centred on the screen. */
    private static final int CONTENT_W = 310;

    private final Screen parent;
    private EditBox gamertagBox;
    private final List<Button> rowButtons = new ArrayList<>();
    private List<XboxLive.Friend> friends = List.of();
    private int selected = -1;
    private int scroll;
    private int visibleRows = MAX_ROWS;

    public FriendsScreen(Screen parent) {
        super(Component.literal("Bedrock Friends"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rowButtons.clear();
        int left = this.width / 2 - CONTENT_W / 2;
        // Four control rows at the bottom, 24px apart, last one for Back.
        int row1 = this.height - 112;
        int row2 = this.height - 88;
        int row3 = this.height - 64;
        int row4 = this.height - 34;
        int rowsTop = 36;
        visibleRows = Math.max(1, Math.min(MAX_ROWS, (row1 - 8 - rowsTop) / ROW_H));

        gamertagBox = new EditBox(this.font, left, row1, 200, 20, Component.literal("Gamertag"));
        gamertagBox.setMaxLength(32);
        addRenderableWidget(gamertagBox);

        addRenderableWidget(Button.builder(Component.literal("Add friend"), b -> run("adding friend", () -> {
            String gt = gamertagBox.getValue().trim();
            if (gt.isEmpty()) {
                Tools.chat("type a gamertag first");
                return;
            }
            String xuid = XboxLive.resolve(gt);
            XboxLive.addFriend(xuid);
            Tools.chat("friend request sent to " + gt);
            refresh();
        })).bounds(left + 205, row1, 105, 20).build());

        // No invite button: Xbox's multiplayer activity service rejects invites from clients
        // without a title token ("Missing title Id claim"), so it could only ever fail.
        addRenderableWidget(Button.builder(Component.literal("Remove selected"), b -> run("removing", () -> {
            XboxLive.Friend f = selectedFriend();
            if (f == null) {
                Tools.chat("select a friend first");
                return;
            }
            XboxLive.removeFriend(f.xuid());
            Tools.chat("removed " + f.gamertag());
            refresh();
        })).bounds(left, row2, 150, 20).build());

        addRenderableWidget(Button.builder(hostLabel(), b -> {
            if (ShareSession.isSharing()) {
                ShareSession.stop();
            } else {
                ShareSession.start(this.minecraft, false);
            }
            b.setMessage(hostLabel());
        }).bounds(left, row3, 150, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Refresh"), b -> refresh())
                .bounds(left + 160, row3, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("^"), b -> scrollBy(-visibleRows))
                .bounds(left + 262, row3, 22, 20).build());
        addRenderableWidget(Button.builder(Component.literal("v"), b -> scrollBy(visibleRows))
                .bounds(left + 286, row3, 22, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Back"), b -> this.onClose())
                .bounds(this.width / 2 - 50, row4, 100, 20).build());

        rebuildRows(left);
        refresh();
    }

    private static Component hostLabel() {
        return Component.literal(ShareSession.isSharing() ? "Stop hosting" : "Host world");
    }

    private XboxLive.Friend selectedFriend() {
        return selected >= 0 && selected < friends.size() ? friends.get(selected) : null;
    }

    private void scrollBy(int delta) {
        int max = Math.max(0, friends.size() - visibleRows);
        scroll = Math.max(0, Math.min(max, scroll + delta));
        rebuildRows(this.width / 2 - CONTENT_W / 2);
    }

    private void rebuildRows(int left) {
        for (Button b : rowButtons) {
            this.removeWidget(b);
        }
        rowButtons.clear();
        for (int i = 0; i < visibleRows; i++) {
            int index = scroll + i;
            Button row = Button.builder(Component.literal(" "), b -> {
                selected = index;
                applyRowLabels();
            }).bounds(left, 36 + i * ROW_H, CONTENT_W, 20).build();
            rowButtons.add(row);
            addRenderableWidget(row);
        }
        applyRowLabels();
    }

    private void applyRowLabels() {
        for (int i = 0; i < rowButtons.size(); i++) {
            int index = scroll + i;
            Button row = rowButtons.get(i);
            if (index < friends.size()) {
                XboxLive.Friend f = friends.get(index);
                row.setMessage(Component.literal((index == selected ? "> " : "  ") + f.gamertag()));
                row.active = true;
            } else {
                row.setMessage(Component.literal(" "));
                row.active = false;
            }
        }
    }

    private void refresh() {
        Thread t = new Thread(() -> {
            try {
                if (!XboxLive.ensureSignedIn()) {
                    Tools.chat("not signed in to Xbox - use /bedrockshare login (code appears in chat)");
                    return;
                }
                List<XboxLive.Friend> list = XboxLive.friends();
                Tools.post(() -> {
                    friends = list;
                    selected = Math.min(selected, friends.size() - 1);
                    scroll = 0;
                    applyRowLabels();
                    Tools.chat("friends: " + friends.size() + " (" + XboxLive.self() + ")");
                });
            } catch (Exception e) {
                Tools.chat("friends list failed: " + e);
            }
        }, "bedrockshare-friends");
        t.setDaemon(true);
        t.start();
    }

    private static void run(String what, ThrowingRunnable action) {
        Thread t = new Thread(() -> {
            try {
                action.run();
            } catch (Exception e) {
                BedrockShareClient.LOGGER.warn("{} failed", what, e);
                Tools.chat(what + " failed: " + e);
            }
        }, "bedrockshare-action");
        t.setDaemon(true);
        t.start();
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }
}
