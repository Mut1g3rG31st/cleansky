package dev.cleansky.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Read-only access to the chat lines on screen, for "Copy chat" (finds the message under the mouse). */
@Mixin(net.minecraft.client.gui.components.ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("trimmedMessages")
    List<GuiMessage.Line> cleanSky$lines();
}
