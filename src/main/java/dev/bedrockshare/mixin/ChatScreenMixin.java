package dev.bedrockshare.mixin;

import dev.bedrockshare.ShareCommand;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts our command before chat is sent, so the server never sees it. */
@Mixin(ChatScreen.class)
public class ChatScreenMixin {
    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void bedrockshare$handleChatInput(String message, boolean addToHistory, CallbackInfo ci) {
        if (ShareCommand.handle(message)) {
            ci.cancel();
        }
    }
}
