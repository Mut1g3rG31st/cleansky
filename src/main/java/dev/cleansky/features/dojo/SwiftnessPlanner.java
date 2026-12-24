package dev.cleansky.features.dojo;

/**
 * Movement planner for {@link AutomaticSwiftness}: predicts vanilla 26.2 player movement tick by tick and picks
 * the keys that land on the middle of the target block. Pure math, no Minecraft classes and no side effects.
 *
 * <p>Own design, not a port: the original uses hand-tuned release/brake distances per gap length. Here every
 * tick on the ground tries out "back up b ticks, run r ticks, jump" and takes the quickest that lands safely;
 * in the air it picks the keys whose predicted landing point is closest to the middle.
 *
 * <p>Assumes full blocks and normal friction (wool, stone), no water, no jump boost.
 */
final class SwiftnessPlanner {
    static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;
    private static final double GROUND_DRAG = 0.6F * 0.91F;
    private static final double AIR_DRAG = 0.91F;
    private static final int MAX_BACKUP = 6;
    private static final int MAX_RUNUP = 9;
    private static final int MAX_TICKS = 40;
    /** Landing further from the middle than this is not accepted (0.8 is the very edge). */
    private static final double SAFE_OFFSET = 0.6;

    private SwiftnessPlanner() {}

    interface Solid {
        boolean at(int x, int y, int z);
    }

    /** Keys for one tick. forward/left are -1, 0 or 1. */
    record Keys(int forward, int left, boolean sprint, boolean jump, boolean sneak) {
        static final Keys NONE = new Keys(0, 0, false, false, false);

        Keys withJump() {
            return new Keys(forward, left, sprint, true, false);
        }

        Keys withSneak() {
            return new Keys(forward, left, false, false, true);
        }
    }

    /** All movement key combinations (sprint only does something while going forward). */
    private static final Keys[] MOVES = moves();

    private static Keys[] moves() {
        Keys[] out = new Keys[12];
        int n = 0;
        for (int f = -1; f <= 1; f++) {
            for (int l = -1; l <= 1; l++) {
                out[n++] = new Keys(f, l, false, false, false);
                if (f == 1) {
                    out[n++] = new Keys(f, l, true, false, false);
                }
            }
        }
        return out;
    }

    static final class State {
        double x;
        double y;
        double z;
        double vx;
        double vy;
        double vz;
        boolean ground;
        boolean sprint;
        /** Sneak key of the tick before: vanilla slows down one tick late. */
        boolean crouch;
        /** Walking speed without the sprint bonus (0.1 by default). */
        double speed = 0.1;
        double sin;
        double cos;

        void yaw(double degrees) {
            sin = Math.sin(Math.toRadians(degrees));
            cos = Math.cos(Math.toRadians(degrees));
        }

        State copy() {
            State s = new State();
            s.set(this);
            return s;
        }

        void set(State o) {
            x = o.x;
            y = o.y;
            z = o.z;
            vx = o.vx;
            vy = o.vy;
            vz = o.vz;
            ground = o.ground;
            sprint = o.sprint;
            crouch = o.crouch;
            speed = o.speed;
            sin = o.sin;
            cos = o.cos;
        }

        /** Sprint state, jump impulse and key acceleration, i.e. everything before the actual move. */
        private void accelerate(Keys k) {
            if (k.forward <= 0) {
                sprint = false;
            } else if (k.sprint && !crouch) {
                sprint = true;
            }
            if (vx * vx + vz * vz < 9.0E-6) {
                vx = 0.0;
                vz = 0.0;
            }
            if (k.jump && ground) {
                vy = 0.42F;
                if (sprint) {
                    vx -= sin * 0.2;
                    vz += cos * 0.2;
                }
            }
            if (k.forward != 0 || k.left != 0) {
                double length = Math.sqrt(k.forward * k.forward + k.left * k.left);
                double input = Math.min(1.0, 0.98 * (crouch ? 0.3 : 1.0) * length);
                double a = input / length * (ground ? speed * (sprint ? 1.3 : 1.0) : sprint ? 0.026 : 0.02);
                vx += (k.left * cos - k.forward * sin) * a;
                vz += (k.forward * cos + k.left * sin) * a;
            }
        }

