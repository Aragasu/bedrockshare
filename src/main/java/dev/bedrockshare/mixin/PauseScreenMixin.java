package dev.bedrockshare.mixin;

import dev.bedrockshare.FriendsScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a "Bedrock Friends" button to the escape menu. */
@Mixin(PauseScreen.class)
public class PauseScreenMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void bedrockshare$addButton(CallbackInfo ci) {
        PauseScreen self = (PauseScreen) (Object) this;
        Button button = Button.builder(Component.literal("Bedrock Friends"), b ->
                        net.minecraft.client.Minecraft.getInstance()
                                .setScreenAndShow(new FriendsScreen(self)))
                .bounds(self.width / 2 - 100, self.height - 60, 200, 20)
                .build();
        ((ScreenAccessor) self).bedrockshare$addRenderableWidget(button);
    }
}
