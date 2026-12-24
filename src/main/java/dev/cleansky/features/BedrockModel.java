package dev.cleansky.features;

import dev.cleansky.features.ModelParts.Part;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads a Bedrock entity model ({@code .geo.json}, what Blockbench writes with "Export Bedrock Geometry") and turns it into a
 * player model (user request, <b>not in the original</b>). The bones head, body, leftArm, rightArm, leftLeg and rightLeg
 * (spelling doesn't matter much) move like the normal player's, everything below them moves along, all other bones hang on the body.
 * Box UV and UV per face, rotated bones and cubes, inflate and mirror work; animations, poly meshes and
 * several textures don't.
 */
final class BedrockModel {
    private static final int MAX_CUBES = 5000;
    private static final class Bone {
        String name;
        String parent;
        JsonObject json;
        Vector3f pivot;
        Part part;
        final List<Bone> children = new ArrayList<>();
    }

    private final float texW;
    private final float texH;
    private final Map<Part, Bone> mains = new HashMap<>();
    private final List<Bone> loose = new ArrayList<>();
    private int cubes;

    BedrockModel(String text) {
        JsonObject geo = null;
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        JsonObject size;
        if (root.has("minecraft:geometry")) {
            geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            size = geo.getAsJsonObject("description");
            texW = number(size, "texture_width", 64);
            texH = number(size, "texture_height", 64);
        } else {
            for (Map.Entry<String, JsonElement> e : root.entrySet()) { // old files: "geometry.name": {...}
                if (geo == null && e.getKey().startsWith("geometry.")) {
                    geo = e.getValue().getAsJsonObject();
                }
            }
            if (geo == null) {
                throw new IllegalArgumentException("not a Bedrock geometry file");
            }
            texW = number(geo, "texturewidth", 64);
            texH = number(geo, "textureheight", 64);
        }
        if (!geo.has("bones") || texW <= 0 || texH <= 0) {
            throw new IllegalArgumentException("no bones in it");
        }
        Map<String, Bone> bones = new LinkedHashMap<>();
        for (JsonElement el : geo.getAsJsonArray("bones")) {
            Bone b = new Bone();
            b.json = el.getAsJsonObject();
            b.name = b.json.get("name").getAsString().toLowerCase(Locale.ROOT);
            b.parent = b.json.has("parent") ? b.json.get("parent").getAsString().toLowerCase(Locale.ROOT) : null;
            b.pivot = position(vector(b.json, "pivot"));
            bones.put(b.name, b);
        }
        for (Bone b : bones.values()) {
            String plain = b.name.replaceAll("[^a-z]", "");
            for (Part p : Part.values()) {
                if (p.names.contains(plain) && !mains.containsKey(p)) {
                    b.part = p;
                    mains.put(p, b);
                }
            }
        }
        for (Bone b : bones.values()) {
            int depth = 0;
            for (Bone up = bones.get(b.parent); up != null; up = bones.get(up.parent)) {
                if (++depth > 100) {
                    throw new IllegalArgumentException("bones are each other's parents");
                }
            }
            Bone parent = bones.get(b.parent);
            if (b.part != null) {
                continue;
            }
            if (parent != null) {
                parent.children.add(b);
            } else {
                loose.add(b);
            }
        }
    }

    /** Animated model for the world and the first-person hands. */
    PlayerModel player() {
        return new ModelParts.Player(root(true), pivots());
    }

    /** Standing still, for the preview in the skin screen. */
    ModelPart preview() {
        return root(false);
    }

    private Map<Part, Vector3f> pivots() {
        Map<Part, Vector3f> out = new HashMap<>();
        for (Part p : Part.values()) {
            Bone b = mains.get(p);
            out.put(p, b == null ? p.pivot : b.pivot);
        }
        return out;
    }

    private ModelPart root(boolean animated) {
        cubes = 0;
        Map<Part, Map<String, ModelPart>> inside = new HashMap<>();
        for (Part p : Part.values()) {
            Bone b = mains.get(p);
            Vector3f pivot = b == null ? p.pivot : b.pivot;
            Map<String, ModelPart> children = new HashMap<>();
            if (b != null) {
                children.put("model", bone(b, pivot));
            }
            if (p == Part.BODY) {
                for (int i = 0; i < loose.size(); i++) {
                    children.put("loose" + i, bone(loose.get(i), pivot));
                }
            }
            inside.put(p, children);
        }
        return new ModelPart(List.of(), ModelParts.vanilla(inside, animated ? null : pivots()));
    }

    private ModelPart bone(Bone b, Vector3f parentPivot) {
        List<ModelPart.Cube> own = new ArrayList<>();
        Map<String, ModelPart> children = new HashMap<>();
        boolean mirror = flag(b.json, "mirror", false);
        float inflate = number(b.json, "inflate", 0);
        if (b.json.has("cubes")) {
            for (JsonElement el : b.json.getAsJsonArray("cubes")) {
                if (++cubes > MAX_CUBES) {
                    throw new IllegalArgumentException("more than " + MAX_CUBES + " cubes");
                }
                JsonObject c = el.getAsJsonObject();
                if (c.has("rotation")) {
                    Vector3f origin = vector(c, "origin");
                    Vector3f pivot = position(c.has("pivot") ? vector(c, "pivot") : origin.add(vector(c, "size").mul(0.5F), new Vector3f()));
                    ModelPart turned = new ModelPart(List.of(cube(c, pivot, mirror, inflate)), Map.of());
                    ModelParts.pose(turned, pose(pivot, b.pivot, vector(c, "rotation")));
                    children.put("cube" + children.size(), turned);
                } else {
                    own.add(cube(c, b.pivot, mirror, inflate));
                }
            }
        }
        for (Bone child : b.children) {
            children.put("bone" + children.size(), bone(child, b.pivot));
        }
        ModelPart part = new ModelPart(own, children);
        ModelParts.pose(part, pose(b.pivot, parentPivot, vector(b.json, b.json.has("rotation") ? "rotation" : "bind_pose_rotation")));
        return part;
    }

    private static PartPose pose(Vector3f pivot, Vector3f parent, Vector3f degrees) {
        return PartPose.offsetAndRotation(pivot.x - parent.x, pivot.y - parent.y, pivot.z - parent.z,
                (float) Math.toRadians(degrees.x), (float) Math.toRadians(degrees.y), (float) Math.toRadians(degrees.z));
    }

    /** u0, v0, u1, v1 of one side in pixels. */
    private record Face(float u0, float v0, float u1, float v1) {
        Face flipped() {
            return new Face(u1, v0, u0, v1);
        }
    }

    private ModelPart.Cube cube(JsonObject c, Vector3f pivot, boolean boneMirror, float boneInflate) {
        Vector3f origin = vector(c, "origin");
        Vector3f size = vector(c, "size");
        float grow = number(c, "inflate", boneInflate);
        Map<Direction, Face> faces = faces(c, size, flag(c, "mirror", boneMirror));
        Set<Direction> sides = faces.isEmpty() ? Set.of() : EnumSet.copyOf(faces.keySet());
        ModelPart.Cube cube = new ModelPart.Cube(0, 0, origin.x - pivot.x, 24 - origin.y - size.y - pivot.y, origin.z - pivot.z,
                size.x, size.y, size.z, grow, grow, grow, false, 64, 64, sides);
        int i = 0;
        for (Direction d : new Direction[] {Direction.DOWN, Direction.UP, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH}) {
            Face f = faces.get(d);
            if (f == null) {
                continue;
            }
            ModelPart.Vertex[] v = cube.polygons[i].vertices();
            cube.polygons[i] = new ModelPart.Polygon(new ModelPart.Vertex[] {
                    v[0].remap(f.u1 / texW, f.v0 / texH), v[1].remap(f.u0 / texW, f.v0 / texH),
                    v[2].remap(f.u0 / texW, f.v1 / texH), v[3].remap(f.u1 / texW, f.v1 / texH)}, cube.polygons[i].normal());
            i++;
        }
        return cube;
    }

    /** Sides named as in the Java model, whose y axis points down and whose west is the player's right. */
    private static Map<Direction, Face> faces(JsonObject c, Vector3f size, boolean mirror) {
        Map<Direction, Face> out = new HashMap<>();
        JsonElement uv = c.get("uv");
        if (uv != null && uv.isJsonObject()) {
            JsonObject o = uv.getAsJsonObject();
            face(out, o, "up", Direction.DOWN, size.x, size.z);
            face(out, o, "down", Direction.UP, size.x, size.z);
            face(out, o, "east", Direction.WEST, size.z, size.y);
            face(out, o, "north", Direction.NORTH, size.x, size.y);
            face(out, o, "west", Direction.EAST, size.z, size.y);
            face(out, o, "south", Direction.SOUTH, size.x, size.y);
            return out;
        }
        float u = uv == null ? 0 : uv.getAsJsonArray().get(0).getAsFloat();
        float v = uv == null ? 0 : uv.getAsJsonArray().get(1).getAsFloat();
        float w = (float) Math.floor(size.x);
        float h = (float) Math.floor(size.y);
        float d = (float) Math.floor(size.z);
        Face right = new Face(u, v + d, u + d, v + d + h);
        Face left = new Face(u + d + w, v + d, u + d + w + d, v + d + h);
        out.put(Direction.DOWN, new Face(u + d, v, u + d + w, v + d));
        out.put(Direction.UP, new Face(u + d + w, v + d, u + d + w + w, v));
        out.put(Direction.WEST, mirror ? left : right);
        out.put(Direction.NORTH, new Face(u + d, v + d, u + d + w, v + d + h));
        out.put(Direction.EAST, mirror ? right : left);
        out.put(Direction.SOUTH, new Face(u + d + w + d, v + d, u + d + w + d + w, v + d + h));
        if (mirror) {
            out.replaceAll((side, f) -> f.flipped());
        }
        return out;
    }

    private static void face(Map<Direction, Face> out, JsonObject uv, String key, Direction side, float w, float h) {
        if (!uv.has(key)) {
            return;
        }
        JsonObject f = uv.getAsJsonObject(key);
        JsonArray at = f.getAsJsonArray("uv");
        float u = at.get(0).getAsFloat();
        float v = at.get(1).getAsFloat();
        if (f.has("uv_size")) {
            JsonArray s = f.getAsJsonArray("uv_size");
            w = s.get(0).getAsFloat();
            h = s.get(1).getAsFloat();
        }
        out.put(side, new Face(u, v, u + w, v + h));
    }

    /** Bedrock counts y up from the feet, the Java model down from the neck. */
    private static Vector3f position(Vector3f v) {
        return new Vector3f(v.x, 24 - v.y, v.z);
    }

    private static Vector3f vector(JsonObject o, String key) {
        if (!o.has(key) || !o.get(key).isJsonArray()) {
            return new Vector3f();
        }
        JsonArray a = o.getAsJsonArray(key);
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static float number(JsonObject o, String key, float otherwise) {
        return o != null && o.has(key) ? o.get(key).getAsFloat() : otherwise;
    }

    private static boolean flag(JsonObject o, String key, boolean otherwise) {
        return o.has(key) ? o.get(key).getAsBoolean() : otherwise;
    }
}
