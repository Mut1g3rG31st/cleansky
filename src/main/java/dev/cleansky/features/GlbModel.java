package dev.cleansky.features;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleansky.features.ModelParts.Part;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.util.ARGB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads a binary glTF model ({@code .glb}) as a player model (user request, <b>not in the original</b>). It's scaled to the player's
 * height and put on the ground. Bones (or, without a skeleton, objects) are sorted into head, body, arms and legs by their
 * names, and the skin weights blend between those six, so the model walks, looks and swings like the normal player. Arms that stick
 * out (T or A pose) are turned down. Models with more triangles than wanted are simplified: close vertices are merged, texture
 * seams stay. An upright model without any known names gets legs and head by height ({@link #autoRig}), its arms stay still
 * unless the user shows where they are ({@link #armRig}). All base color textures go into one atlas.
 * Left out: the file's own animations, bending elbows and knees, morph targets, other material maps, Draco/meshopt
 * compression, files outside the .glb. The file is only data; nothing in it is run or loaded from anywhere else.
 */
final class GlbModel {
    private static final int MAX_TRIANGLES = 6_000_000;
    private static final int PARTS = Part.values().length;
    private static final int MAX_ATLAS = 8192;

    private final JsonObject json;
    private final ByteBuffer bin;
    private final int turn;

    // filled by read(): one entry per vertex, in the Java model's space (pixels, y down, front = -z)
    private float[] pos = new float[3 * 1024];
    private float[] normal = new float[3 * 1024];
    private float[] uv = new float[2 * 1024];
    private float[] weight = new float[PARTS * 1024];
    private int[] color = new int[1024];
    private int count;
    private int[] triangles = new int[3 * 1024];
    private int[] material = new int[1024];
    private int triangleCount;

    private final Matrix4f[] world;
    private final Part[] parts;
    private final int[] depth;
    private final Map<Part, Vector3f> pivots = new EnumMap<>(Part.class);
    private final Map<Part, Quaternionf> down = new EnumMap<>(Part.class);
    private final NativeImage atlas;
    private final boolean[] hasPart = new boolean[PARTS];
    private boolean automatic;

    /** @param turn extra turn around the y axis in degrees @param detail most triangles to draw @param autoMove see autoRig */
    GlbModel(byte[] file, int turn, int detail, boolean autoMove, float[] arms) throws IOException {
        this.turn = turn;
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (file.length < 20 || in.getInt() != 0x46546C67 || in.getInt() != 2) {
            throw new IllegalArgumentException("not a glTF 2 .glb file");
        }
        in.getInt();
        JsonObject text = null;
        ByteBuffer data = ByteBuffer.allocate(0);
        while (in.remaining() >= 8) {
            int length = in.getInt();
            int type = in.getInt();
            if (length < 0 || length > in.remaining()) {
                throw new IllegalArgumentException("the file is cut off");
            }
            ByteBuffer chunk = in.slice(in.position(), length).order(ByteOrder.LITTLE_ENDIAN);
            if (type == 0x4E4F534A && text == null) {
                byte[] bytes = new byte[length];
                chunk.get(bytes);
                text = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            } else if (type == 0x004E4942 && data.capacity() == 0) {
                data = chunk;
            }
            in.position(in.position() + length);
        }
        if (text == null) {
            throw new IllegalArgumentException("the file has no content");
        }
        json = text;
        bin = data;
        for (JsonElement e : array(json, "extensionsRequired")) {
            String name = e.getAsString();
            if (name.contains("draco") || name.contains("meshopt")) {
                throw new IllegalArgumentException("it's compressed (" + name + "), export it without compression");
            }
        }
        int nodes = array(json, "nodes").size();
        world = new Matrix4f[nodes];
        parts = new Part[nodes];
        depth = new int[nodes];
        List<Integer> order = new ArrayList<>();
        JsonArray scenes = array(json, "scenes");
        if (scenes.isEmpty()) {
            throw new IllegalArgumentException("it has no scene");
        }
        for (JsonElement root : array(scenes.get(integer(json, "scene", 0)).getAsJsonObject(), "nodes")) {
            visit(root.getAsInt(), new Matrix4f(), Part.BODY, 0, order);
        }
        for (int node : order) {
            mesh(node);
        }
        if (triangleCount == 0) {
            throw new IllegalArgumentException("there is no visible mesh in it");
        }
        place();
        if (!named()) {
            boolean standing = face();
            if (standing && autoMove) {
                autoRig();
            }
            if (arms != null && arms.length == 8) {
                armRig(Part.LEFT_ARM, Part.RIGHT_ARM, arms, 0);
                armRig(Part.LEFT_ARM, Part.RIGHT_ARM, arms, 4);
            }
        }
        reduce(detail);
        for (Part p : Part.values()) {
            hasPart[p.ordinal()] = false;
        }
        for (int i = 0; i < count; i++) {
            hasPart[main(i).ordinal()] = true;
        }
        atlas = atlas();
    }

    /** All textures in one; the caller owns it. */
    NativeImage texture() {
        return atlas;
    }

    PlayerModel player() {
        return new ModelParts.Player(root(null), pivots);
    }

    ModelPart preview() {
        return root(pivots);
    }

    /** Only the arm, for the first-person hand; null if the model has no known arms. */
    ModelPart arm(Part part) {
        if (!hasPart[part.ordinal()]) {
            return null;
        }
        Map<Part, ModelPart> self = new EnumMap<>(Part.class);
        ModelPart still = new ModelPart(List.of(), Map.of());
        for (Part p : Part.values()) {
            self.put(p, still); // the game moves the arm itself
        }
        ModelPart out = new ModelPart(List.of(new Mesh(self, part)), Map.of());
        ModelParts.pose(out, net.minecraft.client.model.geom.PartPose.offset(part.pivot.x, part.pivot.y, part.pivot.z));
        return out;
    }

    private ModelPart root(Map<Part, Vector3f> at) {
        Map<String, ModelPart> children = ModelParts.vanilla(Map.of(), at);
        Map<Part, ModelPart> moving = new EnumMap<>(Part.class);
        for (Part p : Part.values()) {
            moving.put(p, children.get(p.vanilla));
        }
        return new ModelPart(List.of(new Mesh(moving, null)), children);
    }

    // ---- skeleton ----

    private void visit(int node, Matrix4f parent, Part inherited, int level, List<Integer> order) {
        if (world[node] != null || level > 500) {
            return;
        }
        JsonObject o = array(json, "nodes").get(node).getAsJsonObject();
        Matrix4f local = new Matrix4f();
        if (o.has("matrix")) {
            local.set(floats(o.getAsJsonArray("matrix")));
        } else {
            float[] t = o.has("translation") ? floats(o.getAsJsonArray("translation")) : new float[] {0, 0, 0};
            float[] r = o.has("rotation") ? floats(o.getAsJsonArray("rotation")) : new float[] {0, 0, 0, 1};
            float[] s = o.has("scale") ? floats(o.getAsJsonArray("scale")) : new float[] {1, 1, 1};
            local.translationRotateScale(t[0], t[1], t[2], r[0], r[1], r[2], r[3], s[0], s[1], s[2]);
        }
        world[node] = new Matrix4f(parent).mul(local);
        Part own = part(o.has("name") ? o.get("name").getAsString() : "");
        parts[node] = own != null ? own : inherited;
        depth[node] = level;
        order.add(node);
        for (JsonElement child : array(o, "children")) {
            visit(child.getAsInt(), world[node], parts[node], level + 1, order);
        }
    }

    private static final Pattern LEFT = Pattern.compile("left|(^|[^a-z])l([^a-z]|$)");
    private static final Pattern RIGHT = Pattern.compile("right|(^|[^a-z])r([^a-z]|$)");
    private static final Pattern LEG = Pattern.compile("leg|thigh|shin|calf|foot|toe|knee|ankle");
    private static final Pattern ARM = Pattern.compile("arm|hand|elbow|wrist|finger|thumb|index|middle|ring|pinky|little");
    private static final Pattern HEAD = Pattern.compile("head|hair|eye|jaw|face|skull|hat$");
    private static final Pattern BODY = Pattern.compile("shoulder|clavicle|collar|hip|spine|chest|torso|pelvis|neck|body");

    /** Which part a bone or object belongs to (Mixamo, Blender, VRoid, Unreal and Blockbench names), or null if the name says nothing. */
    static Part part(String name) {
        // "armL" -> "arm l"
        String n = name.replaceAll("([a-z])([LR])(?![a-z])", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("armature|armou?r", " ");
        boolean left = LEFT.matcher(n).find();
        boolean right = !left && RIGHT.matcher(n).find();
        if (BODY.matcher(n).find()) {
            return Part.BODY;
        }
        if (left || right) {
            if (ARM.matcher(n).find()) {
                return left ? Part.LEFT_ARM : Part.RIGHT_ARM;
            }
            if (LEG.matcher(n).find()) {
                return left ? Part.LEFT_LEG : Part.RIGHT_LEG;
            }
        }
        return HEAD.matcher(n).find() ? Part.HEAD : null;
    }

    // ---- meshes ----

    private void mesh(int node) {
        JsonObject o = array(json, "nodes").get(node).getAsJsonObject();
        if (!o.has("mesh")) {
            return;
        }
        int[] joints = null;
        Matrix4f[] bind = null;
        if (o.has("skin")) {
            JsonObject skin = array(json, "skins").get(o.get("skin").getAsInt()).getAsJsonObject();
            JsonArray list = array(skin, "joints");
            joints = new int[list.size()];
            bind = new Matrix4f[joints.length];
            float[] inverse = skin.has("inverseBindMatrices") ? accessor(skin.get("inverseBindMatrices").getAsInt(), 16) : null;
            for (int i = 0; i < joints.length; i++) {
                joints[i] = list.get(i).getAsInt();
                Matrix4f at = world[joints[i]] == null ? new Matrix4f() : world[joints[i]];
                bind[i] = new Matrix4f(at);
                if (inverse != null) {
                    bind[i].mul(new Matrix4f().set(Arrays.copyOfRange(inverse, i * 16, i * 16 + 16)));
                }
            }
        }
        for (JsonElement el : array(array(json, "meshes").get(o.get("mesh").getAsInt()).getAsJsonObject(), "primitives")) {
            primitive(el.getAsJsonObject(), node, joints, bind);
        }
    }

    private void primitive(JsonObject p, int node, int[] joints, Matrix4f[] bind) {
        int mode = integer(p, "mode", 4);
        JsonObject a = p.getAsJsonObject("attributes");
        if (mode < 4 || !a.has("POSITION")) {
            return; // points and lines
        }
        float[] xyz = accessor(a.get("POSITION").getAsInt(), 3);
        float[] n = a.has("NORMAL") ? accessor(a.get("NORMAL").getAsInt(), 3) : null;
        int mat = integer(p, "material", -1);
        JsonObject tex = baseTexture(mat);
        String set = "TEXCOORD_" + (tex == null ? 0 : integer(tex, "texCoord", 0));
        float[] st = a.has(set) ? accessor(a.get(set).getAsInt(), 2) : null;
        float[] j = joints != null && a.has("JOINTS_0") ? accessor(a.get("JOINTS_0").getAsInt(), 4) : null;
        float[] w = j != null && a.has("WEIGHTS_0") ? accessor(a.get("WEIGHTS_0").getAsInt(), 4) : null;
        int channels = a.has("COLOR_0") && type(a.get("COLOR_0").getAsInt()).equals("VEC3") ? 3 : 4;
        float[] rgb = a.has("COLOR_0") ? accessor(a.get("COLOR_0").getAsInt(), channels) : null;
        int base = count;
        int vertices = xyz.length / 3;
        room(vertices);
        for (int i = 0; i < vertices; i++) {
            Matrix4f m = world[node];
            if (w != null) {
                Matrix4f sum = new Matrix4f().zero();
                float total = 0;
                for (int k = 0; k < 4; k++) {
                    float part = w[i * 4 + k];
                    int joint = (int) j[i * 4 + k];
                    if (part > 0 && joint >= 0 && joint < joints.length) {
                        total += part;
                        add(sum, bind[joint], part);
                        weight[(base + i) * PARTS + (parts[joints[joint]] == null ? Part.BODY : parts[joints[joint]]).ordinal()] += part;
                    }
                }
                if (total > 0) {
                    float scale = 1 / total;
                    for (int k = 0; k < PARTS; k++) {
                        weight[(base + i) * PARTS + k] *= scale;
                    }
                    m = add(new Matrix4f().zero(), sum, scale);
                } else {
                    weight[(base + i) * PARTS + parts[node].ordinal()] = 1;
                }
            } else {
                weight[(base + i) * PARTS + parts[node].ordinal()] = 1;
            }
            Vector3f v = m.transformPosition(new Vector3f(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]));
            put(pos, base + i, v);
            if (n != null) {
                put(normal, base + i, m.transformDirection(new Vector3f(n[i * 3], n[i * 3 + 1], n[i * 3 + 2])));
            }
            if (st != null) {
                uv[(base + i) * 2] = st[i * 2];
                uv[(base + i) * 2 + 1] = st[i * 2 + 1];
            }
            color[base + i] = rgb == null ? -1 : ARGB.colorFromFloat(channels == 4 ? unit(rgb[i * 4 + 3]) : 1,
                    unit(rgb[i * channels]), unit(rgb[i * channels + 1]), unit(rgb[i * channels + 2]));
        }
        count += vertices;
        float[] index = p.has("indices") ? accessor(p.get("indices").getAsInt(), 1) : null;
        int corners = index == null ? vertices : index.length;
        int amount = mode == 4 ? corners / 3 : corners - 2;
        for (int t = 0; t < amount; t++) {
            int x = mode == 4 ? t * 3 : mode == 5 ? t : 0;
            int y = mode == 4 ? t * 3 + 1 : mode == 5 && t % 2 == 1 ? t + 2 : t + 1;
            int z = mode == 4 ? t * 3 + 2 : mode == 5 && t % 2 == 1 ? t + 1 : t + 2;
            triangle(base, vertices, index, x, y, z, mat, n == null);
        }
    }

    private void triangle(int base, int vertices, float[] index, int x, int y, int z, int mat, boolean flat) {
        int[] c = {x, y, z};
        for (int i = 0; i < 3; i++) {
            if (index != null) {
                c[i] = (int) index[c[i]];
            }
            if (c[i] < 0 || c[i] >= vertices) {
                throw new IllegalArgumentException("broken mesh (index out of range)");
            }
            c[i] += base;
        }
        if (triangleCount >= MAX_TRIANGLES) {
            throw new IllegalArgumentException("more than " + MAX_TRIANGLES + " triangles");
        }
        if (triangles.length < (triangleCount + 1) * 3) {
            triangles = Arrays.copyOf(triangles, triangles.length * 2);
            material = Arrays.copyOf(material, material.length * 2);
        }
        System.arraycopy(c, 0, triangles, triangleCount * 3, 3);
        material[triangleCount++] = mat;
        if (flat) {
            Vector3f a = get(pos, c[0]);
            Vector3f n = get(pos, c[1]).sub(a).cross(get(pos, c[2]).sub(a));
            if (n.lengthSquared() > 0) {
                for (int i : c) {
                    put(normal, i, get(normal, i).add(n));
                }
            }
        }
    }

    private void room(int more) {
        int need = count + more;
        if (need > MAX_TRIANGLES) {
            throw new IllegalArgumentException("more than " + MAX_TRIANGLES + " vertices");
        }
        int size = color.length;
        while (size < need) {
            size *= 2;
        }
        pos = Arrays.copyOf(pos, size * 3);
        normal = Arrays.copyOf(normal, size * 3);
        uv = Arrays.copyOf(uv, size * 2);
        weight = Arrays.copyOf(weight, size * PARTS);
        color = Arrays.copyOf(color, size);
    }

    // ---- into the player's space ----

    /** Turns the model to the front, scales it to 32 pixels, puts it on the ground and finds the pivots. */
    private void place() {
        Map<Part, Vector3f> joint = new EnumMap<>(Part.class);
        Map<Part, Integer> level = new EnumMap<>(Part.class);
        for (int i = 0; i < world.length; i++) {
            if (world[i] != null && parts[i] != Part.BODY && depth[i] < level.getOrDefault(parts[i], Integer.MAX_VALUE)) {
                level.put(parts[i], depth[i]);
                joint.put(parts[i], world[i].getTranslation(new Vector3f()));
            }
        }
        // glTF: y up, front +z. Java model: y down, front -z. Left is +x in both.
        Matrix4f to = new Matrix4f().scale(1, -1, -1);
        Vector3f left = center(Part.LEFT_ARM, Part.LEFT_LEG);
        Vector3f right = center(Part.RIGHT_ARM, Part.RIGHT_LEG);
        double extra = named() ? Math.toRadians(turn) : 0; // otherwise see face()
        if (left != null && right != null) {
            float dx = left.x - right.x;
            float dz = left.z - right.z;
            if (Math.hypot(dx, dz) > 1.0E-4) {
                // the left side has to end up on the left
                extra += Math.round(Math.atan2(dz, dx) / (Math.PI / 2)) * (Math.PI / 2);
            }
        }
        to.rotateY((float) extra);
        for (int i = 0; i < count; i++) {
            put(pos, i, to.transformPosition(get(pos, i)));
            Vector3f n = to.transformDirection(get(normal, i));
            put(normal, i, n.lengthSquared() > 0 ? n.normalize() : n.set(0, -1, 0));
        }
        joint.values().forEach(to::transformPosition);
        Vector3f[] all = bounds(null);
        float height = all[1].y - all[0].y;
        if (!(height > 0) || !Float.isFinite(height)) {
            throw new IllegalArgumentException("the model is flat or broken");
        }
        float scale = 32 / height;
        Vector3f middle = new Vector3f(all[0]).add(all[1]).mul(0.5F);
        Vector3f leftLeg = joint.get(Part.LEFT_LEG);
        Vector3f rightLeg = joint.get(Part.RIGHT_LEG);
        if (leftLeg != null && rightLeg != null && inside(new Vector3f(leftLeg).add(rightLeg).mul(0.5F), all)) {
            middle = new Vector3f(leftLeg).add(rightLeg).mul(0.5F);
        }
        Matrix4f fit = new Matrix4f().translate(0, 24, 0).scale(scale).translate(-middle.x, -all[1].y, -middle.z);
        for (int i = 0; i < count; i++) {
            put(pos, i, fit.transformPosition(get(pos, i)));
        }
        joint.values().forEach(fit::transformPosition);
        for (Part p : Part.values()) {
            Vector3f[] box = bounds(p);
            Vector3f at = joint.get(p);
            if (p == Part.BODY || box == null) {
                pivots.put(p, new Vector3f(p.pivot));
            } else if (at != null && inside(at, box)) {
                pivots.put(p, at);
            } else {
                pivots.put(p, guess(p, box));
            }
            down.put(p, new Quaternionf());
            if (box != null && (p == Part.LEFT_ARM || p == Part.RIGHT_ARM)) {
                Vector3f way = center(p).sub(pivots.get(p));
                if (way.length() > 0.5F && way.angle(new Vector3f(0, 1, 0)) > Math.toRadians(12)) {
                    down.get(p).rotationTo(way.normalize(), new Vector3f(0, 1, 0));
                }
            }
        }
    }

    private boolean named() {
        for (int i = 0; i < count; i++) {
            if (main(i) != Part.BODY) {
                return true;
            }
        }
        return false;
    }

    /**
     * Turns a model without known names to the front: shoulders are wider than the body is deep, and toes point forward.
     * Then the user's extra turn. Returns whether it looks like a standing figure.
     */
    private boolean face() {
        Vector3f[] box = bounds(null);
        float height = box[1].y - box[0].y;
        float width = box[1].x - box[0].x;
        float depth = box[1].z - box[0].z;
        boolean standing = width < height * 0.8F && depth < height * 0.8F;
        double angle = Math.toRadians(turn);
        if (standing) {
            boolean sideways = depth > width * 1.2F;
            Vector3f toes = slice(box[1].y - height * 0.03F, box[1].y);
            Vector3f ankles = slice(box[1].y - height * 0.1F, box[1].y - height * 0.06F);
            Vector3f way = toes.sub(ankles);
            if (sideways) {
                angle += way.x > 0 ? Math.PI / 2 : -Math.PI / 2;
            } else if (way.z > height * 0.01F) {
                angle += Math.PI;
            }
        }
        Matrix4f m = new Matrix4f().rotateY((float) angle);
        if (standing) {
            Vector3f hips = slice(box[0].y + height * 0.5F, box[0].y + height * 0.56F);
            m.translate(-hips.x, 0, -hips.z);
        }
        for (int i = 0; i < count; i++) {
            put(pos, i, m.transformPosition(get(pos, i)));
            put(normal, i, m.transformDirection(get(normal, i)));
        }
        return standing;
    }

    /** Middle of everything between two heights. */
    private Vector3f slice(float from, float to) {
        Vector3f sum = new Vector3f();
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (pos[i * 3 + 1] >= from && pos[i * 3 + 1] <= to) {
                sum.add(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]);
                n++;
            }
        }
        return n == 0 ? sum : sum.div(n);
    }

    /**
     * For upright figures without a skeleton: the lower part swings as two legs, the top turns as the head, with soft
     * borders so clothes and hair bend along. A guess by body height; arms can't be told from the rest this way.
     */
    private void autoRig() {
        Vector3f[] box = bounds(null);
        automatic = true;
        pivots.put(Part.HEAD, new Vector3f(0, box[0].y + 5.5F, 0));
        pivots.put(Part.LEFT_LEG, new Vector3f(1.5F, 9, 0));
        pivots.put(Part.RIGHT_LEG, new Vector3f(-1.5F, 9, 0));
        for (int i = 0; i < count; i++) {
            float head = 1 - smooth(box[0].y + 4, box[0].y + 7, pos[i * 3 + 1]);
            float leg = smooth(8, 14, pos[i * 3 + 1]);
            float left = smooth(-1.5F, 1.5F, pos[i * 3]);
            weight[i * PARTS + Part.HEAD.ordinal()] = head;
            weight[i * PARTS + Part.LEFT_LEG.ordinal()] = leg * left;
            weight[i * PARTS + Part.RIGHT_LEG.ordinal()] = leg * (1 - left);
            weight[i * PARTS + Part.BODY.ordinal()] = 1 - head - leg;
        }
    }

    /**
     * An arm the user showed by shoulder and hand (seen from the front, so without a depth): everything around that line moves
     * with the arm, fading out towards the body. @param at where in {@code points} this arm starts: x, y of the shoulder, x, y of the hand
     */
    private void armRig(Part left, Part right, float[] points, int at) {
        float sx = points[at];
        float sy = points[at + 1];
        float hx = points[at + 2];
        float hy = points[at + 3];
        Part arm = sx >= 0 ? left : right;
        int steps = 8;
        float[] front = new float[steps + 1];
        for (int s = 0; s <= steps; s++) {
            float x = sx + (hx - sx) * s / steps;
            float y = sy + (hy - sy) * s / steps;
            front[s] = Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                float dx = pos[i * 3] - x;
                float dy = pos[i * 3 + 1] - y;
                if (dx * dx + dy * dy < 0.36F) {
                    front[s] = Math.min(front[s], pos[i * 3 + 2]);
                }
            }
        }
        for (int s = 1; s <= steps; s++) {
            front[s] = front[s] == Float.MAX_VALUE ? front[s - 1] : front[s];
        }
        for (int s = steps - 1; s >= 0; s--) {
            front[s] = front[s] == Float.MAX_VALUE ? front[s + 1] : front[s];
        }
        if (front[0] == Float.MAX_VALUE) {
            return; // clicked beside the model
        }
        float length = (float) Math.hypot(hx - sx, hy - sy);
        for (int i = 0; i < count; i++) {
            float x = pos[i * 3];
            float y = pos[i * 3 + 1];
            // up to 4 px past the hand, for what it holds
            float t = Math.max(0, Math.min(1 + 4 / Math.max(1, length), ((x - sx) * (hx - sx) + (y - sy) * (hy - sy)) / Math.max(1, length * length)));
            float z = front[Math.min(steps, Math.round(t * steps))] + 1;
            float dx = x - sx - (hx - sx) * t;
            float dy = y - sy - (hy - sy) * t;
            float dz = pos[i * 3 + 2] - z;
            float w = 1 - smooth(1.7F, 2.9F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (w > 0) {
                for (int k = 0; k < PARTS; k++) {
                    weight[i * PARTS + k] *= 1 - w;
                }
                weight[i * PARTS + arm.ordinal()] += w;
            }
        }
        Vector3f shoulder = new Vector3f(sx, sy, front[0] + 1);
        pivots.put(arm, shoulder);
        Vector3f way = new Vector3f(hx, hy, front[steps] + 1).sub(shoulder);
        if (way.length() > 0.5F && way.angle(new Vector3f(0, 1, 0)) > Math.toRadians(35)) {
            down.put(arm, new Quaternionf().rotationTo(way.normalize(), new Vector3f(0, 1, 0)));
        }
    }

    private static float smooth(float from, float to, float x) {
        float t = unit((x - from) / (to - from));
        return t * t * (3 - 2 * t);
    }

    // ---- simplifying ----

    /** Merges all vertices that share a small cube of space; the cube size is chosen so that at most {@code most} triangles remain. */
    private void reduce(int most) {
        if (triangleCount <= most) {
            return;
        }
        // pieces of the texture: vertices connected by triangles; only those may share texture coordinates
        int[] piece = new int[count];
        for (int i = 0; i < count; i++) {
            piece[i] = i;
        }
        for (int t = 0; t < triangleCount; t++) {
            int a = top(piece, triangles[t * 3]);
            piece[top(piece, triangles[t * 3 + 1])] = a;
            piece[top(piece, triangles[t * 3 + 2])] = a;
        }
        int[] cell = new int[count];
        float small = 0.005F;
        float big = 4F;
        for (int i = 0; i < 11; i++) {
            float middle = (float) Math.sqrt(small * big);
            cells(middle, cell);
            int left = 0;
            for (int t = 0; t < triangleCount; t++) {
                if (solid(cell, t)) {
                    left++;
                }
            }
            if (left > most) {
                small = middle;
            } else {
                big = middle;
            }
        }
        int cells = cells(big, cell);
        float[] where = new float[cells * 3];
        float[] parts = new float[cells * PARTS];
        int[] members = new int[cells];
        Long2IntOpenHashMap ids = new Long2IntOpenHashMap();
        int[] to = new int[count];
        int[] cellOf = new int[count];
        int[] merged = new int[count];
        float[] st = new float[count * 2];
        float[] n = new float[count * 3];
        int[] rgb = new int[count];
        for (int i = 0; i < count; i++) {
            int c = cell[i];
            members[c]++;
            for (int k = 0; k < 3; k++) {
                where[c * 3 + k] += pos[i * 3 + k];
            }
            for (int k = 0; k < PARTS; k++) {
                parts[c * PARTS + k] += weight[i * PARTS + k];
            }
            long key = (long) c << 32 | top(piece, i);
            int id = ids.getOrDefault(key, -1);
            if (id < 0) {
                id = ids.size();
                ids.put(key, id);
                cellOf[id] = c;
                rgb[id] = color[i];
            }
            to[i] = id;
            merged[id]++;
            st[id * 2] += uv[i * 2];
            st[id * 2 + 1] += uv[i * 2 + 1];
            for (int k = 0; k < 3; k++) {
                n[id * 3 + k] += normal[i * 3 + k];
            }
        }
        int kept = 0;
        for (int t = 0; t < triangleCount; t++) {
            if (solid(cell, t)) {
                for (int k = 0; k < 3; k++) {
                    triangles[kept * 3 + k] = to[triangles[t * 3 + k]];
                }
                material[kept++] = material[t];
            }
        }
        triangleCount = kept;
        triangles = Arrays.copyOf(triangles, kept * 3);
        material = Arrays.copyOf(material, kept);
        count = ids.size();
        pos = new float[count * 3];
        normal = new float[count * 3];
        uv = new float[count * 2];
        weight = new float[count * PARTS];
        color = Arrays.copyOf(rgb, count);
        for (int i = 0; i < count; i++) {
            int c = cellOf[i];
            for (int k = 0; k < 3; k++) {
                pos[i * 3 + k] = where[c * 3 + k] / members[c];
            }
            for (int k = 0; k < PARTS; k++) {
                weight[i * PARTS + k] = parts[c * PARTS + k] / members[c];
            }
            uv[i * 2] = st[i * 2] / merged[i];
            uv[i * 2 + 1] = st[i * 2 + 1] / merged[i];
            Vector3f v = get(n, i);
            put(normal, i, v.lengthSquared() > 1.0E-8F ? v.normalize() : v.set(0, -1, 0));
        }
    }

    private boolean solid(int[] cell, int t) {
        int a = cell[triangles[t * 3]];
        int b = cell[triangles[t * 3 + 1]];
        int c = cell[triangles[t * 3 + 2]];
        return a != b && b != c && a != c;
    }

    /** Numbers the cubes of this size and writes each vertex's cube; returns how many there are. */
    private int cells(float size, int[] out) {
        Long2IntOpenHashMap ids = new Long2IntOpenHashMap(count / 4);
        for (int i = 0; i < count; i++) {
            long key = 0;
            for (int k = 0; k < 3; k++) {
                key = key << 21 | (long) Math.floor(pos[i * 3 + k] / size) + (1 << 20) & 0x1FFFFF;
            }
            int id = ids.getOrDefault(key, -1);
            if (id < 0) {
                id = ids.size();
                ids.put(key, id);
            }
            out[i] = id;
        }
        return ids.size();
    }

    private static int top(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    int triangles() {
        return triangleCount;
    }

    /** Where the part is probably attached, if its bone or origin is somewhere else. */
    private static Vector3f guess(Part p, Vector3f[] box) {
        Vector3f c = new Vector3f(box[0]).add(box[1]).mul(0.5F);
        switch (p) {
            case HEAD -> c.y = box[1].y;
            case LEFT_ARM, RIGHT_ARM -> {
                if (box[1].x - box[0].x > box[1].y - box[0].y) {
                    c.x = p == Part.LEFT_ARM ? box[0].x : box[1].x;
                } else {
                    c.y = box[0].y;
                }
            }
            default -> c.y = box[0].y;
        }
        return c;
    }

    private static boolean inside(Vector3f v, Vector3f[] box) {
        float room = 0.2F * new Vector3f(box[1]).sub(box[0]).length();
        return v.x >= box[0].x - room && v.y >= box[0].y - room && v.z >= box[0].z - room
                && v.x <= box[1].x + room && v.y <= box[1].y + room && v.z <= box[1].z + room;
    }

    private Part main(int vertex) {
        int best = 0;
        for (int k = 1; k < PARTS; k++) {
            if (weight[vertex * PARTS + k] > weight[vertex * PARTS + best]) {
                best = k;
            }
        }
        return Part.values()[best];
    }

    /** Smallest and largest corner of a part (null = everything), or null if it's empty. */
    private Vector3f[] bounds(Part part) {
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (int i = 0; i < count; i++) {
            if (part == null || main(i) == part) {
                min.min(get(pos, i));
                max.max(get(pos, i));
            }
        }
        return min.x > max.x ? null : new Vector3f[] {min, max};
    }

    /** Average point of the first of these parts that has one. */
    private Vector3f center(Part... wanted) {
        for (Part p : wanted) {
            Vector3f sum = new Vector3f();
            int n = 0;
            for (int i = 0; i < count; i++) {
                if (main(i) == p) {
                    sum.add(get(pos, i));
                    n++;
                }
            }
            if (n > 0) {
                return sum.div(n);
            }
        }
        return null;
    }

    // ---- textures ----

    /** baseColorTexture of a material, or null. */
    private JsonObject baseTexture(int mat) {
        if (mat < 0) {
            return null;
        }
        JsonObject pbr = array(json, "materials").get(mat).getAsJsonObject().getAsJsonObject("pbrMetallicRoughness");
        return pbr == null ? null : pbr.getAsJsonObject("baseColorTexture");
    }

    private static final class Tile {
        BufferedImage image;
        float[] factor = {1, 1, 1, 1};
        String alpha = "OPAQUE";
        float cutoff = 0.5F;
        int width = 4;
        int height = 4;
        int x;
        int y;
    }

    /** Puts every material's texture into one picture and moves the texture coordinates there. */
    private NativeImage atlas() {
        Map<Integer, Tile> tiles = new HashMap<>();
        Map<Integer, BufferedImage> images = new HashMap<>();
        for (int t = 0; t < triangleCount; t++) {
            tiles.computeIfAbsent(material[t], m -> tile(m, images));
        }
        List<Tile> sorted = new ArrayList<>(tiles.values());
        sorted.sort((a, b) -> b.height - a.height);
        int width;
        int height;
        while (true) {
            long area = 0;
            int widest = 1;
            for (Tile t : sorted) {
                area += (long) t.width * t.height;
                widest = Math.max(widest, t.width);
            }
            width = Integer.highestOneBit(Math.max(widest, (int) Math.ceil(Math.sqrt(area))) * 2 - 1);
            int x = 0;
            int y = 0;
            int row = 0;
            for (Tile t : sorted) {
                if (x + t.width > width) {
                    x = 0;
                    y += row;
                    row = 0;
                }
                t.x = x;
                t.y = y;
                x += t.width;
                row = Math.max(row, t.height);
            }
            height = y + row;
            if (width <= MAX_ATLAS / 2 && height <= MAX_ATLAS / 2 || widest <= 16) {
                break;
            }
            for (Tile t : sorted) {
                t.width = Math.max(4, t.width / 2);
                t.height = Math.max(4, t.height / 2);
            }
        }
        NativeImage out = new NativeImage(width, height, true);
        for (Tile t : sorted) {
            for (int y = 0; y < t.height; y++) {
                for (int x = 0; x < t.width; x++) {
                    int argb = t.image == null ? -1
                            : t.image.getRGB(x * t.image.getWidth() / t.width, y * t.image.getHeight() / t.height);
                    float alpha = ARGB.alphaFloat(argb) * t.factor[3];
                    alpha = switch (t.alpha) {
                        case "BLEND" -> alpha;
                        case "MASK" -> alpha >= t.cutoff ? 1 : 0;
                        default -> 1;
                    };
                    out.setPixel(t.x + x, t.y + y, ARGB.colorFromFloat(unit(alpha), unit(ARGB.redFloat(argb) * t.factor[0]),
                            unit(ARGB.greenFloat(argb) * t.factor[1]), unit(ARGB.blueFloat(argb) * t.factor[2])));
                }
            }
        }
        cornerUv(tiles, width, height);
        return out;
    }

    /** Per triangle corner: u, v in the atlas. */
    private float[] corners;

    private void cornerUv(Map<Integer, Tile> tiles, int width, int height) {
        corners = new float[triangleCount * 6];
        for (int t = 0; t < triangleCount; t++) {
            Tile tile = tiles.get(material[t]);
            JsonObject tex = baseTexture(material[t]);
            float[] move = {0, 0};
            float[] scale = {1, 1};
            JsonObject ext = tex == null ? null : tex.getAsJsonObject("extensions");
            JsonObject transform = ext == null ? null : ext.getAsJsonObject("KHR_texture_transform");
            if (transform != null) {
                move = transform.has("offset") ? floats(transform.getAsJsonArray("offset")) : move;
                scale = transform.has("scale") ? floats(transform.getAsJsonArray("scale")) : scale;
            }
            for (int axis = 0; axis < 2; axis++) {
                float[] c = new float[3];
                float min = Float.MAX_VALUE;
                for (int i = 0; i < 3; i++) {
                    c[i] = uv[triangles[t * 3 + i] * 2 + axis] * scale[axis] + move[axis];
                    min = Math.min(min, c[i]);
                }
                // repeating textures: move the triangle into the picture
                float shift = min < 0 || min >= 1 ? (float) Math.floor(min) : 0;
                float size = axis == 0 ? tile.width : tile.height;
                float start = axis == 0 ? tile.x : tile.y;
                for (int i = 0; i < 3; i++) {
                    float pixel = Math.max(0.02F, Math.min(size - 0.02F, (c[i] - shift) * size));
                    corners[t * 6 + i * 2 + axis] = (start + pixel) / (axis == 0 ? width : height);
                }
            }
        }
    }

    private Tile tile(int mat, Map<Integer, BufferedImage> images) {
        Tile t = new Tile();
        if (mat < 0) {
            return t;
        }
        JsonObject m = array(json, "materials").get(mat).getAsJsonObject();
        t.alpha = m.has("alphaMode") ? m.get("alphaMode").getAsString() : "OPAQUE";
        t.cutoff = m.has("alphaCutoff") ? m.get("alphaCutoff").getAsFloat() : 0.5F;
        JsonObject pbr = m.getAsJsonObject("pbrMetallicRoughness");
        if (pbr != null && pbr.has("baseColorFactor")) {
            float[] f = floats(pbr.getAsJsonArray("baseColorFactor"));
            for (int i = 0; i < 3; i++) {
                t.factor[i] = (float) Math.pow(Math.max(0, f[i]), 1 / 2.2); // the factor is linear, the game isn't
            }
            t.factor[3] = f[3];
        }
        JsonObject tex = baseTexture(mat);
        if (tex != null) {
            JsonObject texture = array(json, "textures").get(tex.get("index").getAsInt()).getAsJsonObject();
            if (!texture.has("source")) {
                throw new IllegalArgumentException("its textures are neither PNG nor JPEG");
            }
            t.image = images.computeIfAbsent(texture.get("source").getAsInt(), this::image);
            t.width = Math.max(4, Math.min(2048, t.image.getWidth()));
            t.height = Math.max(4, Math.min(2048, t.image.getHeight()));
        }
        return t;
    }

    private BufferedImage image(int index) {
        JsonObject o = array(json, "images").get(index).getAsJsonObject();
        if (!o.has("bufferView")) {
            throw new IllegalArgumentException("its textures aren't inside the .glb");
        }
        JsonObject view = array(json, "bufferViews").get(o.get("bufferView").getAsInt()).getAsJsonObject();
        byte[] bytes = new byte[integer(view, "byteLength", 0)];
        bin.get(integer(view, "byteOffset", 0), bytes);
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image != null) {
                return image;
            }
        } catch (IOException e) {
            // same message
        }
        throw new IllegalArgumentException("a texture can't be read (only PNG and JPEG work)");
    }

    // ---- file access ----

    private String type(int accessor) {
        return array(json, "accessors").get(accessor).getAsJsonObject().get("type").getAsString();
    }

    private float[] accessor(int index, int width) {
        JsonObject a = array(json, "accessors").get(index).getAsJsonObject();
        if (a.has("sparse")) {
            throw new IllegalArgumentException("sparse data isn't supported");
        }
        int n = integer(a, "count", 0);
        int kind = integer(a, "componentType", 5126);
        int size = kind == 5120 || kind == 5121 ? 1 : kind == 5122 || kind == 5123 ? 2 : 4;
        if (n < 0 || (long) n * width * size > bin.capacity()) {
            throw new IllegalArgumentException("broken file (data out of range)");
        }
        float[] out = new float[n * width];
        if (!a.has("bufferView")) {
            return out;
        }
        JsonObject view = array(json, "bufferViews").get(a.get("bufferView").getAsInt()).getAsJsonObject();
        if (integer(view, "buffer", 0) != 0 || array(json, "buffers").get(0).getAsJsonObject().has("uri")) {
            throw new IllegalArgumentException("its data is in another file");
        }
        int start = integer(view, "byteOffset", 0) + integer(a, "byteOffset", 0);
        int stride = integer(view, "byteStride", size * width);
        boolean unit = a.has("normalized") && a.get("normalized").getAsBoolean();
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < width; k++) {
                int at = start + i * stride + k * size;
                out[i * width + k] = switch (kind) {
                    case 5120 -> unit ? Math.max(-1, bin.get(at) / 127F) : bin.get(at);
                    case 5121 -> (bin.get(at) & 0xFF) / (unit ? 255F : 1F);
                    case 5122 -> unit ? Math.max(-1, bin.getShort(at) / 32767F) : bin.getShort(at);
                    case 5123 -> (bin.getShort(at) & 0xFFFF) / (unit ? 65535F : 1F);
                    case 5125 -> bin.getInt(at) & 0xFFFFFFFFL;
                    default -> bin.getFloat(at);
                };
            }
        }
        return out;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static int integer(JsonObject o, String key, int otherwise) {
        return o.has(key) ? o.get(key).getAsInt() : otherwise;
    }

    private static float[] floats(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsFloat();
        }
        return out;
    }

    private static float unit(float f) {
        return Math.max(0, Math.min(1, f));
    }

    private static Vector3f get(float[] from, int i) {
        return new Vector3f(from[i * 3], from[i * 3 + 1], from[i * 3 + 2]);
    }

    private static void put(float[] to, int i, Vector3f v) {
        to[i * 3] = v.x;
        to[i * 3 + 1] = v.y;
        to[i * 3 + 2] = v.z;
    }

    /** sum += m * factor, for all 16 numbers. */
    private static Matrix4f add(Matrix4f sum, Matrix4f m, float factor) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                sum.set(c, r, sum.get(c, r) + m.get(c, r) * factor);
            }
        }
        return sum;
    }

    // ---- drawing ----

    /** The mesh as a "cube" of the vanilla model: moves every vertex with the parts it belongs to. */
    private final class Mesh extends ModelPart.Cube {
        private final Map<Part, ModelPart> moving;
        /** Only triangles of this part, around its pivot; null = all. */
        private final Part only;
        // reused every frame
        private float[] xyz;
        private float[] turned;

        Mesh(Map<Part, ModelPart> moving, Part only) {
            super(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, 64, 64, Set.of());
            this.moving = moving;
            this.only = only;
        }

        @Override
        public void compile(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int tint) {
            Matrix4f[] move = new Matrix4f[PARTS];
            for (Part p : Part.values()) {
                ModelPart m = moving.get(p);
                Vector3f pivot = pivots.get(p);
                // guessed legs swing less, long clothes hang on them
                float swing = automatic && (p == Part.LEFT_LEG || p == Part.RIGHT_LEG) ? 0.5F : 1;
                move[p.ordinal()] = new Matrix4f(pose.pose()).scale(1 / 16F)
                        .translate(m.x, m.y, m.z).rotateZYX(m.zRot * swing, m.yRot * swing, m.xRot * swing).scale(m.xScale, m.yScale, m.zScale)
                        .rotate(down.get(p)).translate(-pivot.x, -pivot.y, -pivot.z);
            }
            if (xyz == null) {
                xyz = new float[count * 3];
                turned = new float[count * 3];
            }
            Vector3f in = new Vector3f();
            Vector3f moved = new Vector3f();
            Vector3f sum = new Vector3f();
            Vector3f direction = new Vector3f();
            for (int i = 0; i < count; i++) {
                sum.zero();
                direction.zero();
                for (int k = 0; k < PARTS; k++) {
                    float w = weight[i * PARTS + k];
                    if (only != null) {
                        w = k == only.ordinal() ? 1 : 0;
                    }
                    if (w > 0) {
                        move[k].transformPosition(in.set(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]), moved);
                        sum.fma(w, moved);
                        move[k].transformDirection(in.set(normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]), moved);
                        direction.fma(w, moved);
                    }
                }
                if (direction.lengthSquared() > 0) {
                    direction.normalize();
                }
                put(xyz, i, sum);
                put(turned, i, direction);
            }
            for (int t = 0; t < triangleCount; t++) {
                if (only != null && !(main(triangles[t * 3]) == only && main(triangles[t * 3 + 1]) == only
                        && main(triangles[t * 3 + 2]) == only)) {
                    continue;
                }
                for (int i = 0; i < 4; i++) { // the game draws quads: the last corner twice
                    int corner = Math.min(i, 2);
                    int v = triangles[t * 3 + corner];
                    out.addVertex(xyz[v * 3], xyz[v * 3 + 1], xyz[v * 3 + 2], ARGB.multiply(tint, color[v]),
                            corners[t * 6 + corner * 2], corners[t * 6 + corner * 2 + 1], overlay, light,
                            turned[v * 3], turned[v * 3 + 1], turned[v * 3 + 2]);
                }
            }
        }
    }
}
