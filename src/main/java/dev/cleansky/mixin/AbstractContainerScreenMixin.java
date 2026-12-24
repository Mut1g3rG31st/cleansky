package dev.cleansky.mixin;

import dev.cleansky.features.inventory.ContainerOverlays;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Inventory extras (user request, not in the original; {@link ContainerOverlays}): draws behind/over each
 * slot (rarity background, item numbers, search dimming, lock frame, Spirit Leap classes, slot-bind marks),
 * cancels your own clicks on locked slots and wrong terminal slots, turns a shift-click on a bound slot
 * into the hotbar swap (slot binds) and hides vanilla tooltips over the custom terminal GUI. Reads item stacks
 * only; the only click it sends is the one swap you asked for with your shift-click.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void cleanSky$beforeSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ContainerOverlays.beforeSlot(graphics, (Screen) (Object) this, slot);
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void cleanSky$afterSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ContainerOverlays.afterSlot(graphics, (Screen) (Object) this, slot);
    }

    /** No vanilla item tooltips over the custom terminal GUI and the leap menu. */
    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true)
    private void cleanSky$terminalTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (dev.cleansky.features.dungeons.terminals.TerminalSolver.customGuiActive((Screen) (Object) this)
                || dev.cleansky.features.dungeons.LeapMenu.shown((Screen) (Object) this)) {
            ci.cancel();
        }
    }

    /** While the item search field is focused, keys go to it (E / 1-9 / Q would otherwise close or swap). */
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void cleanSky$searchKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (((Screen) (Object) this).getFocused() instanceof EditBox box && box.isFocused()
                && event.input() != GLFW.GLFW_KEY_ESCAPE) {
            box.keyPressed(event);
            cir.setReturnValue(true);
            return;
        }
        if (ContainerOverlays.isLockKey(event) && ContainerOverlays.toggleHovered((Screen) (Object) this, hoveredSlot)) {
            cir.setReturnValue(true);
            return;
        }
        if (dev.cleansky.KeyBinds.PRICE_LOOKUP.matches(event)
                && dev.cleansky.features.prices.ItemPrices.lookup(hoveredSlot)) {
            cir.setReturnValue(true);
            return;
        }
        if (dev.cleansky.KeyBinds.SLOT_BIND.matches(event)
                && (Object) this instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
            dev.cleansky.features.inventory.SlotBinds.onKey((Screen) (Object) this, hoveredSlot);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
    private void cleanSky$slotClick(Slot slot, int slotId, int button, ContainerInput input, CallbackInfo ci) {
        if (ContainerOverlays.blockClick((AbstractContainerScreen<?>) (Object) this, slot, button, input)) {
            ci.cancel();
            return;
        }
        if (slot != null && dev.cleansky.features.dungeons.terminals.TerminalSolver.blockWrongClick((Screen) (Object) this, slotId)) {
            ci.cancel();
            return;
        }
        if (slot != null && dev.cleansky.features.WardrobeKeybinds.blockEquippedClick((Screen) (Object) this, slotId)) {
            ci.cancel();
            return;
        }
        if (dev.cleansky.features.prices.ItemProtection.blockClick((AbstractContainerScreen<?>) (Object) this, slot, slotId, input)) {
            ci.cancel();
            return;
        }
        if (dev.cleansky.features.inventory.SlotBinds.onClick((Screen) (Object) this, slot, input)) {
            ci.cancel();
            return;
        }
        dev.cleansky.features.dungeons.CroesusHelper.onClick((Screen) (Object) this, slot);
        if (slot != null) {
            dev.cleansky.features.dungeons.terminals.TerminalSolver.onVanillaClick((Screen) (Object) this, slotId, button);
        }
    }
}