        /** One vanilla tick. */
        void step(Keys k, Solid world) {
            accelerate(k);
            double drag = ground ? GROUND_DRAG : AIR_DRAG;
            double dx = vx;
            double dz = vz;
            if (k.sneak && ground && vy <= 0.0) {
                while (dx != 0.0 && !supported(world, x + dx, y, z)) {
                    dx = towardZero(dx);
                }
                while (dz != 0.0 && !supported(world, x, y, z + dz)) {
                    dz = towardZero(dz);
                }
                while (dx != 0.0 && dz != 0.0 && !supported(world, x + dx, y, z + dz)) {
                    dx = towardZero(dx);
                    dz = towardZero(dz);
                }
            }
            double ny = y + vy;
            boolean landed = false;
            if (vy < 0.0) {
                for (int top = (int) Math.floor(y + 1.0E-6); top >= ny - 1.0E-9; top--) {
                    if (supported(world, x, top, z)) {
                        ny = top;
                        landed = true;
                        break;
                    }
                }
            } else if (vy > 0.0) {
                int head = (int) Math.floor(ny + HEIGHT);
                if (head > (int) Math.floor(y + HEIGHT - 1.0E-6) && overlaps(world, x, z, head)) {
                    ny = Math.min(ny, head - HEIGHT);
                    vy = 0.0;
                }
            }
            y = ny;
            if (landed) {
                vy = 0.0;
            }
            if (Math.abs(dx) < Math.abs(dz)) {
                moveZ(world, dz);
                moveX(world, dx);
            } else {
                moveX(world, dx);
                moveZ(world, dz);
            }
            ground = landed;
            vx *= drag;
            vz *= drag;
            vy = (vy - 0.08) * 0.98F;
            crouch = k.sneak;
        }

        private void moveX(Solid world, double dx) {
            if (dx != 0.0 && blocked(world, x + dx, z)) {
                vx = 0.0;
                sprint = false;
            } else {
                x += dx;
            }
        }

        private void moveZ(Solid world, double dz) {
            if (dz != 0.0 && blocked(world, x, z + dz)) {
                vz = 0.0;
                sprint = false;
            } else {
                z += dz;
            }
        }

