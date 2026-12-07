package dev.bedrockshare;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Friends screen in the shape of Bedrock's friends tab, styled like an Essential-style panel:
 * a dark card, an accent header, a scrollable list of player rows with avatars, and the actions
 * along the bottom.
 *
 * <p>Rows are real widgets (not text drawn by hand) so hover, click and keyboard navigation keep
 * working, but they paint themselves, which is what gives the list its Bedrock look without
 * depending on vanilla button art.</p>
 */
public class FriendsScreen extends Screen {
    private static final int ROW_H = 26;
    private static final int ROW_GAP = 2;
    private static final int MAX_ROWS = 7;

    private static final int DIM = 0xB4000000;
    private static final int PANEL = 0xF0181A21;
    private static final int PANEL_EDGE = 0xFF2B2F3A;
    private static final int ACCENT = 0xFF7C5CFF;
    private static final int HEADER_TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFF98A0AD;
    private static final int ROW_A = 0xFF20242D;
    private static final int ROW_B = 0xFF1C1F27;
    private static final int ROW_HOVER = 0xFF2B3140;
    private static final int ROW_SELECTED = 0xFF2F2A45;
    private static final int AVATAR = 0xFF363C4B;
    private static final int SELECT_TEXT = 0xFFFFFFFF;
    private static final int DOT = 0xFF3DD68C;

    private final Screen parent;
    private EditBox gamertagBox;
    private Button hostButton;
    private final List<Row> rows = new ArrayList<>();
    private List<XboxLive.Friend> friends = List.of();
    private int selected = -1;
    private int scroll;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listTop;
    private int listHeight;
    private int visibleRows = MAX_ROWS;

