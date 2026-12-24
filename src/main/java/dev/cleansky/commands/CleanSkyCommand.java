package dev.cleansky.commands;

import dev.cleansky.features.skyblockpack.SkyblockPack;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.BazaarAutoSell;
import dev.cleansky.features.BlockHighlight;
import dev.cleansky.features.slayers.SlayerCounter;
import dev.cleansky.features.slayers.SlayerFocus;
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

    private static LiteralArgumentBuilder<FabricClientCommandSource> hollows(String action) {
        return ClientCommands.literal(action).then(ClientCommands.argument("place", StringArgumentType.greedyString()).executes(ctx -> run(() ->
                dev.cleansky.features.mining.CrystalHollowsMap.command(action, StringArgumentType.getString(ctx, "place")))));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> root(String name) {
        return ClientCommands.literal(name)
                .executes(ctx -> run(CleanSkyCommand::help))
                .then(ClientCommands.literal("help").executes(ctx -> run(CleanSkyCommand::help)))
                .then(ClientCommands.literal("gui").executes(ctx -> run(GuiOpener::request)))
                .then(ClientCommands.literal("huds").executes(ctx -> run(GuiOpener::requestHudEditor)))
                .then(ClientCommands.literal("ping").executes(ctx -> run(CleanSkyCommand::ping)))
                .then(ClientCommands.literal("flips").executes(ctx -> run(dev.cleansky.features.prices.FlipScreen::request)))
                .then(ClientCommands.literal("storage").executes(ctx -> run(dev.cleansky.features.inventory.StorageSearch::summary)))
                .then(ClientCommands.literal("find").then(ClientCommands.argument("item", StringArgumentType.greedyString())
                        .executes(ctx -> run(() -> dev.cleansky.features.inventory.StorageSearch.find(StringArgumentType.getString(ctx, "item"))))))
                .then(ClientCommands.literal("nearby").executes(ctx -> run(dev.cleansky.features.TiaHider::listNearby)))
                .then(ClientCommands.literal("drops")
                        .then(ClientCommands.literal("reset").executes(ctx -> run(dev.cleansky.features.DropTracker::reset))))
                .then(ClientCommands.literal("pv")
                        .executes(ctx -> run(() -> dev.cleansky.features.pv.ProfileViewer.open(null)))
                        .then(playerArg().executes(ctx -> run(() -> dev.cleansky.features.pv.ProfileViewer.open(
                                StringArgumentType.getString(ctx, "player"))))))
                .then(ClientCommands.literal("wp").executes(ctx -> run(() -> dev.cleansky.features.Waypoints.command("list", "")))
                        .then(ClientCommands.literal("add").then(ClientCommands.argument("name", StringArgumentType.greedyString()).executes(ctx -> run(() -> dev.cleansky.features.Waypoints.command("add", StringArgumentType.getString(ctx, "name"))))))
                        .then(ClientCommands.literal("remove").then(ClientCommands.argument("name", StringArgumentType.greedyString()).executes(ctx -> run(() -> dev.cleansky.features.Waypoints.command("remove", StringArgumentType.getString(ctx, "name"))))))
                        .then(ClientCommands.literal("list").executes(ctx -> run(() -> dev.cleansky.features.Waypoints.command("list", ""))))
                        .then(ClientCommands.literal("clear").executes(ctx -> run(() -> dev.cleansky.features.Waypoints.command("clear", "")))))
                .then(ClientCommands.literal("alarm").executes(ctx -> run(() -> dev.cleansky.features.chat.ChatAlarms.list()))
                        .then(ClientCommands.literal("add").then(ClientCommands.argument("text", StringArgumentType.greedyString()).executes(ctx -> run(() -> dev.cleansky.features.chat.ChatAlarms.add(StringArgumentType.getString(ctx, "text"))))))
                        .then(ClientCommands.literal("list").executes(ctx -> run(() -> dev.cleansky.features.chat.ChatAlarms.list())))
                        .then(ClientCommands.literal("remove").then(ClientCommands.argument("number", IntegerArgumentType.integer(1, 999)).executes(ctx -> run(() -> dev.cleansky.features.chat.ChatAlarms.remove(IntegerArgumentType.getInteger(ctx, "number")))))))
                .then(ClientCommands.literal("route")
                        .then(ClientCommands.literal("add").executes(ctx -> run(() -> dev.cleansky.features.dungeons.Routes.add("")))
                                .then(ClientCommands.argument("text", StringArgumentType.greedyString()).executes(ctx -> run(() -> dev.cleansky.features.dungeons.Routes.add(StringArgumentType.getString(ctx, "text"))))))
                        .then(ClientCommands.literal("undo").executes(ctx -> run(() -> dev.cleansky.features.dungeons.Routes.edit(false))))
                        .then(ClientCommands.literal("clear").executes(ctx -> run(() -> dev.cleansky.features.dungeons.Routes.edit(true)))))
                .then(ClientCommands.literal("souls").executes(ctx -> run(() -> dev.cleansky.features.collect.Collectibles.command("")))
                        .then(ClientCommands.literal("island").executes(ctx -> run(() -> dev.cleansky.features.collect.Collectibles.command("island"))))
                        .then(ClientCommands.literal("reset").executes(ctx -> run(() -> dev.cleansky.features.collect.Collectibles.command("reset")))))
                .then(ClientCommands.literal("cata").executes(ctx -> run(() -> dev.cleansky.features.dungeons.RunReview.cata(0)))
                        .then(ClientCommands.argument("level", IntegerArgumentType.integer(1, 200)).executes(ctx -> run(() -> dev.cleansky.features.dungeons.RunReview.cata(IntegerArgumentType.getInteger(ctx, "level"))))))
                .then(ClientCommands.literal("plan").executes(ctx -> run(() -> dev.cleansky.features.prices.Planner.open()))
                        .then(ClientCommands.argument("item", StringArgumentType.greedyString()).executes(ctx -> run(() -> dev.cleansky.features.prices.Planner.command(StringArgumentType.getString(ctx, "item"))))))
                .then(ClientCommands.literal("session").then(ClientCommands.literal("reset").executes(ctx -> run(() -> dev.cleansky.features.prices.SessionTracker.reset()))))
                .then(ClientCommands.literal("creatures").then(ClientCommands.literal("reset").executes(ctx -> run(() -> dev.cleansky.features.fishing.CreatureTracker.reset()))))
                .then(ClientCommands.literal("daily").executes(ctx -> run(dev.cleansky.features.tracker.DailyList::open)))
                .then(ClientCommands.literal("achievements").executes(ctx -> run(dev.cleansky.features.tracker.Achievements::open)))
                .then(ClientCommands.literal("forge").executes(ctx -> run(dev.cleansky.features.prices.MoneyLists::openForge)))
                .then(ClientCommands.literal("minions").executes(ctx -> run(dev.cleansky.features.prices.MoneyLists::openMinions)))
                .then(ClientCommands.literal("accessories").executes(ctx -> run(dev.cleansky.features.prices.MoneyLists::openAccessories)))
                .then(ClientCommands.literal("bestiary").executes(ctx -> run(dev.cleansky.features.collect.CollectionLists::openBestiary)))
                .then(ClientCommands.literal("trophy").executes(ctx -> run(dev.cleansky.features.collect.CollectionLists::openTrophy)))
                .then(ClientCommands.literal("rabbits").executes(ctx -> run(dev.cleansky.features.collect.CollectionLists::openRabbits)))
                .then(ClientCommands.literal("diana")
                        .then(ClientCommands.literal("reset").executes(ctx -> run(dev.cleansky.features.diana.BurrowHelper::reset)))
                        .then(ClientCommands.literal("warps").executes(ctx -> run(dev.cleansky.features.diana.BurrowHelper::resetWarps))))
                .then(ClientCommands.literal("ch")
                        .then(ClientCommands.literal("clear").executes(ctx -> run(() -> dev.cleansky.features.mining.CrystalHollowsMap.command("clear", ""))))
                        .then(hollows("add")).then(hollows("remove")))
                .then(ClientCommands.literal("spin").executes(ctx -> run(dev.cleansky.features.ModelSpin::toggle)))
                .then(ClientCommands.literal("emote").then(ClientCommands.argument("name", StringArgumentType.word())
                        .executes(ctx -> run(() -> dev.cleansky.features.camo.Emotes.command(StringArgumentType.getString(ctx, "name"))))))
                .then(ClientCommands.literal("profile").then(ClientCommands.argument("name", StringArgumentType.word())
                        .executes(ctx -> run(() -> dev.cleansky.features.Profiles.command(StringArgumentType.getString(ctx, "name"))))))
                .then(ClientCommands.literal("team").executes(ctx -> run(dev.cleansky.features.dungeons.TeamSummary::again)))
                .then(ClientCommands.literal("runs").executes(ctx -> run(dev.cleansky.gui.RunStatsScreen::request)))
                .then(ClientCommands.literal("skin").executes(ctx -> run(dev.cleansky.gui.SkinScreen::request)))
                .then(ClientCommands.literal("walk")
                        .executes(ctx -> run(() -> Chat.info("\u00a77/cs walk <x> <y> <z> | npc <name> | stop")))
                        .then(ClientCommands.literal("stop").executes(ctx -> run(dev.cleansky.features.AutoWalk::stop)))
                        .then(ClientCommands.literal("npc").then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                .suggests(CleanSkyCommand::npcSuggestions)
                                .executes(ctx -> run(() -> dev.cleansky.features.AutoWalk.toNpc(StringArgumentType.getString(ctx, "name"))))))
                        .then(ClientCommands.argument("x", IntegerArgumentType.integer()).then(ClientCommands.argument("y", IntegerArgumentType.integer())
                                .then(ClientCommands.argument("z", IntegerArgumentType.integer()).executes(ctx -> run(() -> {
                                    int x = IntegerArgumentType.getInteger(ctx, "x");
                                    int y = IntegerArgumentType.getInteger(ctx, "y");
                                    int z = IntegerArgumentType.getInteger(ctx, "z");
                                    dev.cleansky.features.AutoWalk.start(x + 0.5, y, z + 0.5, x + " " + y + " " + z);
                                }))))))
                .then(ClientCommands.literal("npc")
                        .then(ClientCommands.literal("clear").executes(ctx -> run(dev.cleansky.features.NpcWaypoints::clear)))
                        .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                .suggests(CleanSkyCommand::npcSuggestions)
                                .executes(ctx -> run(() -> dev.cleansky.features.NpcWaypoints.find(StringArgumentType.getString(ctx, "name"))))))
                .then(ClientCommands.literal("rescue")
                        .then(ClientCommands.literal("off").executes(ctx -> run(dev.cleansky.features.crimson.CrimsonQuests::rescueOff)))
                        .then(ClientCommands.argument("faction", StringArgumentType.word())
                                .suggests((c, b) -> { b.suggest("barb"); b.suggest("mage"); return b.buildFuture(); })
                                .then(ClientCommands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> { for (String t : new String[] {"S1", "S2", "A", "B", "C", "D"}) b.suggest(t); return b.buildFuture(); })
                                        .executes(ctx -> run(() -> dev.cleansky.features.crimson.CrimsonQuests.rescue(
                                                StringArgumentType.getString(ctx, "faction"), StringArgumentType.getString(ctx, "tier")))))))
                .then(ClientCommands.literal("lock")
                        .executes(ctx -> run(dev.cleansky.features.inventory.ContainerOverlays::listLocks))
                        .then(ClientCommands.argument("slot", IntegerArgumentType.integer(1, 9))
                                .executes(ctx -> run(() -> dev.cleansky.features.inventory.ContainerOverlays
                                        .toggleLock(IntegerArgumentType.getInteger(ctx, "slot"))))))
                .then(ClientCommands.literal("alias")
                        .executes(ctx -> run(dev.cleansky.features.CommandAliases::list))
                        .then(ClientCommands.literal("list").executes(ctx -> run(dev.cleansky.features.CommandAliases::list)))
                        .then(ClientCommands.literal("add")
                                .then(ClientCommands.argument("alias", StringArgumentType.word())
                                        .then(ClientCommands.argument("command", StringArgumentType.greedyString())
                                                .executes(ctx -> run(() -> dev.cleansky.features.CommandAliases.add(
                                                        StringArgumentType.getString(ctx, "alias"),
                                                        StringArgumentType.getString(ctx, "command")))))))
                        .then(ClientCommands.literal("remove")
                                .then(ClientCommands.argument("alias", StringArgumentType.word())
                                        .executes(ctx -> run(() -> dev.cleansky.features.CommandAliases.remove(
                                                StringArgumentType.getString(ctx, "alias")))))))
                .then(dojoCommand())
                .then(ClientCommands.literal("practice")
                        .then(ClientCommands.literal("simonsays").executes(ctx -> run(dev.cleansky.features.dungeons.PracticeArena::startSimonSays)))
                        .then(ClientCommands.literal("icefill").executes(ctx -> run(dev.cleansky.features.dungeons.PracticeArena::startIceFill)))
                        .then(ClientCommands.literal("lights").executes(ctx -> run(() -> dev.cleansky.features.dungeons.PracticeDevices.start(dev.cleansky.features.dungeons.PracticeDevices.Kind.LIGHTS))))
                        .then(ClientCommands.literal("arrows").executes(ctx -> run(() -> dev.cleansky.features.dungeons.PracticeDevices.start(dev.cleansky.features.dungeons.PracticeDevices.Kind.ARROWS))))
                        .then(ClientCommands.literal("blaze").executes(ctx -> run(() -> dev.cleansky.features.dungeons.PracticeDevices.start(dev.cleansky.features.dungeons.PracticeDevices.Kind.BLAZE))))
                        .then(ClientCommands.literal("stop").executes(ctx -> run(dev.cleansky.features.dojo.DojoTestArena::stop))))
                .then(ClientCommands.literal("swiftness")
                        .executes(ctx -> run(() -> dev.cleansky.features.dojo.SwiftnessTestArena.start(3, 4, false)))
                        .then(ClientCommands.literal("stop").executes(ctx -> run(dev.cleansky.features.dojo.SwiftnessTestArena::stop)))
                        .then(ClientCommands.argument("maxGap", IntegerArgumentType.integer(0, 3))
                                .executes(ctx -> run(() -> dev.cleansky.features.dojo.SwiftnessTestArena.start(
                                        IntegerArgumentType.getInteger(ctx, "maxGap"), 4, false)))
                                .then(ClientCommands.argument("seconds", IntegerArgumentType.integer(1, 9))
                                        .executes(ctx -> run(() -> dev.cleansky.features.dojo.SwiftnessTestArena.start(
                                                IntegerArgumentType.getInteger(ctx, "maxGap"),
                                                IntegerArgumentType.getInteger(ctx, "seconds"), false)))
                                        .then(ClientCommands.literal("heights").executes(ctx -> run(() -> dev.cleansky.features.dojo.SwiftnessTestArena.start(
                                                IntegerArgumentType.getInteger(ctx, "maxGap"),
                                                IntegerArgumentType.getInteger(ctx, "seconds"), true)))))))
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
                    if (dev.cleansky.Settings.uiOnly()) {
                        Chat.info("\u00a7c\"UI Features Only\" is on (/cs gui > Settings).");
                        return;
                    }
                    cfg.petKeybinds = !cfg.petKeybinds;
                    Config.save();
                    status("Pet keybinds", cfg.petKeybinds);
                })))
                .then(ClientCommands.literal("wardrobe").executes(ctx -> run(() -> {
                    Config cfg = Config.get();
                    if (dev.cleansky.Settings.uiOnly()) {
                        Chat.info("\u00a7c\"UI Features Only\" is on (/cs gui > Settings).");
                        return;
                    }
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
                .then(slayer())
                .then(ClientCommands.literal("carry")
                        .executes(ctx -> run(dev.cleansky.features.slayers.SlayerCarries::list))
                        .then(ClientCommands.literal("list").executes(ctx -> run(dev.cleansky.features.slayers.SlayerCarries::list)))
                        .then(ClientCommands.literal("clear").executes(ctx -> run(dev.cleansky.features.slayers.SlayerCarries::clear)))
                        .then(ClientCommands.literal("add").then(playerArg()
                                .then(ClientCommands.argument("n", IntegerArgumentType.integer(1))
                                        .executes(ctx -> run(() -> dev.cleansky.features.slayers.SlayerCarries.add(
                                                StringArgumentType.getString(ctx, "player"), IntegerArgumentType.getInteger(ctx, "n")))))))
                        .then(ClientCommands.literal("remove").then(playerArg()
                                .executes(ctx -> run(() -> dev.cleansky.features.slayers.SlayerCarries.remove(
                                        StringArgumentType.getString(ctx, "player")))))))
                .then(ClientCommands.literal("model")
                        .executes(ctx -> run(dev.cleansky.features.PlayerModelScale::list))
                        .then(ClientCommands.literal("list").executes(ctx -> run(dev.cleansky.features.PlayerModelScale::list)))
                        .then(playerArg()
                                .then(ClientCommands.literal("reset").executes(ctx -> run(() -> dev.cleansky.features.PlayerModelScale.reset(
                                        StringArgumentType.getString(ctx, "player")))))
                                .then(ClientCommands.argument("height", IntegerArgumentType.integer(10, 300))
                                        .then(ClientCommands.argument("width", IntegerArgumentType.integer(10, 300))
                                                .then(ClientCommands.argument("length", IntegerArgumentType.integer(10, 300))
                                                        .executes(ctx -> run(() -> dev.cleansky.features.PlayerModelScale.set(
                                                                StringArgumentType.getString(ctx, "player"),
                                                                IntegerArgumentType.getInteger(ctx, "height"),
                                                                IntegerArgumentType.getInteger(ctx, "width"),
                                                                IntegerArgumentType.getInteger(ctx, "length")))))))))
                .then(ClientCommands.literal("show")
                        .then(ClientCommands.literal("off").executes(ctx -> run(SlayerFocus::showOff)))
                        .then(ClientCommands.literal("boss")
                                .executes(ctx -> run(SlayerFocus::showOff))
                                .then(playerArg()
                                        .executes(ctx -> run(() -> SlayerFocus.showBoss(StringArgumentType.getString(ctx, "player")))))))
                .then(ClientCommands.literal("highlight")
                        .executes(ctx -> run(BlockHighlight::toggleLookedAt))
                        .then(ClientCommands.literal("list").executes(ctx -> run(BlockHighlight::list)))
                        .then(ClientCommands.literal("clear").executes(ctx -> run(BlockHighlight::clear)))
                        .then(ClientCommands.literal("pos1").executes(ctx -> run(BlockHighlight::pos1)))
                        .then(ClientCommands.literal("pos2").executes(ctx -> run(BlockHighlight::pos2)))
                        .then(ClientCommands.literal("color").then(ClientCommands.argument("hex", StringArgumentType.word())
                                .executes(ctx -> run(() -> BlockHighlight.color(StringArgumentType.getString(ctx, "hex"))))))
                        .then(ClientCommands.literal("label")
                                .executes(ctx -> run(() -> BlockHighlight.label("")))
                                .then(ClientCommands.argument("text", StringArgumentType.greedyString())
                                        .executes(ctx -> run(() -> BlockHighlight.label(StringArgumentType.getString(ctx, "text"))))))
                        .then(ClientCommands.literal("area")
                                .then(ClientCommands.argument("x1", IntegerArgumentType.integer()).then(ClientCommands.argument("y1", IntegerArgumentType.integer())
                                        .then(ClientCommands.argument("z1", IntegerArgumentType.integer()).then(ClientCommands.argument("x2", IntegerArgumentType.integer())
                                                .then(ClientCommands.argument("y2", IntegerArgumentType.integer()).then(ClientCommands.argument("z2", IntegerArgumentType.integer())
                                                        .executes(ctx -> run(() -> BlockHighlight.area(
                                                                new net.minecraft.core.BlockPos(IntegerArgumentType.getInteger(ctx, "x1"),
                                                                        IntegerArgumentType.getInteger(ctx, "y1"), IntegerArgumentType.getInteger(ctx, "z1")),
                                                                new net.minecraft.core.BlockPos(IntegerArgumentType.getInteger(ctx, "x2"),
                                                                        IntegerArgumentType.getInteger(ctx, "y2"), IntegerArgumentType.getInteger(ctx, "z2"))))))))))))
                        .then(ClientCommands.argument("x", IntegerArgumentType.integer())
                                .then(ClientCommands.argument("y", IntegerArgumentType.integer())
                                        .then(ClientCommands.argument("z", IntegerArgumentType.integer())
                                                .executes(ctx -> run(() -> BlockHighlight.toggle(new net.minecraft.core.BlockPos(
                                                        IntegerArgumentType.getInteger(ctx, "x"),
                                                        IntegerArgumentType.getInteger(ctx, "y"),
                                                        IntegerArgumentType.getInteger(ctx, "z")))))))))
                .then(ClientCommands.literal("pack")
                        .executes(ctx -> run(() -> Chat.info("\u00a77Usage: /cs pack vanilla|hypixel (sets the held item)")))
                        .then(ClientCommands.literal("vanilla").executes(ctx -> SkyblockPack.held(true)))
                        .then(ClientCommands.literal("hypixel").executes(ctx -> SkyblockPack.held(false))))
                .then(bazaar());
    }

    /** Same argument ranges and defaults as the reference mod's RotateCommand. */
    /** A "player" word argument with tab-list name suggestions. */
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<FabricClientCommandSource, String> playerArg() {
        return ClientCommands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(onlineNames(), builder));
    }

    /** Player names from the tab list, for /cs show boss suggestions. */
    private static java.util.List<String> onlineNames() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return java.util.List.of();
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            String n = info.getProfile().name();
            if (n.matches("[A-Za-z0-9_]{3,16}")) {
                names.add(n);
            }
        }
        return names;
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> slayer() {
        return ClientCommands.literal("slayer")
                .executes(ctx -> run(SlayerCounter::status))
                .then(ClientCommands.literal("reset").executes(ctx -> run(SlayerCounter::reset)))
                .then(ClientCommands.literal("session")
                        .executes(ctx -> run(dev.cleansky.features.slayers.SlayerStats::print))
                        .then(ClientCommands.literal("reset").executes(ctx -> run(dev.cleansky.features.slayers.SlayerStats::reset))))
                .then(ClientCommands.literal("bosses").then(ClientCommands.argument("n", IntegerArgumentType.integer(1))
                        .executes(ctx -> run(() -> SlayerCounter.startBosses(IntegerArgumentType.getInteger(ctx, "n"))))))
                .then(ClientCommands.literal("xpgained").then(ClientCommands.argument("xp", LongArgumentType.longArg(1))
                        .executes(ctx -> run(() -> SlayerCounter.startXp(LongArgumentType.getLong(ctx, "xp"))))))
                .then(ClientCommands.literal("xpontop").then(ClientCommands.argument("target", LongArgumentType.longArg(1))
                        .then(ClientCommands.argument("current", LongArgumentType.longArg(0))
                                .executes(ctx -> run(() -> SlayerCounter.startXpOnTop(LongArgumentType.getLong(ctx, "target"),
                                        LongArgumentType.getLong(ctx, "current")))))));
    }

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
                        + "\u00a77/cs bz buy|sell <amount> <item> \u00a78| \u00a77/cs bz <search>")))
                .then(ClientCommands.literal("sellall")
                        .executes(ctx -> run(() -> BazaarAutoSell.start(false)))
                        .then(ClientCommands.literal("sacks")
                                .executes(ctx -> run(() -> BazaarAutoSell.start(true)))))
                .then(ClientCommands.literal("buy").then(tradeArgs(false)).then(tradeNameFirst(false)))
                .then(ClientCommands.literal("sell").then(tradeArgs(true)).then(tradeNameFirst(true)))
                .then(ClientCommands.argument("search", StringArgumentType.greedyString()).suggests(CleanSkyCommand::itemSuggestions)
                        .executes(ctx -> run(() -> dev.cleansky.features.BazaarQuickTrade.listMatches(
                                StringArgumentType.getString(ctx, "search")))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<FabricClientCommandSource, Integer> tradeArgs(
            boolean sell) {
        return ClientCommands.argument("amount", IntegerArgumentType.integer(1))
                .then(ClientCommands.argument("item", StringArgumentType.greedyString()).suggests(CleanSkyCommand::itemSuggestions)
                        .executes(ctx -> {
                            int amount = IntegerArgumentType.getInteger(ctx, "amount");
                            String item = StringArgumentType.getString(ctx, "item");
                            BazaarQuickTrade.start(sell, amount, item);
                            return 1;
                        }));
    }

    /** /cs bz buy|sell <item> <amount> (amount last, as the chat [Buy]/[Sell] buttons prefill it). */
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<FabricClientCommandSource, String> tradeNameFirst(boolean sell) {
        return ClientCommands.argument("itemAndAmount", StringArgumentType.greedyString()).suggests(CleanSkyCommand::itemSuggestions)
                .executes(ctx -> {
                    String text = StringArgumentType.getString(ctx, "itemAndAmount").trim();
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.+?)\\s+(\\d+)$").matcher(text);
                    if (!m.matches()) {
                        Chat.info("\u00a7cAdd the amount: \u00a7f/cs bz " + (sell ? "sell " : "buy ") + text + " <amount>");
                        return 1;
                    }
                    dev.cleansky.features.BazaarQuickTrade.start(sell, Integer.parseInt(m.group(2)), m.group(1));
                    return 1;
                });
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> itemSuggestions(
            com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
            com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        String rem = b.getRemainingLowerCase();
        int n = 0;
        for (String name : dev.cleansky.features.inventory.ItemList.itemNames()) {
            if (name.toLowerCase().startsWith(rem) && n++ < 50) {
                b.suggest(name);
            }
        }
        return b.buildFuture();
    }

    private static int run(Runnable action) {
        action.run();
        return 1;
    }

    private static void status(String feature, boolean enabled) {
        Chat.info("\u00a77" + feature + ": " + (enabled ? "\u00a7aON" : "\u00a7cOFF"));
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> npcSuggestions(
            com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        String rem = b.getRemainingLowerCase();
        for (String n : dev.cleansky.features.NpcWaypoints.names()) {
            if (n.toLowerCase().startsWith(rem)) {
                b.suggest(n);
            }
        }
        return b.buildFuture();
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> dojoCommand() {
        var out = ClientCommands.literal("dojo")
                .then(ClientCommands.literal("stop").executes(ctx -> run(dev.cleansky.features.dojo.DojoTestArena::stop)))
                .then(ClientCommands.literal("swiftness").executes(ctx -> run(() -> dev.cleansky.features.dojo.SwiftnessTestArena.start(3, 4, false))))
                .then(ClientCommands.literal("control")
                        .executes(ctx -> run(() -> dev.cleansky.features.dojo.DojoTestArena.start(dev.cleansky.features.dojo.AutoDojo.Challenge.CONTROL, 100)))
                        .then(ClientCommands.argument("delayMs", IntegerArgumentType.integer(0, 1000))
                                .executes(ctx -> run(() -> dev.cleansky.features.dojo.DojoTestArena.start(dev.cleansky.features.dojo.AutoDojo.Challenge.CONTROL,
                                        IntegerArgumentType.getInteger(ctx, "delayMs"))))));
        for (var test : java.util.List.of(dev.cleansky.features.dojo.AutoDojo.Challenge.FORCE, dev.cleansky.features.dojo.AutoDojo.Challenge.MASTERY,
                dev.cleansky.features.dojo.AutoDojo.Challenge.DISCIPLINE)) {
            out.then(ClientCommands.literal(test.keyphrase().toLowerCase(java.util.Locale.ROOT))
                    .executes(ctx -> run(() -> dev.cleansky.features.dojo.DojoTestArena.start(test, 1)))
                    .then(ClientCommands.argument("level", IntegerArgumentType.integer(1, 3))
                            .executes(ctx -> run(() -> dev.cleansky.features.dojo.DojoTestArena.start(test, IntegerArgumentType.getInteger(ctx, "level"))))));
        }
        return out;
    }

    private static void help() {
        Chat.info("\u00a77Commands: \u00a7a/cs gui\u00a77, \u00a7a/cs huds\u00a77, \u00a7a/cs ping\u00a77, \u00a7a/cs drops reset\u00a77, \u00a7a/cs find <item>\u00a77, \u00a7a/cs storage\u00a77, \u00a7a/cs flips\u00a77, \u00a7a/cs walk <x y z|npc name|stop>\u00a77, \u00a7a/cs skin\u00a77, \u00a7a/cs spin\u00a77, \u00a7a/cs pv [player]\u00a77 (also /pv), \u00a7a/cs npc <name|clear>\u00a77, \u00a7a/cs rescue <barb|mage> <tier|off>\u00a77, \u00a7a/cs lock <1-9>\u00a77, \u00a7a/cs alias [add <alias> <command> | remove <alias> | list]\u00a77, \u00a7a/cs autosell\u00a77, \u00a7a/cs terminalsim\u00a77, \u00a7a/cs swiftness [maxGap] [seconds] [heights] | stop\u00a77, \u00a7a/cs dojo <force|mastery|discipline|control|swiftness|stop>\u00a77, \u00a7a/cs practice <simonsays|icefill|lights|arrows|blaze|stop>\u00a77 (singleplayer only), \u00a7a/cs fullbright\u00a77, \u00a7a/cs pets\u00a77, "
                + "\u00a7a/cs wardrobe\u00a77, \u00a7a/cs delay <ticks>\u00a77, \u00a7a/cs bz ...\u00a77, "
                + "\u00a7a/cs jerryopener\u00a77, \u00a7a/cs rotate <yaw> <pitch> [step] [deadzone]\u00a77, \u00a7a/cs pack vanilla|hypixel\u00a77, "
                + "\u00a7a/cs highlight [x y z | list | clear | pos1 | pos2 | area | color <#hex> | label <text>]\u00a77, "
                + "\u00a7a/cs slayer [bosses <n> | xpgained <n> | xpontop <target> <current> | reset]\u00a77, "
                + "\u00a7a/cs show boss <player>\u00a77, \u00a7a/cs show off\u00a77, \u00a7a/cs slayer session [reset]\u00a77, "
                + "\u00a7a/cs carry [add <player> <n> | remove <player> | list | clear]\u00a77, "
                + "\u00a7a/cs model [<player> <height> <width> <length> | <player> reset | list]");
        Chat.info("\u00a77Lists: \u00a7a/cs daily\u00a77, \u00a7a/cs plan [amount] <item>\u00a77, \u00a7a/cs forge\u00a77, \u00a7a/cs flips\u00a77, \u00a7a/cs minions\u00a77, "
                + "\u00a7a/cs accessories\u00a77, \u00a7a/cs bestiary\u00a77, \u00a7a/cs trophy\u00a77, \u00a7a/cs rabbits\u00a77, \u00a7a/cs achievements\u00a77, \u00a7a/cs runs\u00a77, \u00a7a/cs cata [level]");
        Chat.info("\u00a77Places and alarms: \u00a7a/cs wp add|remove|list|clear\u00a77, \u00a7a/cs route add|undo|clear\u00a77, \u00a7a/cs souls island|reset\u00a77, "
                + "\u00a7a/cs ch add|remove|clear\u00a77, \u00a7a/cs alarm add <text> | <banner>\u00a77, \u00a7a/cs alarm list|remove");
        Chat.info("\u00a77Wardrobe keys: Options > Controls > CleanSky");
    }

    private static void ping() {
        int ms = dev.cleansky.util.Ping.ms();
        if (ms < 0) {
            Chat.info("\u00a77Measuring... run \u00a7a/cs ping\u00a77 again in 2 seconds.");
            return;
        }
        Chat.info("\u00a7aPing: \u00a77" + ms + "ms");
    }
}