        private boolean blocked(Solid world, double nx, double nz) {
            int from = (int) Math.floor(y + 1.0E-6);
            int to = (int) Math.floor(y + HEIGHT - 1.0E-6);
            for (int by = from; by <= to; by++) {
                if (overlaps(world, nx, nz, by)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static double towardZero(double v) {
        return Math.abs(v) <= 0.05 ? 0.0 : v - Math.signum(v) * 0.05;
    }

    private static boolean overlaps(Solid world, double x, double z, int by) {
        int x0 = (int) Math.floor(x - HALF_WIDTH + 1.0E-6);
        int x1 = (int) Math.floor(x + HALF_WIDTH - 1.0E-6);
        int z0 = (int) Math.floor(z - HALF_WIDTH + 1.0E-6);
        int z1 = (int) Math.floor(z + HALF_WIDTH - 1.0E-6);
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (world.at(bx, by, bz)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Is there a block directly under the feet at this position? */
    static boolean supported(Solid world, double x, double y, double z) {
        return overlaps(world, x, z, (int) Math.floor(y - 0.5));
    }

    /**
     * Keys whose coasting end point is closest to (gx, gz): on the ground where you'd slide to a stop, in the
     * air between the landing point on height gy and where you'd stop after it.
     */
    static Keys steer(State s, double gx, double gy, double gz) {
        Keys best = Keys.NONE;
        double bestCost = Double.MAX_VALUE;
        State t = new State();
        for (Keys k : MOVES) {
            t.set(s);
            t.accelerate(k);
            double reach;
            if (s.ground) {
                reach = 1.0 / (1.0 - GROUND_DRAG);
            } else {
                double y = s.y;
                double vy = s.vy;
                double sum = 0.0;
                double v = 1.0;
                for (int i = 0; i < MAX_TICKS && (vy > 0.0 || y + vy > gy); i++) {
                    y += vy;
                    vy = (vy - 0.08) * 0.98F;
                    sum += v;
                    v *= AIR_DRAG;
                }
                // touching down still moves once at air drag, then slides; aim between landing and standstill
                reach = sum + 0.5 * (v + v * AIR_DRAG / (1.0 - GROUND_DRAG));
            }
            double cost = Math.hypot(s.x + t.vx * reach - gx, s.z + t.vz * reach - gz)
                    + 0.004 * (Math.abs(k.forward) + Math.abs(k.left));
            if (cost < bestCost) {
                bestCost = cost;
                best = k;
            }
        }
        return best;
    }

    /** Full speed toward (or away from) a direction. */
    private static Keys push(State s, double dx, double dz) {
        double length = Math.max(1.0E-6, Math.hypot(dx, dz));
        double forward = (-dx * s.sin + dz * s.cos) / length;
        double left = (dx * s.cos + dz * s.sin) / length;
        int f = forward > 0.4 ? 1 : forward < -0.4 ? -1 : 0;
        int l = left > 0.4 ? 1 : left < -0.4 ? -1 : 0;
        return new Keys(f, l, f > 0, false, false);
    }

    /** @param safe lands well inside the target; otherwise only the least bad attempt */
    record Plan(Keys first, double cost, boolean safe) {}

    /** Best way from standing on the ground onto the block (bx, by, bz), or null if nothing gets there.
     *  hurry = the floor is about to vanish: leave it as early as possible. */
    static Plan plan(State s, Solid world, int bx, int by, int bz, boolean hurry) {
        double gx = bx + 0.5;
        double gy = by + 1.0;
        double gz = bz + 0.5;
        Plan best = null;
        for (int backup = 0; backup <= MAX_BACKUP; backup++) {
            for (int runup = 0; runup <= MAX_RUNUP; runup++) {
                Plan p = rollout(s, world, gx, gy, gz, backup, runup);
                if (p != null && hurry) {
                    p = new Plan(p.first, p.cost + 5.0 * (backup + runup), p.safe);
                }
                best = better(best, p);
            }
        }
        return better(best, rollout(s, world, gx, gy, gz, 0, -1));
    }

    private static Plan better(Plan a, Plan b) {
        if (b == null) {
            return a;
        }
        return a == null || b.cost < a.cost ? b : a;
    }

    /** runup -1 = walk over without jumping. */
    private static Plan rollout(State start, Solid world, double gx, double gy, double gz, int backup, int runup) {
        State s = start.copy();
        Keys first = null;
        boolean jumped = false;
        for (int tick = 0; tick < MAX_TICKS; tick++) {
            Keys k;
            if (!s.ground) {
                k = steer(s, gx, gy, gz);
            } else if (runup < 0) {
                k = steer(s, gx, gy, gz);
            } else if (tick < backup) {
                k = push(s, s.x - gx, s.z - gz);
                k = new Keys(k.forward, k.left, false, false, false);
            } else {
                k = push(s, gx - s.x, gz - s.z);
                if (tick == backup + runup) {
                    k = k.withJump();
                    jumped = true;
                }
            }
            if (first == null) {
                first = k;
            }
            s.step(k, world);
            if (!s.ground && !jumped || s.y < gy - 2.5) {
                return null; // walked off the edge or fell past the target
            }
            if (s.ground && (jumped || runup < 0)) {
                double offset = Math.max(Math.abs(s.x - gx), Math.abs(s.z - gz));
                boolean onTarget = Math.abs(s.y - gy) < 0.01 && offset < 0.5 + HALF_WIDTH;
                if (!onTarget) {
                    if (jumped) {
                        return null;
                    }
                    continue;
                }
                double worst = offset;
                for (int i = 0; i < 6; i++) {
                    s.step(steer(s, gx, gy, gz), world);
                    if (!s.ground) {
                        return null;
                    }
                    worst = Math.max(worst, Math.max(Math.abs(s.x - gx), Math.abs(s.z - gz)));
                }
                boolean safe = worst <= SAFE_OFFSET || runup < 0;
                return new Plan(first, tick + 10.0 * Math.max(0.0, offset - 0.3) + (safe ? 0.0 : 100.0), safe);
            }
        }
        return null;
    }
}
