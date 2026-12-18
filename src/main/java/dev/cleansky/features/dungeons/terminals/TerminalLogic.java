package dev.cleansky.features.dungeons.terminals;

import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Terminal detection and solving, port of the reference mod's JynTerminalType + JynTerminalLogic +
 * MelodyState (same titles, slot grids, rubix colour order and click counting).
 */
final class TerminalLogic {
    enum Type {
        PANES(36, 3, 5, 1, 2), RUBIX(36, 3, 3, 1, 3), NUMBERS(27, 2, 7, 1, 1),
        STARTS_WITH(36, 3, 7, 1, 1), SELECT_ALL(45, 4, 7, 1, 1), MELODY(45, 5, 7, 0, 1);

        final int contentSlots;
        final int rows;
        final int columns;
        final int startRow;
        final int startColumn;

        Type(int contentSlots, int rows, int columns, int startRow, int startColumn) {
            this.contentSlots = contentSlots;
            this.rows = rows;
            this.columns = columns;
            this.startRow = startRow;
            this.startColumn = startColumn;
        }

        /** TerminalGrid.visibleSlots for this type in a container with the given rows. */
        List<Integer> visibleSlots(int containerRows) {
            int r = (this == STARTS_WITH || this == SELECT_ALL) ? Math.max(containerRows - 2, 1) : rows;
            List<Integer> out = new ArrayList<>();
            for (int row = 0; row < r; row++) {
                for (int c = 0; c < columns; c++) {
                    out.add((startRow + row) * 9 + startColumn + c);
                }
            }
            return out;
        }
    }

    record Match(Type type, String argument) {}

    record Cell(int index, String itemId, String displayName, int count, boolean hasGlint, boolean allowsGlint, DyeColor paneColor) {}

    record Resolution(List<Integer> clicks, DyeColor rubixGoal) {}

    record Melody(Integer targetSlot, Integer movingSlot, Integer buttonSlot, boolean aligned, int laneCount) {
        Integer nextButtonSlot() {
            return buttonSlot != null && buttonSlot / 9 < laneCount ? buttonSlot + 9 : null;
        }

        String colorForSlot(int slot) {
            if (targetSlot != null && slot == targetSlot) {
                return "#AA00AA";
            }
            if (movingSlot != null && slot == movingSlot) {
                return "#FF55FF";
            }
            if (buttonSlot != null && slot == buttonSlot) {
                return aligned ? "#55FF55" : "#FF5555";
            }
            return null;
        }
    }

    private static final Pattern STARTS_WITH = Pattern.compile("^What starts with: ['\"](\\w)['\"]\\?$");
    private static final Pattern SELECT_ALL = Pattern.compile("^Select all the [\"]?([\\w ]+?)[\"]? items!$");
    static final List<DyeColor> RUBIX_ORDER = List.of(DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.GREEN, DyeColor.BLUE, DyeColor.RED);

    private TerminalLogic() {}

    static Match detect(String title) {
        switch (title) {
            case "Correct all the panes!" -> {
                return new Match(Type.PANES, null);
            }
            case "Change all to same color!" -> {
                return new Match(Type.RUBIX, null);
            }
            case "Click in order!" -> {
                return new Match(Type.NUMBERS, null);
            }
            case "Click the button on time!" -> {
                return new Match(Type.MELODY, null);
            }
            default -> {
            }
        }
        Matcher m = STARTS_WITH.matcher(title);
        if (m.matches()) {
            return new Match(Type.STARTS_WITH, m.group(1));
        }
        m = SELECT_ALL.matcher(title);
        if (m.matches()) {
            return new Match(Type.SELECT_ALL, m.group(1));
        }
        return null;
    }

    static Resolution resolve(Match match, List<Cell> cells, DyeColor lockedRubixGoal, int melodyLaneCount) {
        String arg = match.argument() == null ? "" : match.argument();
        return switch (match.type()) {
            case PANES -> new Resolution(cells.stream().filter(c -> c.paneColor() == DyeColor.RED).map(Cell::index).toList(), null);
            case NUMBERS -> new Resolution(cells.stream().filter(c -> c.paneColor() == DyeColor.RED)
                    .sorted(Comparator.comparingInt(Cell::count)).map(Cell::index).toList(), null);
            case STARTS_WITH -> new Resolution(cells.stream()
                    .filter(c -> startsWithIgnoreCase(c.displayName(), arg) && (!c.hasGlint() || c.allowsGlint()))
                    .map(Cell::index).toList(), null);
            case SELECT_ALL -> new Resolution(resolveSelectAll(cells, arg), null);
            case MELODY -> {
                Melody s = melodyState(cells, melodyLaneCount);
                List<Integer> l = new ArrayList<>();
                if (s.movingSlot() != null) {
                    l.add(s.movingSlot());
                }
                if (s.targetSlot() != null) {
                    l.add(s.targetSlot());
                }
                if (s.buttonSlot() != null && s.aligned()) {
                    l.add(s.buttonSlot());
                }
                yield new Resolution(l, null);
            }
            case RUBIX -> resolveRubix(cells, lockedRubixGoal);
        };
    }

