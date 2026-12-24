package dev.cleansky.features.dojo;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Singleplayer practice arenas for Force, Mastery, Discipline and Control (user request, not in the original):
 * {@code /cs dojo <test>}. Same idea and limits as {@link SwiftnessTestArena}: only the player's own integrated
 * server, only air is replaced, everything is removed again at the end.
 *
 * <p>The player's own items are never touched: test items go into free hotbar slots and carry a mark, test mobs carry a
 * tag, so leftovers of a crash are removed the next time they load.
 *
 * <p>Simplified (honestly): what the macros look for (helmets, names, wool, blocks on the skeleton's head, score lines)
 * is what the original reads. Spawn rates, mob movement, knockback, points and distances for the skeleton's
 * blocks are made up, Hypixel's are unknown. Mobs can't hurt the player here.
 *
 * <p>All arena state belongs to the server thread; the client is only reached through {@code mc.execute}.
 */
public final class DojoTestArena {
    private static final String MARK = "cleansky_dojo";
    private static final int START_DELAY = 40;
    private static final int FORCE_RADIUS = 8;
    private static final int WALLED_RADIUS = 11;
    private static final int MASTERY_RED_TICKS = 20;
    private static final int CONTROL_CHECK_TICKS = 10;
    private static final int CONTROL_TIME_BANK = 30;
    private static final Item[] HELMETS = {Items.LEATHER_HELMET, Items.IRON_HELMET, Items.GOLDEN_HELMET, Items.DIAMOND_HELMET};

    private static Run run;
    /** Mobs of a crashed test that were just loaded. Removed next tick, not while they are being loaded. */
    private static final ConcurrentLinkedQueue<Entity> leftovers = new ConcurrentLinkedQueue<>();
    /** Mobs of the arena that is running. */
    private static final Set<UUID> alive = ConcurrentHashMap.newKeySet();

    private DojoTestArena() {}

    /** A Mastery target. */
    private static final class Wool {
        int age;
    }

    /** What the server knows about a mob. */
    private static final class Foe {
        final Mob mob;
        final int value;
        boolean hit;

        Foe(Mob mob, int value) {
            this.mob = mob;
            this.value = value;
        }
    }

    private record Look(Vec3 eye, Vec3 direction) {}

    private static final class Run {
        AutoDojo.Challenge test;
        int level;
        ServerLevel world;
        UUID player;
        BlockPos center;
        Vec3 oldPos;
        float oldYaw;
        float oldPitch;
        GameType oldMode;
        int oldSlot;
        final Random random = new Random();
        final List<BlockPos> blocks = new ArrayList<>();
        final Map<Integer, Foe> foes = new HashMap<>();
        final Map<BlockPos, Wool> wool = new HashMap<>();
        final ArrayDeque<Look> looks = new ArrayDeque<>();
        final Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        int age;
        int nextSpawn = START_DELAY;
        int points;
        // Control
        WitherSkeleton skeleton;
        Vec3 goal;
        double jumpSpeed;
        double height;
        int time = CONTROL_TIME_BANK;

        void count(String what) {
            counts.merge(what, 1, Integer::sum);
        }
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(DojoTestArena::tick);
        ServerPlayerEvents.LEAVE.register(player -> {
            if (run != null && run.player.equals(player.getUUID())) {
                end(null);
            }
        });
        ServerPlayerEvents.JOIN.register(DojoTestArena::removeTestItems);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            end(null);
            leftovers.clear();
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(MARK) && !alive.contains(entity.getUUID())) {
                leftovers.add(entity);
            }
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> allowDamage(entity, source.getEntity()));
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                player instanceof ServerPlayer p ? onAttack(p, entity) : InteractionResult.PASS);
    }

    /** Client thread. @param level 1-3, how fast it gets; for Control the simulated delay in ms */
    public static void start(AutoDojo.Challenge test, int level) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            Chat.warn("\u00a77The Dojo test arenas only work in your own singleplayer world.");
            return;
        }
        Config cfg = Config.get();
        boolean on = switch (test) {
            case FORCE -> cfg.fullyAutomaticForce;
            case MASTERY -> cfg.fullyAutomaticMastery;
            case DISCIPLINE -> cfg.fullyAutomaticDiscipline;
            case CONTROL -> cfg.fullyAutomaticControl;
            default -> false;
        };
        if (!on || Settings.uiOnly()) {
            Chat.warn("\u00a77The macro is off, so you play yourself. Turn on \u00a7fFully automatic " + test.keyphrase()
                    + "\u00a77 (and turn off UI Features Only) to watch it.");
        }
        UUID id = mc.player.getUUID();
        server.execute(() -> begin(server, id, test, level));
    }

    /** Client thread: ends whichever arena is running. */
    public static void stop() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) {
            Chat.warn("\u00a77No Dojo test arena is running.");
            return;
        }
        server.execute(() -> {
            if (!SwiftnessTestArena.endAll()) {
                say("\u00a77No test arena is running.");
            }
        });
    }

    private static void say(String message) {
        SwiftnessTestArena.say(message);
    }

    // ---------------------------------------------------------------- start and end

    private static void begin(MinecraftServer server, UUID id, AutoDojo.Challenge test, int level) {
        SwiftnessTestArena.endAll();
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            return;
        }
        ServerLevel world = player.level();
        if (test != AutoDojo.Challenge.MASTERY && world.getDifficulty() == Difficulty.PEACEFUL) {
            say("\u00a7cThis test needs mobs. Set the difficulty to Easy or higher.");
            return;
        }
        List<ItemStack> items = testItems(world, test);
        String problem = hotbarProblem(player, test, items);
        if (problem != null) {
            say("\u00a7c" + problem);
            return;
        }
        BlockPos center = SwiftnessTestArena.findSpace(world, player.blockPosition(), 14);
        if (center == null) {
            say("\u00a7cNo free air above you for the arena. Try somewhere more open or lower.");
            return;
        }
        Run r = new Run();
        r.test = test;
        r.level = level;
        r.world = world;
        r.player = id;
        r.center = center;
        r.oldPos = player.position();
        r.oldYaw = player.getYRot();
        r.oldPitch = player.getXRot();
        r.oldMode = player.gameMode();
        r.oldSlot = player.getInventory().getSelectedSlot();
        run = r;
        build(r);
        player.setGameMode(GameType.ADVENTURE);
        SwiftnessTestArena.toStart(world, center, player);
        int slot = giveItems(player, items);
        if (test == AutoDojo.Challenge.CONTROL) {
            spawnSkeleton(r);
        }
        Minecraft.getInstance().execute(() -> {
            select(slot);
            AutoDojo.startSimulation(test);
            AutoDojo.setSimulatedPing(test == AutoDojo.Challenge.CONTROL ? level : 0);
        });
        showScore(r, null, null);
        say("\u00a7a" + test.keyphrase() + " test started\u00a77 (" + (test == AutoDojo.Challenge.CONTROL
                ? "simulated delay \u00a7f" + level + " ms" : "level \u00a7f" + level) + "\u00a77). End it with \u00a7a/cs dojo stop\u00a77.");
    }

    /** Client thread. */
    private static void select(int slot) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.getInventory().setSelectedSlot(slot);
        }
    }

    private static List<ItemStack> testItems(ServerLevel world, AutoDojo.Challenge test) {
        List<ItemStack> out = new ArrayList<>();
        switch (test) {
            case FORCE -> {
                ItemStack stick = testItem(Items.STICK);
                enchant(world, stick, Enchantments.KNOCKBACK, 2); // plain vanilla knockback barely beats a zombie walking at you
                out.add(stick);
            }
            case MASTERY -> {
                ItemStack bow = testItem(Items.BOW);
                enchant(world, bow, Enchantments.INFINITY, 1);
                out.add(bow);
                out.add(testItem(Items.ARROW));
            }
            case DISCIPLINE -> {
                for (Item helmet : HELMETS) {
                    out.add(testItem(Discipline.requiredSwordForHelmet(helmet)));
                }
            }
            default -> out.add(testItem(Items.WOODEN_SWORD));
        }
        return out;
    }

    private static void enchant(ServerLevel world, ItemStack stack, ResourceKey<Enchantment> which, int level) {
        stack.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(which), level);
    }

    private static ItemStack testItem(Item item) {
        ItemStack stack = new ItemStack(item);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(MARK, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        return stack;
    }

    private static boolean isTestItem(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(MARK);
    }

    /** Null if the test items fit without touching or using up the player's own items. */
    private static String hotbarProblem(ServerPlayer player, AutoDojo.Challenge test, List<ItemStack> items) {
        int free = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack own = player.getInventory().getItem(i);
            if (own.isEmpty()) {
                free++;
            } else if (items.stream().anyMatch(s -> s.getItem() == own.getItem())) {
                return "Take your own " + own.getHoverName().getString() + " out of the hotbar first, the macro would use it.";
            }
        }
        if (test == AutoDojo.Challenge.MASTERY && !player.getOffhandItem().isEmpty()) {
            return "Empty your off hand first, so none of your own arrows are used.";
        }
        if (free < items.size()) {
            return "This test needs " + items.size() + " free hotbar slot" + (items.size() == 1 ? "" : "s") + ", you have " + free + ".";
        }
        return null;
    }

    private static int giveItems(ServerPlayer player, List<ItemStack> items) {
        int first = -1;
        int next = 0;
        for (int i = 0; i < 9 && next < items.size(); i++) {
            if (player.getInventory().getItem(i).isEmpty()) {
                player.getInventory().setItem(i, items.get(next++));
                first = first < 0 ? i : first;
            }
        }
        return Math.max(first, 0);
    }

    private static void removeTestItems(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (isTestItem(player.getInventory().getItem(i))) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        if (isTestItem(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    /** For the Blaze practice: null, or why it doesn't work. */
    public static String giveBow(ServerPlayer player) {
        List<ItemStack> items = testItems(player.level(), AutoDojo.Challenge.MASTERY);
        String problem = hotbarProblem(player, AutoDojo.Challenge.MASTERY, items);
        if (problem == null) {
            int slot = giveItems(player, items);
            Minecraft.getInstance().execute(() -> select(slot));
        }
        return problem;
    }

    public static void takeBow(ServerPlayer player, ServerLevel world) {
        AABB box = player.getBoundingBox().inflate(64);
        world.getEntitiesOfClass(ItemEntity.class, box, e -> isTestItem(e.getItem())).forEach(Entity::discard);
        world.getEntitiesOfClass(AbstractArrow.class, box, a -> a.getOwner() == player).forEach(Entity::discard);
        player.stopUsingItem();
        removeTestItems(player);
    }

    private static void build(Run r) {
        boolean walled = r.test == AutoDojo.Challenge.DISCIPLINE || r.test == AutoDojo.Challenge.CONTROL;
        int radius = walled ? WALLED_RADIUS : r.test == AutoDojo.Challenge.FORCE ? FORCE_RADIUS : 2;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                boolean middle = Math.max(Math.abs(dx), Math.abs(dz)) <= 2;
                place(r, r.center.offset(dx, 0, dz), middle ? Blocks.CHISELED_STONE_BRICKS : Blocks.STONE_BRICKS);
                if (walled && Math.max(Math.abs(dx), Math.abs(dz)) == radius) {
                    for (int dy = 1; dy <= 3; dy++) {
                        place(r, r.center.offset(dx, dy, dz), Blocks.BARRIER);
                    }
                } else if (dx % 5 == 0 && dz % 5 == 0) {
                    place(r, r.center.offset(dx, 5, dz), Blocks.LIGHT); // no natural spawns on the arena at night
                }
            }
        }
    }

    private static void place(Run r, BlockPos pos, Block block) {
        r.blocks.add(pos);
        SwiftnessTestArena.set(r.world, pos, block);
    }

    static boolean isRunning() {
        return run != null;
    }

    /** Server thread: removes the arena, puts the player back and prints the summary. */
    public static void end(String reason) {
        Run r = run;
        if (r == null) {
            return;
        }
        run = null;
        r.foes.values().forEach(f -> f.mob.discard());
        r.wool.keySet().forEach(pos -> SwiftnessTestArena.set(r.world, pos, Blocks.AIR));
        ServerPlayer player = r.world.getServer().getPlayerList().getPlayer(r.player);
        AABB box = new AABB(r.center).inflate(48);
        r.world.getEntitiesOfClass(ItemEntity.class, box, e -> isTestItem(e.getItem())).forEach(Entity::discard);
        for (BlockPos pos : r.blocks) {
            SwiftnessTestArena.set(r.world, pos, Blocks.AIR);
        }
        if (player != null) {
            r.world.getEntitiesOfClass(AbstractArrow.class, box, a -> a.getOwner() == player).forEach(Entity::discard);
            player.stopUsingItem();
            removeTestItems(player);
            SwiftnessTestArena.putBack(player, r.world, r.oldMode, r.oldPos, r.oldYaw, r.oldPitch);
        }
        Minecraft.getInstance().execute(() -> {
            AutoDojo.stopSimulation();
            select(r.oldSlot);
        });
        say("\u00a7a" + r.test.keyphrase() + " test ended\u00a77" + (reason == null ? "" : " (" + reason + ")") + ": \u00a7f" + r.points
                + "\u00a77 points in \u00a7f" + r.age / 20 + "s");
        r.counts.forEach((what, n) -> say("\u00a77" + what + ": \u00a7f" + n));
    }

    // ---------------------------------------------------------------- tick

    private static void tick(MinecraftServer server) {
        for (Entity e; (e = leftovers.poll()) != null; ) {
            e.discard();
        }
        Run r = run;
        if (r == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(r.player);
        if (player == null || player.level() != r.world || !player.isAlive()) {
            end(null);
            return;
        }
        r.age++;
        if (player.getFoodData().getFoodLevel() < 18) {
            player.getFoodData().setFoodLevel(20);
        }
        if (player.getY() < r.center.getY() - 4) {
            r.count("You fell");
            say("\u00a7cYou fell off");
            SwiftnessTestArena.toStart(r.world, r.center, player);
        }
        switch (r.test) {
            case FORCE -> force(r, player);
            case MASTERY -> mastery(r, player);
            case DISCIPLINE -> discipline(r, player);
            default -> control(r, player);
        }
    }

    private static boolean allowDamage(LivingEntity entity, Entity attacker) {
        Run r = run;
        if (r == null) {
            return true;
        }
        if (entity.getUUID().equals(r.player)) {
            return false;
        }
        if (!r.foes.containsKey(entity.getId())) {
            return true;
        }
        // real hits must go through, without them there is no knockback
        return r.test == AutoDojo.Challenge.FORCE && attacker != null && attacker.getUUID().equals(r.player);
    }

    private static InteractionResult onAttack(ServerPlayer player, Entity entity) {
        Run r = run;
        Foe foe = r == null || !player.getUUID().equals(r.player) ? null : r.foes.get(entity.getId());
        if (foe == null || entity.isRemoved()) {
            return InteractionResult.PASS;
        }
        switch (r.test) {
            case FORCE -> {
                foe.hit = true;
                r.count(foe.value > 0 ? "Hits on good zombies" : "Hits on bad zombies");
                return InteractionResult.PASS;
            }
            case DISCIPLINE -> {
                Item helmet = foe.mob.getItemBySlot(EquipmentSlot.HEAD).getItem();
                boolean right = player.getMainHandItem().getItem() == Discipline.requiredSwordForHelmet(helmet);
                r.count(right ? "Right sword" : "Wrong sword");
                r.points += right ? 10 : -10;
                if (right) {
                    remove(r, foe);
                }
                showScore(r, null, null);
            }
            case CONTROL -> {
                if (foe.mob instanceof Zombie) {
                    r.count("Zombies hit");
                    remove(r, foe);
                }
            }
            default -> { }
        }
        return InteractionResult.FAIL;
    }

    private static void remove(Run r, Foe foe) {
        r.foes.remove(foe.mob.getId());
        foe.mob.discard();
    }

    private static void showScore(Run r, Integer pointDelta, Integer timeDelta) {
        List<String> lines = new ArrayList<>();
        lines.add("Points: " + r.points + (pointDelta == null ? "" : String.format(Locale.ROOT, " (%+d)", pointDelta)));
        if (r.test == AutoDojo.Challenge.CONTROL) {
            lines.add("Time: " + r.time + "s" + (timeDelta == null ? "" : String.format(Locale.ROOT, " (%+ds)", timeDelta)));
        }
        Minecraft.getInstance().execute(() -> AutoDojo.setSimulatedLines(lines));
    }

    // ---------------------------------------------------------------- mobs

    private static void equip(Mob mob, Item head) {
        ItemStack stack = new ItemStack(head);
        if (stack.has(DataComponents.DAMAGE)) {
            stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE); // the sun wears helmets down
        }
        mob.setItemSlot(EquipmentSlot.HEAD, stack);
    }

    private static void add(Run r, Mob mob, Vec3 at, int value) {
        mob.snapTo(at.x, at.y, at.z, r.random.nextFloat() * 360, 0);
        mark(mob);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        mob.setSilent(true);
        r.foes.put(mob.getId(), new Foe(mob, value));
        r.world.addFreshEntity(mob);
    }

    /** An entity that is removed by itself if the game crashes and loads it again. */
    public static void mark(Entity entity) {
        entity.addTag(MARK);
        alive.add(entity.getUUID());
    }

    private static Zombie zombie(Run r, ServerPlayer player, Item head, String name, int value, double min, double max) {
        Zombie z = EntityTypes.ZOMBIE.create(r.world, EntitySpawnReason.COMMAND);
        if (z == null) {
            return null;
        }
        equip(z, head);
        if (name != null) {
            z.setCustomName(Component.literal(name));
            z.setCustomNameVisible(true);
        }
        var reinforcements = z.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
        if (reinforcements != null) {
            reinforcements.setBaseValue(0);
        }
        Vec3 at = null;
        for (int tries = 0; tries < 20; tries++) {
            double angle = r.random.nextDouble() * Math.PI * 2;
            double distance = min + r.random.nextDouble() * (max - min);
            at = floor(r).add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
            if (at.distanceTo(player.position()) > 3) {
                break;
            }
        }
        add(r, z, at, value);
        z.setTarget(player);
        return z;
    }

    private static Vec3 floor(Run r) {
        return new Vec3(r.center.getX() + 0.5, r.center.getY() + 1, r.center.getZ() + 0.5);
    }

    /** Mobs that are gone for other reasons, or fell although the arena has walls. */
    private static void dropLost(Run r) {
        for (Foe f : List.copyOf(r.foes.values())) {
            if (f.mob.isRemoved() || !f.mob.isAlive() || f.mob.getY() < r.center.getY() - 6) {
                remove(r, f);
            }
        }
    }

    // ---------------------------------------------------------------- Force

    private static void force(Run r, ServerPlayer player) {
        for (Foe f : List.copyOf(r.foes.values())) {
            f.mob.setHealth(f.mob.getMaxHealth()); // only falling removes them
            if (f.mob.getY() < r.center.getY() - 2) {
                if (f.hit) {
                    r.points += f.value;
                    r.count(f.value > 0 ? "Good zombies pushed off" : "Bad zombies pushed off");
                    showScore(r, f.value, null);
                } else {
                    r.count("Fell by themselves");
                }
                remove(r, f);
            }
        }
        dropLost(r);
        if (r.age < r.nextSpawn || r.foes.size() >= 3 + r.level * 2) {
            return;
        }
        r.nextSpawn = r.age + 40 / r.level;
        // always something to do: at least one good zombie
        boolean good = r.random.nextInt(3) > 0 || r.foes.values().stream().noneMatch(f -> f.value > 0);
        boolean diamond = r.random.nextInt(3) == 0;
        int value = !good ? -30 : diamond ? 30 : 10;
        Item head = !good ? Items.LEATHER_HELMET : diamond ? Items.DIAMOND_HELMET : Items.GOLDEN_HELMET;
        zombie(r, player, head, (good ? "\u00a7a+" : "\u00a7c") + value, value, 3, FORCE_RADIUS - 2);
    }

    // ---------------------------------------------------------------- Mastery

    private static void mastery(Run r, ServerPlayer player) {
        for (AbstractArrow arrow : r.world.getEntitiesOfClass(AbstractArrow.class, new AABB(r.center).inflate(32), a -> a.getOwner() == player)) {
            BlockPos hit = null;
            for (BlockPos pos : r.wool.keySet()) {
                if (new AABB(pos).inflate(0.1).contains(arrow.position())) {
                    hit = pos;
                }
            }
            if (hit != null) {
                int left = masteryYellow() - r.wool.remove(hit).age;
                SwiftnessTestArena.set(r.world, hit, Blocks.AIR);
                arrow.discard();
                r.count(left > 0 ? "Hit while yellow" : "Hit too late (red)");
                int points = left > 0 ? 10 : 1;
                r.points += points;
                showScore(r, points, null);
                say(left > 0 ? "\u00a7aHit\u00a77, " + left * 50 + " ms before red" : "\u00a7eHit\u00a77, " + -left * 50 + " ms after it turned red");
            } else if (arrow.tickCount > 40) {
                arrow.discard();
                r.count("Arrows that hit nothing");
            }
        }
        for (BlockPos pos : List.copyOf(r.wool.keySet())) {
            Wool w = r.wool.get(pos);
            w.age++;
            if (w.age == masteryYellow()) {
                SwiftnessTestArena.set(r.world, pos, Blocks.WOOL.red());
            } else if (w.age >= masteryYellow() + MASTERY_RED_TICKS) {
                r.wool.remove(pos);
                SwiftnessTestArena.set(r.world, pos, Blocks.AIR);
                r.count("Targets missed");
                say("\u00a7cTarget missed");
            }
        }
        if (r.age < r.nextSpawn) {
            return;
        }
        r.nextSpawn = r.age + 80 - r.level * 15; // level 3: every 1.75 s, a full draw alone takes 1 s
        for (int tries = 0; tries < 30; tries++) {
            double angle = r.random.nextDouble() * Math.PI * 2;
            double distance = 8 + r.random.nextDouble() * 4;
            BlockPos pos = r.center.offset((int) Math.round(Math.cos(angle) * distance), 1 + r.random.nextInt(4),
                    (int) Math.round(Math.sin(angle) * distance));
            if (r.world.getBlockState(pos).isAir() && r.wool.keySet().stream().allMatch(p -> p.distSqr(pos) > 9)) {
                r.wool.put(pos, new Wool());
                SwiftnessTestArena.set(r.world, pos, Blocks.WOOL.yellow());
                return;
            }
        }
    }

    /** The original expects red 3 s after yellow. */
    private static int masteryYellow() {
        return 60;
    }

    // ---------------------------------------------------------------- Discipline

    private static void discipline(Run r, ServerPlayer player) {
        dropLost(r);
        if (r.age >= r.nextSpawn && r.foes.size() < 2 + r.level * 2) {
            r.nextSpawn = r.age + 40 / r.level;
            zombie(r, player, HELMETS[r.random.nextInt(HELMETS.length)], null, 10, 4, WALLED_RADIUS - 2);
        }
    }

    // ---------------------------------------------------------------- Control

    private static void spawnSkeleton(Run r) {
        WitherSkeleton s = EntityTypes.WITHER_SKELETON.create(r.world, EntitySpawnReason.COMMAND);
        if (s == null) {
            return;
        }
        s.setNoAi(true);
        s.setNoGravity(true);
        equip(s, Items.COAL_BLOCK);
        add(r, s, floor(r).add(8, 0, 0), 0);
        r.skeleton = s;
    }

    private static void control(Run r, ServerPlayer player) {
        if (r.skeleton == null || r.skeleton.isRemoved()) {
            end("the skeleton is gone");
            return;
        }
        dropLost(r);
        moveSkeleton(r);
        // what the server sees of the player's view is late by the simulated delay
        r.looks.addLast(new Look(player.getEyePosition(), player.getLookAngle()));
        while (r.looks.size() > r.level / 50 + 1) {
            r.looks.removeFirst();
        }
        if (r.age < START_DELAY) {
            return;
        }
        if (r.age % CONTROL_CHECK_TICKS == 0) {
            judgeAim(r);
            if (run != r) {
                return;
            }
        }
        if (r.age >= r.nextSpawn + 100 && r.foes.size() < 3) {
            r.nextSpawn = r.age;
            zombie(r, player, Items.LEATHER_HELMET, null, 0, 5, 8);
        }
    }

    private static void judgeAim(Run r) {
        Look look = r.looks.peekFirst();
        Vec3 to = r.skeleton.getEyePosition().subtract(look.eye());
        double along = to.dot(look.direction());
        double miss = along <= 0 ? 99 : Math.sqrt(Math.max(0, to.lengthSqr() - along * along));
        Item block = miss < 0.6 ? Items.DIAMOND_BLOCK : miss < 1.2 ? Items.GOLD_BLOCK : miss < 2 ? Items.IRON_BLOCK : Items.COAL_BLOCK;
        int points = miss < 0.6 ? 10 : miss < 1.2 ? 6 : miss < 2 ? 3 : 0;
        r.count(miss < 0.6 ? "Aim diamond (under 0.6 blocks off)" : miss < 1.2 ? "Aim gold (under 1.2)"
                : miss < 2 ? "Aim iron (under 2)" : "Aim missed");
        equip(r.skeleton, block);
        int before = r.time;
        r.points += points;
        r.time = Math.min(CONTROL_TIME_BANK, r.time + (miss < 1.2 ? 1 : miss < 2 ? 0 : -1));
        showScore(r, points, r.time - before);
        if (r.time <= 0) {
            end("time bank empty");
        }
    }

    /** Runs from point to point around the middle and jumps now and then; faster from 500 and 700 points, like the macro expects. */
    private static void moveSkeleton(Run r) {
        Vec3 middle = floor(r);
        Vec3 pos = r.skeleton.position();
        double speed = r.points >= 700 ? 0.32 : r.points >= 500 ? 0.27 : 0.22;
        Vec3 flat = new Vec3(pos.x, middle.y, pos.z);
        if (r.goal == null || flat.distanceTo(r.goal) < speed) {
            double now = Math.atan2(flat.z - middle.z, flat.x - middle.x);
            double angle = now + (r.random.nextBoolean() ? 1 : -1) * (0.4 + r.random.nextDouble());
            double distance = 6 + r.random.nextDouble() * 3;
            r.goal = middle.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
        }
        Vec3 step = r.goal.subtract(flat).normalize().scale(speed);
        if (r.height <= 0 && r.random.nextInt(50) == 0) {
            r.jumpSpeed = 0.42;
        }
        r.height = Math.max(0, r.height + r.jumpSpeed);
        r.jumpSpeed = r.height > 0 ? (r.jumpSpeed - 0.08) * 0.98 : 0;
        float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(-step.x, step.z)));
        r.skeleton.snapTo(flat.x + step.x, middle.y + r.height, flat.z + step.z, yaw, 0);
        r.skeleton.setYHeadRot(yaw);
    }
}
