package dev.bedrockshare.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.bedrockshare.ShareSession;

/**
 * Makes Bedrock chat readable for Java players.
 *
 * <p>Bedrock clients cannot sign chat: they have no Java profile key, so Geyser forwards their
 * messages unsigned. The server accepts them, but a Java client will not render an unverifiable
 * player message as normal chat, which is why a Bedrock player's typing appears to everyone on
 * Bedrock and to nobody on Java.</p>
 *
 * <p>While sharing, every chat message arriving from the Geyser connection (Geyser is local, so
 * its socket is loopback) is re-broadcast as unsigned system chat, which every client renders
 * unconditionally. The vanilla path is cancelled for those senders so the message appears once,
 * never twice.</p>
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerChatMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleChat", at = @At("HEAD"), cancellable = true)
    private void bedrockshare$relayBedrockChat(ServerboundChatPacket packet, CallbackInfo ci) {
        if (player == null || !ShareSession.isSharing()) {
            return;
        }
        ServerGamePacketListenerImpl self = (ServerGamePacketListenerImpl) (Object) this;
        if (!(self.getRemoteAddress() instanceof java.net.InetSocketAddress address) || !address.getAddress().isLoopbackAddress()) {
            return;
        }
        // Only unsigned messages can come from a Bedrock client. The host's own connection and
        // any Java guest on the same machine sign their chat, so they always take the vanilla
        // path and are never re-broadcast.
        if (packet.signature().isPresent()) {
            return;
        }
        String text = packet.message();
        if (text == null || text.isBlank()) {
            ci.cancel();
            return;
        }
        var server = player.level().getServer();
        if (server == null) {
            return;
        }
        Component line = Component.literal("<" + player.getScoreboardName() + "> " + text);
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != player) {
                other.sendSystemMessage(line);
            }
        }
        ci.cancel();
    }
}
