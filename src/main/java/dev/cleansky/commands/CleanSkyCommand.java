package dev.cleansky.commands;

import dev.cleansky.features.skyblockpack.SkyblockPack;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.BazaarAutoSell;
import dev.cleansky.features.BazaarQuickTrade;
import dev.cleansky.features.RotateCommand;
import dev.cleansky.features.jerry.JerryBoxOpener;
import dev.cleansky.gui.GuiOpener;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

/** /cs (alias /cleansky): help | gui | ping | fullbright | pets | wardrobe | delay <ticks> | bz ... */
public final class CleanSkyCommand {
    private CleanSkyCommand() {}

    public static void init() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(root("cs"));
            dispatcher.register(root("cleansky"));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> root(String name) {
        return ClientCommands.literal(name)
                .executes(ctx -> run(CleanSkyCommand::help))
                .then(ClientCommands.literal("help").executes(ctx -> run(CleanSkyCommand::help)))
                .then(ClientCommands.literal("gui").executes(ctx -> run(GuiOpener::request)))
                .then(ClientCommands.literal("ping").executes(ctx -> run(CleanSkyCommand::ping)))
                .then(ClientCommands.literal("terminalsim").executes(ctx -> run(dev.cleansky.features.dungeons.terminals.TerminalSimulatorScreen::request)))
                .then(ClientCommands.literal("autosell").executes(ctx -> run(dev.cleansky.features.dungeons.autosell.DungeonAutoSell::startFromCommand)))
                .then(ClientCommands.literal("fullbright").executes(ctx -> run(() -> {
                    Config cfg = Config.get();
                    cfg.fullbright = !cfg.fullbright;
                    Config.save();
                    status("Fullbright", cfg.fullbright);
                })))
                .then(ClientCommands.literal("pets").executes(ctx -> run(() -> {
                    Config cfg = Config.get();
                    cfg.petKeybinds = !cfg.petKeybinds;
                    Config.save();
                    status("Pet keybinds", cfg.petKeybinds);
                })))
                .then(ClientCommands.literal("wardrobe").executes(ctx -> run(() -> {
                    Config cfg = Config.get();
                    cfg.wardrobeKeybinds = !cfg.wardrobeKeybinds;
                    Config.save();
                    status("Wardrobe keybinds", cfg.wardrobeKeybinds);
                })))
                .then(ClientCommands.literal("delay")
                        .then(ClientCommands.argument("ticks", IntegerArgumentType.integer(0, 40))
                                .executes(ctx -> {
                                    int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                                    Config.get().wardrobeClickDelayTicks = ticks;
                                    Config.save();
                                    Chat.info("\u00a77Wardrobe click delay: \u00a7a" + ticks + " ticks");
                                    return 1;
                                })))
                .then(ClientCommands.literal("jerryopener").executes(ctx -> run(() -> {
                    if (!Config.get().jerryBoxOpenerEnabled) {
                        Chat.info("\u00a7cJerry Box Opener is disabled in the settings!");
                    } else {
                        JerryBoxOpener.toggle();
                    }
                })))
                .then(rotate())
                .then(ClientCommands.literal("pack")
                        .executes(ctx -> run(() -> Chat.info("\u00a77Usage: /cs pack vanilla|hypixel (sets the held item)")))
                        .then(ClientCommands.literal("vanilla").executes(ctx -> SkyblockPack.held(true)))
                        .then(ClientCommands.literal("hypixel").executes(ctx -> SkyblockPack.held(false))))
                .then(bazaar());
    }

    /** Same argument ranges and defaults as the reference mod's RotateCommand. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> rotate() {
        return ClientCommands.literal("rotate")
                .then(ClientCommands.argument("yaw", FloatArgumentType.floatArg(-180.0F, 180.0F))
                        .then(ClientCommands.argument("pitch", FloatArgumentType.floatArg(-90.0F, 90.0F))
                                .executes(ctx -> RotateCommand.execute(FloatArgumentType.getFloat(ctx, "yaw"),
                                        FloatArgumentType.getFloat(ctx, "pitch"), 5.0F, 0.15F))
                                .then(ClientCommands.argument("maxStep", FloatArgumentType.floatArg(0.5F, 45.0F))
                                        .executes(ctx -> RotateCommand.execute(FloatArgumentType.getFloat(ctx, "yaw"),
                                                FloatArgumentType.getFloat(ctx, "pitch"),
                                                FloatArgumentType.getFloat(ctx, "maxStep"), 0.15F))
                                        .then(ClientCommands.argument("deadzone", FloatArgumentType.floatArg(0.01F, 5.0F))
                                                .executes(ctx -> RotateCommand.execute(FloatArgumentType.getFloat(ctx, "yaw"),
                                                        FloatArgumentType.getFloat(ctx, "pitch"),
                                                        FloatArgumentType.getFloat(ctx, "maxStep"),
                                                        FloatArgumentType.getFloat(ctx, "deadzone")))))));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> bazaar() {
        return ClientCommands.literal("bz")
                .executes(ctx -> run(() -> Chat.info("\u00a77/cs bz sellall [sacks] \u00a78| "
                        + "\u00a77/cs bz buy|sell <amount> <item>")))
                .then(ClientCommands.literal("sellall")
                        .executes(ctx -> run(() -> BazaarAutoSell.start(false)))
                        .then(ClientCommands.literal("sacks")
                                .executes(ctx -> run(() -> BazaarAutoSell.start(true)))))
                .then(ClientCommands.literal("buy").then(tradeArgs(false)))
                .then(ClientCommands.literal("sell").then(tradeArgs(true)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<FabricClientCommandSource, Integer> tradeArgs(
            boolean sell) {
        return ClientCommands.argument("amount", IntegerArgumentType.integer(1))
                .then(ClientCommands.argument("item", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            int amount = IntegerArgumentType.getInteger(ctx, "amount");
                            String item = StringArgumentType.getString(ctx, "item");
                            BazaarQuickTrade.start(sell, amount, item);
                            return 1;
                        }));
    }

    private static int run(Runnable action) {
        action.run();
        return 1;
    }

    private static void status(String feature, boolean enabled) {
        Chat.info("\u00a77" + feature + ": " + (enabled ? "\u00a7aON" : "\u00a7cOFF"));
    }

    private static void help() {
        Chat.info("\u00a77Commands: \u00a7a/cs gui\u00a77, \u00a7a/cs ping\u00a77, \u00a7a/cs autosell\u00a77, \u00a7a/cs terminalsim\u00a77, \u00a7a/cs fullbright\u00a77, \u00a7a/cs pets\u00a77, "
                + "\u00a7a/cs wardrobe\u00a77, \u00a7a/cs delay <ticks>\u00a77, \u00a7a/cs bz ...\u00a77, "
                + "\u00a7a/cs jerryopener\u00a77, \u00a7a/cs rotate <yaw> <pitch> [step] [deadzone]\u00a77, \u00a7a/cs pack vanilla|hypixel");
        Chat.info("\u00a77Wardrobe keys: Options > Controls > CleanSky");
    }

    private static void ping() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (mc.player == null || connection == null) {
            return;
        }
        PlayerInfo info = connection.getPlayerInfo(mc.player.getUUID());
        if (info == null) {
            Chat.info("\u00a7cNo ping data available yet.");
            return;
        }
        Chat.info("\u00a7aPing: \u00a77" + info.getLatency() + "ms");
    }
}
