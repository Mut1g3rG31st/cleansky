package dev.cleansky.mixin;

import dev.cleansky.features.chat.ChatExtras;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Local chat only (user requests, not in the original): Infinite chat (lifts vanilla's 100-message limit),
 * Chat timestamps and Compact chat ({@link ChatExtras}); tells Chat tabs about new messages (unread dot). Changes only what your own chat window keeps and
 * shows; mod features still get the original message (Fabric's chat events run before this). Sends nothing.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;

    @ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100))
    private int cleanSky$chatLimit(int limit) {
        return dev.cleansky.Config.get().infiniteChat ? Integer.MAX_VALUE : limit;
    }

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component cleanSky$decorate(Component message) {
        return ChatExtras.decorate(message, allMessages, trimmedMessages);
    }

    @Inject(method = "addMessage", at = @At("TAIL"))
    private void cleanSky$remember(Component message, MessageSignature signature, GuiMessageSource source,
                                   GuiMessageTag tag, CallbackInfo ci) {
        ChatExtras.added(allMessages.isEmpty() ? null : allMessages.getFirst());
        dev.cleansky.features.chat.ChatTabs.added(allMessages.isEmpty() ? null : allMessages.getFirst());
    }
}
