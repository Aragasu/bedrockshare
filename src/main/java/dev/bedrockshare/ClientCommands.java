package dev.bedrockshare;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

/**
 * Adds {@code /bedrockshare} to the client-side command tree.
 *
 * <p>Vanilla validates whatever you type against the dispatcher it received from the server, so an
 * unregistered command is drawn in red ("unknown") and never autocompletes. Registering our nodes
 * here fixes both. The command is still intercepted in {@code ChatScreenMixin} before dispatch, so
 * nothing is ever sent to the server and the tree exists purely for suggestions.</p>
 */
public final class ClientCommands {
    private static final String ROOT = "bedrockshare";

    private ClientCommands() {
    }

    /** Idempotent; called every tick, cheap when already registered. */
    public static void ensureRegistered() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return;
        }
        CommandDispatcher<ClientSuggestionProvider> dispatcher = connection.getCommands();
        if (dispatcher == null || dispatcher.getRoot().getChild(ROOT) != null) {
            return;
        }
        LiteralArgumentBuilder<ClientSuggestionProvider> root =
                LiteralArgumentBuilder.<ClientSuggestionProvider>literal(ROOT)
                        .executes(context -> run("/bedrockshare"));
        root.then(simple("status"));
        root.then(simple("stop"));
        root.then(simple("friends"));
        root.then(simple("login"));
        root.then(LiteralArgumentBuilder.<ClientSuggestionProvider>literal("start")
                .executes(context -> run("/bedrockshare start"))
                .then(LiteralArgumentBuilder.<ClientSuggestionProvider>literal("gui")
                        .executes(context -> run("/bedrockshare start gui")))
                .then(LiteralArgumentBuilder.<ClientSuggestionProvider>literal("nogui")
                        .executes(context -> run("/bedrockshare start nogui"))));
        dispatcher.register(root);
        BedrockShareClient.LOGGER.info("registered /{} in the client command tree", ROOT);
    }

    private static LiteralArgumentBuilder<ClientSuggestionProvider> simple(String name) {
        return LiteralArgumentBuilder.<ClientSuggestionProvider>literal(name)
                .executes(context -> run("/bedrockshare " + name));
    }

    private static int run(String command) {
        ShareCommand.handle(command);
        return 1;
    }
}