    private static boolean startsWithIgnoreCase(String s, String prefix) {
        return s.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private static List<Integer> resolveSelectAll(List<Cell> cells, String rawColor) {
        DyeColor color = selectAllColor(rawColor);
        if (color == null) {
            return List.of();
        }
        Set<String> prefixes = switch (color) {
            case BLACK -> Set.of("black", "ink");
            case BLUE -> Set.of("blue", "lapis");
            case BROWN -> Set.of("brown", "cocoa");
            case WHITE -> Set.of("white", "bone", "wool");
            case GREEN -> Set.of("green", "cactus");
            case RED -> Set.of("red", "rose");
            case YELLOW -> Set.of("yellow", "dandelion");
            case LIGHT_GRAY -> Set.of("silver", "light gray");
            default -> Set.of(color.name().toLowerCase(Locale.ROOT).replace('_', ' '));
        };
        List<Integer> out = new ArrayList<>();
        for (Cell c : cells) {
            if (c.paneColor() != DyeColor.BLACK && !c.hasGlint()
                    && prefixes.stream().anyMatch(p -> startsWithIgnoreCase(c.displayName(), p))) {
                out.add(c.index());
            }
        }
        return out;
    }

    static DyeColor selectAllColor(String rawColor) {
        String colorName = rawColor.trim().replaceAll("(?i)SILVER", "LIGHT GRAY");
        for (DyeColor d : DyeColor.values()) {
            if (d.name().replace('_', ' ').equalsIgnoreCase(colorName)) {
                return d;
            }
        }
        return null;
    }

    static Melody melodyState(List<Cell> cells, int laneCount) {
        Integer target = null;
        for (Cell c : cells) {
            int col = c.index() % 9;
            if (c.index() / 9 == 0 && col >= 1 && col < 6 && c.paneColor() == DyeColor.MAGENTA) {
                target = c.index();
                break;
            }
        }
        Integer moving = null;
        for (int i = cells.size() - 1; i >= 0; i--) {
            Cell c = cells.get(i);
            int row = c.index() / 9;
            int col = c.index() % 9;
            if (row >= 1 && row <= laneCount && col >= 1 && col < 6 && c.paneColor() == DyeColor.LIME) {
                moving = c.index();
                break;
            }
        }
        Integer button = moving == null ? null : moving / 9 * 9 + 7;
        return new Melody(target, moving, button, target != null && moving != null && target % 9 == moving % 9, laneCount);
    }

    private static Resolution resolveRubix(List<Cell> cells, DyeColor lockedGoal) {
        List<int[]> panes = new ArrayList<>();
        for (Cell c : cells) {
            if (c.paneColor() != null && c.paneColor() != DyeColor.BLACK) {
                panes.add(new int[] {c.index(), c.paneColor().ordinal()});
            }
        }
        DyeColor goal = lockedGoal;
        if (goal == null) {
            int best = Integer.MAX_VALUE;
            for (DyeColor candidate : RUBIX_ORDER) {
                int v = realClickCount(clicksFor(candidate, panes));
                if (v < best) {
                    best = v;
                    goal = candidate;
                }
            }
            if (goal == null) {
                return new Resolution(List.of(), null);
            }
        }
        return new Resolution(clicksFor(goal, panes), goal);
    }

    private static List<Integer> clicksFor(DyeColor goal, List<int[]> panes) {
        int goalIndex = RUBIX_ORDER.indexOf(goal);
        List<Integer> out = new ArrayList<>();
        for (int[] p : panes) {
            int colorIndex = RUBIX_ORDER.indexOf(DyeColor.values()[p[1]]);
            if (colorIndex < 0) {
                continue;
            }
            int d = colorIndex > goalIndex ? goalIndex + RUBIX_ORDER.size() - colorIndex : goalIndex - colorIndex;
            for (int i = 0; i < d; i++) {
                out.add(p[0]);
            }
        }
        return out;
    }

    private static int realClickCount(List<Integer> clicks) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (int c : clicks) {
            counts.merge(c, 1, Integer::sum);
        }
        int sum = 0;
        for (int n : counts.values()) {
            sum += n >= 3 ? 5 - n : n;
        }
        return sum;
    }
}
