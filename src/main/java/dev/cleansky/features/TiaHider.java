package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hide Tia and the healer fairy (user request, <b>not in the original</b>), only on your screen; the crosshair goes
 * through them ({@code mixin/EntityRendererMixin}, {@code mixin/LocalPlayerPickMixin}):
 * <ul>
 *   <li>The golden fairy that follows the Healer in dungeons: an invisible armor stand holding a head, recognised by the
 *       head's skin (value from the SkyHanni-REPO, see THIRD_PARTY_DATA.md).</li>
 *   <li>Tia the Fairy in the Hub: by her name tag, her skin or her place.</li>
 * </ul>
 * What belongs to an NPC (armor stands, displays, NPC bodies) within 1.5 blocks of Tia goes with her. Real players and mobs
 * are never hidden. SkyBlock only. {@code /cs nearby} lists such entities around you if something is left over.
 */
public final class TiaHider {
    public static final String NAME = "Tia the Fairy";
    private static final String FAIRY_SKIN = "2eedcffc6a11a3834a28849cc316af7a2752a376d536cf84039cf79108b167ae";
    private static final String TIA_SKIN = "73f072940a942b953a3f9d1391ff342b7d19076f7a1a3e944040d6420c7d4980";
    private static final Vec3 TIA_HUB = new Vec3(119.5, 65, 147.5);
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD};
    private static Set<Integer> hidden = Set.of();

    private TiaHider() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(TiaHider::tick);
    }

    public static boolean shouldHide(Entity entity) {
        return !hidden.isEmpty() && hidden.contains(entity.getId());
    }

    private static void tick(Minecraft mc) {
        if (!Config.get().hideTia || mc.level == null || !ScoreboardUtil.inSkyblock() && !ScoreboardUtil.inDungeon()) {
            hidden = Set.of();
            return;
        }
        Set<Integer> out = new HashSet<>();
        List<Vec3> tia = new ArrayList<>();
        if (Island.is("Hub")) {
            tia.add(TIA_HUB);
        }
        List<Entity> parts = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!npcPart(e)) {
                continue;
            }
            parts.add(e);
            String name = name(e);
            if (name.contains(NAME) || skin(e).contains(TIA_SKIN)) {
                tia.add(e.position());
            } else if (e instanceof ArmorStand stand && (holdsFairy(stand) || name.endsWith("Healer Fairy"))) {
                out.add(e.getId());
            }
        }
        for (Vec3 t : tia) {
            for (Entity e : parts) {
                double dx = e.getX() - t.x;
                double dz = e.getZ() - t.z;
                if (dx * dx + dz * dz < 1.5 * 1.5 && Math.abs(e.getY() - t.y) < 4) {
                    out.add(e.getId());
                }
            }
        }
        hidden = out;
    }

    private static boolean holdsFairy(ArmorStand stand) {
        for (EquipmentSlot slot : SLOTS) {
            if (skin(stand.getItemBySlot(slot)).contains(FAIRY_SKIN)) {
                return true;
            }
        }
        return false;
    }

    /** Skin address of a head item, "" if it's none or the game hasn't loaded it yet. */
    private static String skin(ItemStack stack) {
        ResolvableProfile profile = stack.isEmpty() ? null : stack.get(DataComponents.PROFILE);
        return profile == null ? "" : url(Minecraft.getInstance().playerSkinRenderCache().getOrDefault(profile).playerSkin());
    }

    private static String skin(Entity e) {
        return e instanceof AbstractClientPlayer p ? url(p.getSkin())
                : e instanceof Mannequin m ? url(Minecraft.getInstance().playerSkinRenderCache().getOrDefault(m.getProfile()).playerSkin()) : "";
    }

    private static String url(PlayerSkin skin) {
        return skin.body() instanceof ClientAsset.DownloadedTexture t ? t.url() : "";
    }

    private static String name(Entity e) {
        return (e instanceof Display.TextDisplay d && d.getText() != null ? d.getText() : e.getName()).getString().replaceAll("\u00a7.", "").trim();
    }

    /** Hypixel's NPCs are players with a non-random UUID, their texts armor stands or displays. */
    private static boolean npcPart(Entity e) {
        return e instanceof ArmorStand || e instanceof Display || e instanceof Interaction || e instanceof Mannequin
                || e instanceof Player p && p != Minecraft.getInstance().player && p.getUUID().version() != 4;
    }

    /** /cs nearby: NPC parts within 6 blocks with name, items and skin (local chat only). */
    public static void listNearby() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        int n = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!npcPart(e) || e.distanceTo(mc.player) > 6 || ++n > 25) {
                continue;
            }
            StringBuilder b = new StringBuilder("\u00a7f" + e.getType().toShortString() + " \u00a7e" + name(e) + " \u00a77" + shortSkin(skin(e)));
            if (e instanceof ArmorStand stand) {
                for (EquipmentSlot slot : SLOTS) {
                    ItemStack st = stand.getItemBySlot(slot);
                    if (!st.isEmpty()) {
                        b.append(" ").append(slot.getName()).append("=").append(st.getHoverName().getString()).append(" ").append(shortSkin(skin(st)));
                    }
                }
            }
            Chat.info(b + (shouldHide(e) ? " \u00a7a(hidden)" : ""));
        }
        Chat.info("\u00a77" + n + " NPC parts within 6 blocks.");
    }

    private static String shortSkin(String url) {
        String id = url.substring(url.lastIndexOf('/') + 1);
        return id.substring(0, Math.min(16, id.length()));
    }
}
