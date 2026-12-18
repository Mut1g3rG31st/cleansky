package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * AutoGFS (port of the reference mod's AutoGFS): every 30 ticks counts the enabled dungeon consumables
 * in your inventory and tops them up from your sacks with "/gfs &lt;item&gt; &lt;amount&gt;" (Ender
 * Pearl to 16, Superboom TNT / Inflatable Jerry / Decoy to 64). Several requests are sent 20 ticks
 * apart. The "Moved … from your Sacks" line is replaced by a short confirmation, and "on cooldown"
 * errors are hidden, as in the original.
 */
public final class AutoGFS {
    private record GfsItem(String name, int stackSize, BooleanSupplier enabled) {}

    private record GfsRequest(String item, int amount) {}

    private record PendingGfs(String item, int amount, long expiresAt) {}

    private static final Pattern STRIP = Pattern.compile("(?i)§[0-9A-FK-OR]");
    private static final List<GfsItem> TARGETS = List.of(
            new GfsItem("Ender Pearl", 16, () -> Config.get().autoGfsPearls),
            new GfsItem("Superboom TNT", 64, () -> Config.get().autoGfsSuperboom),
            new GfsItem("Inflatable Jerry", 64, () -> Config.get().autoGfsJerry),
            new GfsItem("Decoy", 64, () -> Config.get().autoGfsDecoy));
    private static final ArrayDeque<GfsRequest> sendQueue = new ArrayDeque<>();
    private static final List<PendingGfs> pendingGfs = new ArrayList<>();

    private static int globalTicks;
    private static int nextScanTick = 30;
    private static boolean sequencing;
    private static int nextSendTick;

    private AutoGFS() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoGFS::tick);
        ClientReceiveMessageEvents.ALLOW_GAME.register(AutoGFS::onGameMessage);
    }

    private static void sendGfs(String itemName, int amount) {
        Minecraft mc = Minecraft.getInstance();
        if (amount <= 0 || mc.getConnection() == null) {
            return;
        }
        String arg = itemName.toLowerCase(Locale.ROOT).replace("’", "'");
        mc.getConnection().sendCommand("gfs " + arg + " " + amount);
        pendingGfs.add(new PendingGfs(itemName, amount, System.currentTimeMillis() + 6000L));
    }

    private static int countExact(LocalPlayer player, String displayName) {
        int total = 0;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack st = player.getInventory().getItem(slot);
            if (!st.isEmpty() && STRIP.matcher(st.getHoverName().getString()).replaceAll("").equals(displayName)) {
                total += st.getCount();
            }
        }
        return total;
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (!Config.get().autoGfsEnabled || player == null
                || (Config.get().autoGfsInDungeonsOnly && !ScoreboardUtil.inDungeon())) {
            return;
        }
        globalTicks++;
        if (sequencing) {
            if (globalTicks >= nextSendTick && !sendQueue.isEmpty()) {
                GfsRequest req = sendQueue.removeFirst();
                sendGfs(req.item(), req.amount());
                nextSendTick = globalTicks + 20;
                if (sendQueue.isEmpty()) {
                    sequencing = false;
                    nextScanTick = globalTicks + 30;
                }
            }
            return;
        }
        if (globalTicks < nextScanTick) {
            return;
        }
        nextScanTick = globalTicks + 30;
        List<GfsRequest> needs = new ArrayList<>();
        for (GfsItem t : TARGETS) {
            if (t.enabled().getAsBoolean()) {
                int have = countExact(player, t.name());
                int need = t.stackSize() - Math.min(have, t.stackSize());
                if (need > 0) {
                    needs.add(new GfsRequest(t.name(), need));
                }
            }
        }
        if (needs.isEmpty()) {
            return;
        }
        if (needs.size() >= 2) {
            sendQueue.clear();
            sendQueue.addAll(needs);
            GfsRequest first = sendQueue.removeFirst();
            sendGfs(first.item(), first.amount());
            sequencing = true;
            nextSendTick = globalTicks + 20;
        } else {
            sendGfs(needs.get(0).item(), needs.get(0).amount());
        }
    }

    private static boolean onGameMessage(Component message, boolean overlay) {
        if (!Config.get().autoGfsEnabled) {
            return true;
        }
        long now = System.currentTimeMillis();
        pendingGfs.removeIf(p -> p.expiresAt() < now);
        String raw = message.getString();
        if (raw.startsWith("Command Failed: This command is on cooldown!")) {
            return false;
        }
        for (PendingGfs p : pendingGfs) {
            if (raw.equals("Moved " + p.amount() + " " + p.item() + " from your Sacks to your inventory.")) {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null) {
                    player.sendSystemMessage(Component.literal(
                            "§7[§bCleanSky§7] §aGrabbed §e" + p.amount() + " " + p.item() + " §afrom your sacks!"));
                }
                pendingGfs.remove(p);
                return false;
            }
        }
        return true;
    }
}
