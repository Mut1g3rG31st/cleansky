package dev.cleansky.features.kuudra;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Kuudra helper (user request, <b>not in the original</b>), only in Kuudra's Hollow:
 * <ul>
 *   <li>Kuudra HP: health of the big magma cube (Kuudra) in percent and absolute.</li>
 *   <li>Supplies: the supply crates (giants holding a chest) get a yellow box and a tracer to the nearest;
 *       empty supply piles ("BRING SUPPLY CHEST HERE") a green label.</li>
 *   <li>Splits moved to {@link dev.cleansky.features.RunSplits} (Odin's split lines, personal bests).</li>
 * </ul>
 * Purely visual. The entity types and Elle's lines are community knowledge, not checked on Hypixel yet.
 */
public final class KuudraHelper {
    private static final List<Giant> crates = new ArrayList<>();
    private static final List<Vec3> piles = new ArrayList<>();
    private static MagmaCube kuudra;
    private static int tick;

    private KuudraHelper() {}

    private static boolean inKuudra() {
        return Island.is("Kuudra's Hollow") || ScoreboardUtil.getSidebarLines().stream().anyMatch(l -> l.contains("Kuudra's Hollow"));
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || tick++ % 5 != 0) {
                return;
            }
            crates.clear();
            piles.clear();
            kuudra = null;
            if (!Config.get().kuudraHelper || !inKuudra()) {
                return;
            }
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Giant g) {
                    crates.add(g);
                } else if (e instanceof MagmaCube m && m.getSize() >= 20 && (kuudra == null || m.getSize() > kuudra.getSize())) {
                    kuudra = m;
                } else if (e instanceof ArmorStand a && a.getCustomName() != null
                        && a.getCustomName().getString().contains("SUPPLY CHEST HERE")) {
                    piles.add(a.position());
                }
            }
        });
        MovableHud.register("kuudra", "Kuudra", (gw, gh) -> new int[] {gw / 2 - 60, 30, 120, 60}, (ctx, delta) -> {
            if (!Config.get().kuudraHelper || !inKuudra()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() / 2 - 60;
            int y = 30;
            MagmaCube k = kuudra;
            if (k != null && k.isAlive()) {
                float pct = k.getMaxHealth() <= 0 ? 0 : k.getHealth() / k.getMaxHealth() * 100f;
                String hp = String.format("\u00a7cKuudra: \u00a7f%.1f%% \u00a78(%,.0f / %,.0f)", pct, k.getHealth(), k.getMaxHealth());
                ctx.text(font, hp, ctx.guiWidth() / 2 - font.width(hp) / 2, y, 0xFFFFFFFF);
                y += 11;
            }
        });
        WorldRender.register(frame -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().kuudraHelper || crates.isEmpty() || mc.player == null) {
                return;
            }
            Giant nearest = null;
            for (Giant g : crates) {
                if (!g.isAlive()) {
                    continue;
                }
                // the crate is the chest the giant holds, roughly in front of it at hand height
                AABB box = new AABB(g.getX() - 1, g.getY() + 7, g.getZ() - 1, g.getX() + 1, g.getY() + 9, g.getZ() + 1);
                Esp.box(frame, box, 1F, 0.9F, 0.2F, 0.25F, 1F, true, 0.04F, true);
                if (nearest == null || g.distanceToSqr(mc.player) < nearest.distanceToSqr(mc.player)) {
                    nearest = g;
                }
            }
            if (nearest != null) {
                Camera camera = frame.camera();
                Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
                Esp.tracer(frame, origin, nearest.position().add(0, 8, 0), camera.getFov(), mc.getWindow().getHeight(), 1F, 0.9F, 0.2F);
            }
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            if (Config.get().kuudraHelper) {
                for (Vec3 p : piles) {
                    out.add(WorldText.timer("\u00a7aSupply pile", p.x, p.y + 1, p.z, 1.3f, 0xFF55FF55));
                }
            }
            return out;
        });
    }
}
