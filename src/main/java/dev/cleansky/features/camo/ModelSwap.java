package dev.cleansky.features.camo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.cleansky.Config;
import dev.cleansky.features.CustomSkin;
import dev.cleansky.util.DungeonState;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Model swap (user request, <b>not in the original</b>): draws dungeon teammates, other players, chosen mobs or your pet with a file
 * from the skin folder, only on your screen. Files are picked in {@link dev.cleansky.gui.SkinScreen} ("For: ..."). Mobs are found by their name or the
 * name tag above them, F7 withers also by who spoke last in the boss chat; your pet by the "[Lv..] You's Pet" tag and the head next to it.
 * Invisible mobs stay invisible. Changes only the renderer's copies.
 */
public final class ModelSwap {
    public enum Target { YOU, PARTY, PLAYERS, MOBS, PET }

    /** What to draw instead, remembered in the render state. */
    private record Swap(String file, boolean pet) {}

    private static final RenderStateDataKey<Swap> KEY = RenderStateDataKey.create(() -> "cleansky model swap");
    private static final Pattern BOSS = Pattern.compile("^\\[BOSS] (.+?): ");
    private static Set<Integer> mobs = Set.of();
    private static int pet = Integer.MIN_VALUE;
    private static String boss = "";
    private static Object world;
    private static int ticks;

