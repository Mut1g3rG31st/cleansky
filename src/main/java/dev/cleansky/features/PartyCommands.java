package dev.cleansky.features;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Party commands (user request, <b>not in the original</b>; the usual short forms known from SkyHanni):
 * /pw = /party warp, /pd = /party disband, /pko = /party kickoffline, /pl = /party list,
 * /pk &lt;name&gt; = kick, /pt &lt;name&gt; = transfer, /pp &lt;name&gt; = promote, /pa &lt;name&gt; = accept,
 * /pi &lt;name&gt; = invite. Only run when you type them; names are suggested from the tab list.
 */
public final class PartyCommands {
    private PartyCommands() {}

    private static final SuggestionProvider<FabricClientCommandSource> NAMES = (ctx, builder) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                String n = info.getProfile().name();
                if (info.getProfile().id().version() == 4 && n.toLowerCase().startsWith(builder.getRemainingLowerCase())) {
                    builder.suggest(n);
                }
            }
        }
        return builder.buildFuture();
    };

    public static void init() {
        ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> {
            String[][] simple = {{"pw", "party warp"}, {"pd", "party disband"}, {"pko", "party kickoffline"}, {"pl", "party list"}};
            for (String[] s : simple) {
                d.register(ClientCommands.literal(s[0]).executes(c -> send(s[1])));
            }
            String[][] named = {{"pk", "party kick"}, {"pt", "party transfer"}, {"pp", "party promote"},
                    {"pa", "party accept"}, {"pi", "party invite"}};
            for (String[] s : named) {
                d.register(ClientCommands.literal(s[0])
                        .then(ClientCommands.argument("player", StringArgumentType.word()).suggests(NAMES)
                                .executes(c -> send(s[1] + " " + StringArgumentType.getString(c, "player")))));
            }
        });
    }

    private static int send(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().partyCommands) {
            Chat.info("\u00a7cParty commands are off \u00a77(/cs gui > General).");
            return 1;
        }
        if (mc.getConnection() != null) {
            mc.getConnection().sendCommand(command);
        }
        return 1;
    }
}