    public FriendsScreen(Screen parent) {
        super(Component.literal("Bedrock Friends"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rows.clear();
        panelW = Math.min(340, this.width - 20);
        panelH = Math.min(272, this.height - 20);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int innerX = panelX + 14;
        int innerW = panelW - 28;
        listTop = panelY + 44;
        int listBottom = panelY + panelH - 100;
        listHeight = Math.max(ROW_H, listBottom - listTop);
        visibleRows = Math.max(1, Math.min(MAX_ROWS, (listHeight + ROW_GAP) / (ROW_H + ROW_GAP)));

        int addRow = panelY + panelH - 88;
        int actionRow = panelY + panelH - 62;
        int bottomRow = panelY + panelH - 34;

        gamertagBox = new EditBox(this.font, innerX, addRow, innerW - 86, 20, Component.literal("Gamertag"));
        gamertagBox.setMaxLength(32);
        addRenderableWidget(gamertagBox);

        addRenderableWidget(Button.builder(Component.literal("Add"), b -> run("adding friend", () -> {
            String gamertag = gamertagBox.getValue().trim();
            if (gamertag.isEmpty()) {
                Tools.chat("type a gamertag first");
                return;
            }
            String xuid = XboxLive.resolve(gamertag);
            XboxLive.addFriend(xuid);
            Tools.chat("friend request sent to " + gamertag);
            refresh();
        })).bounds(innerX + innerW - 80, addRow, 80, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Remove"), b -> run("removing", () -> {
            XboxLive.Friend friend = selectedFriend();
            if (friend == null) {
                Tools.chat("select a friend first");
                return;
            }
            XboxLive.removeFriend(friend.xuid());
            Tools.chat("removed " + friend.gamertag());
            refresh();
        })).bounds(innerX, actionRow, 90, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Refresh"), b -> refresh())
                .bounds(innerX + 96, actionRow, 90, 20).build());

        addRenderableWidget(Button.builder(Component.literal("^"), b -> scrollBy(-visibleRows))
                .bounds(innerX + innerW - 48, actionRow, 22, 20).build());
        addRenderableWidget(Button.builder(Component.literal("v"), b -> scrollBy(visibleRows))
                .bounds(innerX + innerW - 22, actionRow, 22, 20).build());

        int backW = 78;
        hostButton = addRenderableWidget(Button.builder(hostLabel(), b -> {
            if (ShareSession.isSharing()) {
                ShareSession.stop();
            } else {
                ShareSession.start(this.minecraft, false);
            }
        }).bounds(innerX, bottomRow, innerW - backW - 8, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Back"), b -> this.onClose())
                .bounds(innerX + innerW - backW, bottomRow, backW, 20).build());

        rebuildRows(innerX, innerW);
        refresh();
    }

    @Override
    public void tick() {
        hostButton.setMessage(hostLabel());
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
        applySelection();
    }

    private void rebuildRows(int left, int width) {
        for (Row row : rows) {
            this.removeWidget(row);
        }
        rows.clear();
        for (int i = 0; i < visibleRows; i++) {
            Row row = new Row(left, listTop + i * (ROW_H + ROW_GAP), width, ROW_H, scroll + i, index -> {
                selected = index;
                applySelection();
            });
            rows.add(row);
            addRenderableWidget(row);
        }
        applySelection();
    }

    private void applySelection() {
        for (Row row : rows) {
            int index = scroll + row.slot();
            if (index < friends.size()) {
                XboxLive.Friend friend = friends.get(index);
                row.setGamertag(friend.gamertag());
                row.setPicked(index == selected);
                row.active = true;
                row.visible = true;
            } else {
                row.setGamertag("");
                row.setPicked(false);
                row.active = false;
                row.visible = false;
            }
        }
    }

    private void refresh() {
        Thread t = new Thread(() -> {
            try {
                if (!XboxLive.ensureSignedIn()) {
                    Tools.post(() -> Tools.chat("not signed in - /bedrockshare login shows a code in chat"));
                    return;
                }
                List<XboxLive.Friend> list = XboxLive.friends();
                Tools.post(() -> {
                    friends = list;
                    selected = Math.min(selected, friends.size() - 1);
                    scroll = Math.max(0, Math.min(scroll, Math.max(0, friends.size() - visibleRows)));
                    applySelection();
                });
            } catch (Exception e) {
                Tools.post(() -> Tools.chat("friends list failed: " + e));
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
                Tools.post(() -> Tools.chat(what + " failed: " + e));
            }
        }, "bedrockshare-action");
        t.setDaemon(true);
        t.start();
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partial) {
        extractor.fill(0, 0, this.width, this.height, DIM);

        extractor.fill(panelX, panelY, panelX + panelW, panelY + panelH, PANEL);
        extractor.outline(panelX, panelY, panelX + panelW, panelY + panelH, PANEL_EDGE);
        extractor.fill(panelX, panelY, panelX + panelW, panelY + 3, ACCENT);

        extractor.text(this.font, Component.literal("Bedrock Friends"), panelX + 14, panelY + 12, HEADER_TEXT, true);

        String account = XboxLive.self();
        int accountWidth = this.font.width(account);
        extractor.text(this.font, Component.literal(account), panelX + panelW - 14 - accountWidth, panelY + 12, MUTED);
        extractor.fill(panelX + 12, panelY + 33, panelX + panelW - 12, panelY + 34, PANEL_EDGE);

        String counter = friends.isEmpty()
                ? "No friends to show"
                : friends.size() + (friends.size() == 1 ? " friend" : " friends");
        extractor.text(this.font, Component.literal(counter), panelX + 14, panelY + 24, MUTED);

        if (friends.isEmpty()) {
            extractor.centeredText(this.font, Component.literal("Sign in, then press Refresh"),
                    panelX + panelW / 2, listTop + 18, MUTED);
        }

        extractor.text(this.font, Component.literal("Add a friend by gamertag"), panelX + 14,
                panelY + panelH - 100, MUTED);

        super.extractRenderState(extractor, mouseX, mouseY, partial);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }

    /** One friend row: avatar, gamertag, presence dot, highlight when selected or hovered. */
    private static final class Row extends AbstractWidget {
        private final int slot;
        private final java.util.function.IntConsumer onPick;
        private String gamertag = "";
        private boolean picked;

        Row(int x, int y, int width, int height, int slot, java.util.function.IntConsumer onPick) {
            super(x, y, width, height, Component.empty());
            this.slot = slot;
            this.onPick = onPick;
        }

        int slot() {
            return slot;
        }

        void setGamertag(String gamertag) {
            this.gamertag = gamertag;
        }

        void setPicked(boolean picked) {
            this.picked = picked;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partial) {
            int background = picked ? ROW_SELECTED : (isHovered() ? ROW_HOVER : (slot % 2 == 0 ? ROW_A : ROW_B));
            extractor.fill(getX(), getY(), getRight(), getBottom(), background);
            if (picked) {
                extractor.fill(getX(), getY(), getX() + 3, getBottom(), ACCENT);
            }

            Font font = Minecraft.getInstance().font;
            int avatarX = getX() + 12;
            int avatarY = getY() + (this.height - 16) / 2;
            extractor.fill(avatarX, avatarY, avatarX + 16, avatarY + 16, AVATAR);
            String initial = gamertag.isEmpty() ? "?" : gamertag.substring(0, 1).toUpperCase();
            extractor.centeredText(font, Component.literal(initial), avatarX + 8, avatarY + 4, SELECT_TEXT);

            extractor.text(font, Component.literal(gamertag), avatarX + 24, getY() + (this.height - 8) / 2,
                    SELECT_TEXT);
            extractor.fill(getRight() - 18, getY() + this.height / 2 - 3, getRight() - 12, getY() + this.height / 2 + 3,
                    DOT);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            onPick.accept(slot);
        }
    }
}