    private ModelSwap() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Matcher m = BOSS.matcher(message.getString().replaceAll("\u00a7.", ""));
            if (!overlay && m.find()) {
                boss = m.group(1).toLowerCase(Locale.ROOT);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                boss = "";
                mobs = Set.of();
                pet = Integer.MIN_VALUE;
            }
            if (++ticks % 5 == 0 && mc.level != null && mc.player != null && Config.get().modelSwap) {
                scan(mc);
            }
        });
    }

    public static String file(Target t) {
        Config c = Config.get();
        return switch (t) {
            case YOU -> c.customSkin;
            case PARTY -> c.swapParty;
            case PLAYERS -> c.swapPlayers;
            case MOBS -> c.swapMobs;
            case PET -> c.swapPet;
        };
    }

    public static void choose(Target t, String file) {
        Config c = Config.get();
        switch (t) {
            case YOU -> c.customSkin = file;
            case PARTY -> c.swapParty = file;
            case PLAYERS -> c.swapPlayers = file;
            case MOBS -> c.swapMobs = file;
            case PET -> c.swapPet = file;
        }
        if (t != Target.YOU && !file.isEmpty()) {
            c.modelSwap = true;
        }
        Config.save();
    }

    private static void scan(Minecraft mc) {
        Config c = Config.get();
        List<String> names = new ArrayList<>();
        for (String n : c.swapMobNames.toLowerCase(Locale.ROOT).split(",")) {
            if (!n.isBlank()) {
                names.add(n.trim());
            }
        }
        boolean wantMobs = !c.swapMobs.isEmpty() && !names.isEmpty();
        Set<Integer> found = new HashSet<>();
        List<LivingEntity> living = new ArrayList<>();
        List<ArmorStand> stands = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand s) {
                stands.add(s);
            } else if (e instanceof LivingEntity l && e != mc.player && !realPlayer(e)) {
                living.add(l);
                if (wantMobs && (matches(e.getName().getString(), names) || e instanceof WitherBoss && names.stream().anyMatch(boss::contains))) {
                    found.add(e.getId());
                }
            }
        }
        pet = Integer.MIN_VALUE;
        String mine = mc.player.getGameProfile().name() + "'s ";
        for (ArmorStand s : stands) {
            if (s.getCustomName() == null) {
                continue;
            }
            String name = s.getCustomName().getString().replaceAll("\u00a7.", "");
            if (wantMobs && matches(name, names)) {
                nearest(s, living, 4.5).ifPresent(e -> found.add(e.getId()));
            }
            if (!c.swapPet.isEmpty() && name.contains("[Lv") && name.contains(mine)) {
                nearest(s, stands.stream().filter(x -> !x.getItemBySlot(EquipmentSlot.HEAD).isEmpty()).toList(), 2.5)
                        .ifPresent(e -> pet = e.getId());
            }
        }
        mobs = found;
    }

    private static boolean matches(String name, List<String> names) {
        String n = name.toLowerCase(Locale.ROOT);
        return names.stream().anyMatch(n::contains);
    }

    private static java.util.Optional<? extends LivingEntity> nearest(Entity to, List<? extends LivingEntity> from, double max) {
        return from.stream().filter(e -> e.distanceToSqr(to) <= max * max)
                .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(to)));
    }

    /** Hypixel's NPCs have UUIDs of version 2, like in PlayerHider. */
    private static boolean realPlayer(Entity e) {
        return e instanceof Player && e.getUUID().version() == 4;
    }

    private static String fileFor(Entity e) {
        Config c = Config.get();
        if (!c.modelSwap || e == Minecraft.getInstance().player) {
            return "";
        }
        if (realPlayer(e)) {
            boolean party = DungeonState.partyNames().contains(e.getName().getString().toLowerCase(Locale.ROOT));
            return party && !c.swapParty.isEmpty() ? c.swapParty : c.swapPlayers;
        }
        return e.getId() == pet ? c.swapPet : mobs.contains(e.getId()) ? c.swapMobs : "";
    }

    /** The PNG skin another player gets, or "". */
    public static String skinFor(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().modelSwap || mc.level == null) {
            return "";
        }
        Player p = mc.level.getPlayerByUUID(id);
        String file = p == null ? "" : fileFor(p);
        return CustomSkin.isModel(file) ? "" : file;
    }

    /** While the game copies an entity for drawing. */
    public static void mark(LivingEntity e, LivingEntityRenderState state) {
        String file = fileFor(e);
        boolean isPet = e.getId() == pet;
        boolean use = CustomSkin.isModel(file) && (isPet || !state.isInvisible);
        state.setData(KEY, use ? new Swap(file, isPet) : null);
        if (use && state instanceof AvatarRenderState a) {
            // armor would be drawn over the model
            a.headEquipment = ItemStack.EMPTY;
            a.chestEquipment = ItemStack.EMPTY;
            a.legsEquipment = ItemStack.EMPTY;
            a.feetEquipment = ItemStack.EMPTY;
            a.headItem.clear();
            a.wornHeadType = null;
            a.showCape = false;
        }
    }

    /** The 3D model for this entity (yours included), or null: also while it is loading. */
    public static CustomSkin.Model modelOf(LivingEntityRenderState state) {
        Swap s = state.getData(KEY);
        if (s != null) {
            return CustomSkin.model(s.file, Config.get().swapDetail);
        }
        return state instanceof AvatarRenderState a ? CustomSkin.modelFor(a.id) : null;
    }

    /** Draws a mob or pet as the model; players go through the normal renderer. */
    public static void draw(CustomSkin.Model model, LivingEntityRenderState from, PoseStack pose, SubmitNodeCollector collector) {
        Swap swap = from.getData(KEY);
        AvatarRenderState s = new AvatarRenderState();
        s.id = Integer.MIN_VALUE;
        s.ageInTicks = from.ageInTicks;
        s.walkAnimationPos = from.walkAnimationPos;
        s.walkAnimationSpeed = from.walkAnimationSpeed;
        s.yRot = from.yRot;
        s.xRot = from.xRot;
        s.lightCoords = from.lightCoords;
        pose.pushPose();
        float size = Math.max(0.3F, Math.min(5, from.boundingBoxHeight / 1.8F));
        if (swap != null && swap.pet) {
            size = Config.get().swapPetSize / 100F;
            // the visible part of a pet is the head of an invisible armor stand
            pose.translate(0, from instanceof ArmorStandRenderState a && a.isSmall ? 0.71F : 1.42F, 0);
        }
        pose.mulPose(Axis.YP.rotationDegrees(180 - from.bodyRot));
        if (from.deathTime > 0) {
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1, from.deathTime / 14) * 90));
        }
        pose.scale(-size, -size, size);
        pose.translate(0, -1.501F, 0);
        collector.submitModel(model.player(), s, pose, RenderTypes.entityTranslucent(model.texture()), from.lightCoords,
                OverlayTexture.pack(0, from.hasRedOverlay ? 3 : 10), from.outlineColor, null);
        pose.popPose();
    }
}
