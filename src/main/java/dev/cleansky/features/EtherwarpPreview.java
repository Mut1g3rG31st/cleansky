package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Etherwarp preview (user request; the original only uses this check inside its secret waypoints): while you sneak with an
 * Etherwarp item (or hold an Etherwarp Conduit), the block you'd land on, green if the warp works and red if the block or the
 * two above it don't allow it. Target rules as in the original's SecretEtherwarp: first non-air block on the line of sight,
 * range 57 plus Transmission Tuners. Drawing only; it uses nothing for you.
 */
public final class EtherwarpPreview {
    private static final double RANGE = 57;

    private EtherwarpPreview() {}

    public static void init() {
        WorldRender.register(frame -> {
            LocalPlayer p = Minecraft.getInstance().player;
            if (!Config.get().etherwarpPreview || p == null || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            double range = range(p);
            BlockPos pos = range <= 0 ? null : trace(p, range);
            if (pos != null) {
                boolean ok = canLand(p.level(), pos);
                Esp.box(frame, new AABB(pos), ok ? 0.2F : 1F, ok ? 1F : 0.2F, 0.2F, 0.25F, 1F, true, 0.03F, false);
            }
        });
    }

    /** 0 = no Etherwarp right now. */
    private static double range(LocalPlayer p) {
        CustomData data = p.getMainHandItem().get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return 0;
        }
        CompoundTag tag = data.copyTag();
        boolean conduit = tag.getStringOr("id", "").equals("ETHERWARP_CONDUIT");
        return conduit || p.isShiftKeyDown() && tag.getIntOr("ethermerge", 0) == 1 ? RANGE + tag.getIntOr("tuned_transmission", 0) : 0;
    }

    private static BlockPos trace(LocalPlayer p, double range) {
        double eye = p.getPose() == Pose.SWIMMING ? 0.4 : p.isCrouching() ? 1.27 : 1.62;
        Vec3 start = p.position().add(0, eye, 0);
        Vec3 dir = p.getLookAngle();
        return trace(p.level(), start, start.add(dir.scale(range)));
    }

    /** Walks block by block along the line; the first one that isn't air, or null. */
    static BlockPos trace(Level level, Vec3 start, Vec3 end) {
        double[] from = {start.x, start.y, start.z};
        double[] d = {end.x - start.x, end.y - start.y, end.z - start.z};
        int[] cell = new int[3];
        int[] last = {(int) Math.floor(end.x), (int) Math.floor(end.y), (int) Math.floor(end.z)};
        double[] next = new double[3];
        double[] step = new double[3];
        for (int i = 0; i < 3; i++) {
            cell[i] = (int) Math.floor(from[i]);
            step[i] = d[i] == 0 ? Double.MAX_VALUE : Math.abs(1 / d[i]);
            next[i] = d[i] == 0 ? Double.MAX_VALUE : Math.abs((cell[i] + (d[i] > 0 ? 1 : 0) - from[i]) / d[i]);
        }
        for (int n = 0; n < 1000; n++) {
            BlockPos pos = new BlockPos(cell[0], cell[1], cell[2]);
            if (!level.getBlockState(pos).isAir()) {
                return pos;
            }
            if (cell[0] == last[0] && cell[1] == last[1] && cell[2] == last[2]) {
                return null;
            }
            int i = next[0] <= next[1] && next[0] <= next[2] ? 0 : next[1] <= next[2] ? 1 : 2;
            next[i] += step[i];
            cell[i] += d[i] > 0 ? 1 : -1;
        }
        return null;
    }

    static boolean canLand(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (passable(state.getBlock())) {
            return false;
        }
        int top = pos.getY() + Math.max(1, (int) Math.ceil(state.getCollisionShape(level, pos).max(Direction.Axis.Y)));
        for (int i = 0; i < 2; i++) {
            Block b = level.getBlockState(new BlockPos(pos.getX(), top + i, pos.getZ())).getBlock();
            if (!passable(b) || blocksFeet(b)) {
                return false;
            }
        }
        return true;
    }

    private static boolean passable(Block b) {
        return b instanceof AirBlock || b instanceof FlowerBlock || b instanceof TallGrassBlock || b instanceof BushBlock || b instanceof TallFlowerBlock
                || b instanceof ShortDryGrassBlock || b instanceof TorchBlock || b instanceof RedstoneTorchBlock || b instanceof TripWireBlock
                || b instanceof TripWireHookBlock || b instanceof RailBlock || b instanceof FireBlock || b instanceof VineBlock || b instanceof LiquidBlock
                || b instanceof SaplingBlock || b instanceof CropBlock || b instanceof StemBlock || b instanceof SeagrassBlock || b instanceof TallSeagrassBlock
                || b instanceof SugarCaneBlock || b instanceof MushroomBlock || b instanceof NetherWartBlock || b instanceof RedStoneWireBlock
                || b instanceof ComparatorBlock || b instanceof RepeaterBlock || b instanceof SmallDripleafBlock || b instanceof BigDripleafStemBlock
                || b instanceof DoublePlantBlock || b instanceof LeverBlock || b instanceof SnowLayerBlock || b instanceof BubbleColumnBlock
                || b instanceof GrowingPlantBlock || b instanceof PistonHeadBlock || b instanceof DryVegetationBlock || b instanceof ButtonBlock
                || b instanceof LanternBlock || b instanceof SkullBlock || b instanceof WallSkullBlock || b instanceof LadderBlock || b instanceof FlowerPotBlock
                || b instanceof WebBlock || b instanceof NetherPortalBlock;
    }

    private static boolean blocksFeet(Block b) {
        return b instanceof SkullBlock || b instanceof WallSkullBlock || b instanceof FlowerPotBlock || b instanceof LadderBlock || b instanceof VineBlock;
    }
}
