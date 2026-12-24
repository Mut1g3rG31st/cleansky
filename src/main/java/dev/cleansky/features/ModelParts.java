package dev.cleansky.features;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What {@link BedrockModel} and {@link GlbModel} share: the six moving parts of a player and the model that animates them. */
final class ModelParts {
    private ModelParts() {}

    /** Name in the vanilla model, its pivot there, and the names it can have in a Bedrock file. */
    enum Part {
        HEAD("head", 0, 0, "head"), BODY("body", 0, 0, "body", "torso", "chest", "upperbody"),
        RIGHT_ARM("right_arm", -5, 2, "rightarm", "armright", "rarm"), LEFT_ARM("left_arm", 5, 2, "leftarm", "armleft", "larm"),
        RIGHT_LEG("right_leg", -1.9F, 12, "rightleg", "legright", "rleg"), LEFT_LEG("left_leg", 1.9F, 12, "leftleg", "legleft", "lleg");

        final String vanilla;
        final Vector3f pivot;
        final Set<String> names;

        Part(String vanilla, float x, float y, String... names) {
            this.vanilla = vanilla;
            this.pivot = new Vector3f(x, y, 0);
            this.names = Set.of(names);
        }
    }

    /**
     * The six parts with everything the vanilla player model asks for.
     * @param inside what hangs on each part @param pivots where the parts are, null = where vanilla has them
     */
    static Map<String, ModelPart> vanilla(Map<Part, Map<String, ModelPart>> inside, Map<Part, Vector3f> pivots) {
        Map<String, ModelPart> parts = new HashMap<>();
        for (Part p : Part.values()) {
            Map<String, ModelPart> children = new HashMap<>(inside.getOrDefault(p, Map.of()));
            switch (p) {
                case HEAD -> children.put("hat", empty(Map.of()));
                case BODY -> children.put("jacket", empty(Map.of()));
                case RIGHT_ARM -> children.put("right_sleeve", empty(Map.of()));
                case LEFT_ARM -> children.put("left_sleeve", empty(Map.of()));
                case RIGHT_LEG -> children.put("right_pants", empty(Map.of()));
                case LEFT_LEG -> children.put("left_pants", empty(Map.of()));
            }
            ModelPart part = empty(children);
            Vector3f at = pivots == null ? p.pivot : pivots.get(p);
            pose(part, PartPose.offset(at.x, at.y, at.z));
            parts.put(p.vanilla, part);
        }
        return parts;
    }

    /** With one invisible cube, because vanilla picks a random cube of each part for stuck arrows. */
    static ModelPart empty(Map<String, ModelPart> children) {
        return new ModelPart(List.of(new ModelPart.Cube(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, 64, 64, Set.of())), children);
    }

    static void pose(ModelPart part, PartPose pose) {
        part.setInitialPose(pose);
        part.loadPose(pose);
    }

    /** Vanilla's animations run on vanilla's pivots; afterwards each part moves to where the file has it. */
    static final class Player extends PlayerModel {
        private final Map<Part, Vector3f> pivots;

        Player(ModelPart root, Map<Part, Vector3f> pivots) {
            super(root, false);
            this.pivots = pivots;
        }

        @Override
        public void setupAnim(AvatarRenderState state) {
            super.setupAnim(state);
            for (Part p : Part.values()) {
                Vector3f to = pivots.get(p);
                ModelPart part = root.getChild(p.vanilla);
                part.x += to.x - p.pivot.x;
                part.y += to.y - p.pivot.y;
                part.z += to.z - p.pivot.z;
            }
        }
    }
}
