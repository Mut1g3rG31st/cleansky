package dev.cleansky.features.dungeons;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;

import java.util.function.BooleanSupplier;

/**
 * Fast Join (port of the reference mod's FastJoin): /f1../f7, /m1../m7 and /t1../t5 (also /F5, /f 5,
 * …) send "/joininstance &lt;ID&gt;", which opens Hypixel's join menu for that floor or Kuudra tier.
 * A 1:1 replacement for typing the command, so no UAYOR badge.
 * If the matching toggle is off (default, like the original) or "UI Features Only" is on, a chat line says so
 * instead of silently doing nothing (the original stays silent).
 */
public final class FastJoin {
    private static final String[] DUNGEON = {"CATACOMBS_FLOOR_ONE", "CATACOMBS_FLOOR_TWO", "CATACOMBS_FLOOR_THREE",
            "CATACOMBS_FLOOR_FOUR", "CATACOMBS_FLOOR_FIVE", "CATACOMBS_FLOOR_SIX", "CATACOMBS_FLOOR_SEVEN"};
    private static final String[] MASTER = {"MASTER_CATACOMBS_FLOOR_ONE", "MASTER_CATACOMBS_FLOOR_TWO",
            "MASTER_CATACOMBS_FLOOR_THREE", "MASTER_CATACOMBS_FLOOR_FOUR", "MASTER_CATACOMBS_FLOOR_FIVE",
            "MASTER_CATACOMBS_FLOOR_SIX", "MASTER_CATACOMBS_FLOOR_SEVEN"};
    private static final String[] KUUDRA = {"KUUDRA_NORMAL", "KUUDRA_HOT", "KUUDRA_BURNING", "KUUDRA_FIERY", "KUUDRA_INFERNAL"};

    private FastJoin() {}

    public static void init() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
            add(dispatcher, "f", DUNGEON, () -> Config.get().fastJoinDungeons);
            add(dispatcher, "m", MASTER, () -> Config.get().fastJoinMaster);
            add(dispatcher, "t", KUUDRA, () -> Config.get().fastJoinKuudra);
        });
    }

    private static void add(CommandDispatcher<FabricClientCommandSource> d, String prefix, String[] ids, BooleanSupplier enabled) {
        for (String p : new String[] {prefix, prefix.toUpperCase()}) {
            for (int i = 1; i <= ids.length; i++) {
                String id = ids[i - 1];
                d.register(ClientCommands.literal(p + i).executes(c -> {
                    if (enabled.getAsBoolean()) {
                        join(id);
                    } else {
                        off(prefix);
                    }
                    return 1;
                }));
            }
            d.register(ClientCommands.literal(p).then(ClientCommands.argument("number", IntegerArgumentType.integer(1, ids.length))
                    .executes(c -> {
                        if (!enabled.getAsBoolean()) {
                            off(prefix);
                            return 1;
                        }
                        join(ids[IntegerArgumentType.getInteger(c, "number") - 1]);
                        return 1;
                    })));
        }
    }

    private static void off(String prefix) {
        String which = switch (prefix) {
            case "f" -> "Enable Fast Join: Catacombs (/f)";
            case "m" -> "Enable Fast Join: Master Mode (/m)";
            default -> "Enable Fast Join: Kuudra (/t)";
        };
        dev.cleansky.Chat.info(dev.cleansky.Settings.uiOnly()
                ? "\u00a7cFast Join is locked: \"UI Features Only\" is on (/cs gui > Settings)."
                : "\u00a7cFast Join is off. \u00a77Turn on \u00a7f\"" + which + "\"\u00a77 in /cs gui > Dungeons.");
    }

    private static void join(String instanceId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            mc.getConnection().sendCommand("joininstance " + instanceId);
        }
    }
}
