package dev.cleansky.features.dungeons.terminals;

import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** One offline practice terminal, 1:1 port of the reference mod's TerminalSimulation. */
final class TerminalSimulation {
    private static final List<DyeColor> CYCLE = TerminalLogic.RUBIX_ORDER;
    private static final String[] SELECT_COLORS = {"RED", "BLUE", "GREEN", "YELLOW", "PURPLE"};

    final TerminalLogic.Type type;
    final TerminalLogic.Match match;
    final String name;
    final String title;
    final List<Integer> slots;
    private final Random random = new Random();
    private final Map<Integer, TerminalLogic.Cell> state = new LinkedHashMap<>();
    private DyeColor goal;
    private Long startedAt;
    private Long finishedAt;
    int acceptedClicks;
    private int row = 1;
    private int movingColumn = 1;
    private int direction = 1;
    private int targetColumn;
    private int delay = 10;

    TerminalSimulation(TerminalLogic.Type type) {
        this.type = type;
        this.name = switch (type) {
            case PANES -> "Panes";
            case RUBIX -> "Rubix";
            case NUMBERS -> "Numbers";
            case STARTS_WITH -> "Starts With";
            case SELECT_ALL -> "Select All";
            case MELODY -> "Melody";
        };
        String arg = switch (type) {
            case STARTS_WITH -> "C";
            case SELECT_ALL -> SELECT_COLORS[random.nextInt(SELECT_COLORS.length)];
            default -> null;
        };
        this.match = new TerminalLogic.Match(type, arg);
        this.title = switch (type) {
            case PANES -> "Correct all the panes!";
            case RUBIX -> "Change all to same color!";
            case NUMBERS -> "Click in order!";
            case STARTS_WITH -> "What starts with: '" + arg + "'?";
            case SELECT_ALL -> "Select all the " + arg + " items!";
            case MELODY -> "Click the button on time!";
        };
        this.slots = type.visibleSlots(6);
        this.targetColumn = 1 + random.nextInt(5);
        List<Integer> numbers = new ArrayList<>();
        for (int i = 1; i <= slots.size(); i++) {
            numbers.add(i);
        }
        Collections.shuffle(numbers, random);
        String[][] targets = {{"carrot", "Carrot"}, {"coal", "Coal"}, {"cobblestone", "Cobblestone"}, {"cookie", "Cookie"}};
        String[][] others = {{"apple", "Apple"}, {"iron_ingot", "Iron Ingot"}, {"diamond", "Diamond"}, {"emerald", "Emerald"}};
        for (int i = 0; i < slots.size(); i++) {
            int slot = slots.get(i);
            TerminalLogic.Cell cell = switch (type) {
                case PANES -> pane(slot, i != 0 && (i == slots.size() - 1 || random.nextInt(4) != 0) ? DyeColor.RED : DyeColor.LIME);
                case RUBIX -> pane(slot, CYCLE.get(random.nextInt(CYCLE.size())));
                case NUMBERS -> new TerminalLogic.Cell(slot, "red_stained_glass_pane", "", numbers.get(i), false, false, DyeColor.RED);
                case STARTS_WITH -> {
                    String[] item = (i != 0 && random.nextInt(3) != 0 ? others : targets)[random.nextInt(4)];
                    yield new TerminalLogic.Cell(slot, item[0], item[1], 1, false, false, null);
                }
                case SELECT_ALL -> {
                    String selected;
                    if (i != 0 && random.nextInt(3) != 0) {
                        List<String> rest = new ArrayList<>(List.of(SELECT_COLORS));
                        rest.remove(arg);
                        selected = rest.get(random.nextInt(rest.size()));
                    } else {
                        selected = arg;
                    }
                    String[] materials = {"wool", "terracotta", "stained_glass", "dye"};
                    String material = materials[random.nextInt(materials.length)];
                    StringBuilder display = new StringBuilder();
                    for (String w : (selected.toLowerCase(Locale.ROOT) + " " + material.replace('_', ' ')).split(" ")) {
                        if (!w.isEmpty()) {
                            if (!display.isEmpty()) {
                                display.append(' ');
                            }
                            display.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
                        }
                    }
                    yield new TerminalLogic.Cell(slot, selected.toLowerCase(Locale.ROOT) + "_" + material, display.toString(), 1, false, false, null);
                }
                case MELODY -> pane(slot, DyeColor.BLACK);
            };
            state.put(slot, cell);
        }
        if (type == TerminalLogic.Type.RUBIX) {
            if (state.values().stream().map(TerminalLogic.Cell::paneColor).distinct().count() == 1) {
                DyeColor last = state.get(slots.get(slots.size() - 1)).paneColor();
                DyeColor other = CYCLE.stream().filter(c -> c != last).findFirst().orElseThrow();
                state.put(slots.get(0), pane(slots.get(0), other));
            }
            goal = TerminalLogic.resolve(match, cells(), null, 4).rubixGoal();
        }
        if (type == TerminalLogic.Type.MELODY) {
            refreshMelody();
        }
    }

    List<TerminalLogic.Cell> cells() {
        return new ArrayList<>(state.values());
    }

    boolean complete() {
        return finishedAt != null;
    }

    List<Integer> solution() {
        return TerminalLogic.resolve(match, cells(), goal, 4).clicks();
    }

    double elapsedSeconds(long nowNanos) {
        if (startedAt == null) {
            return 0.0;
        }
        return Math.max((finishedAt != null ? finishedAt : nowNanos) - startedAt, 0L) / 1.0E9;
    }

    void tick() {
        if (type != TerminalLogic.Type.MELODY || complete()) {
            return;
        }
        if (delay > 0) {
            delay--;
        } else {
            movingColumn += direction;
            if (movingColumn == 1 || movingColumn == 5) {
                direction *= -1;
            }
            delay = 10;
            refreshMelody();
        }
    }

    boolean click(int slot, int button, long nowNanos) {
        if (complete() || button < 0 || button >= 2 || !state.containsKey(slot)) {
            return false;
        }
        TerminalLogic.Cell current = state.get(slot);
        boolean valid = switch (type) {
            case NUMBERS -> !solution().isEmpty() && solution().get(0) == slot;
            case MELODY -> {
                TerminalLogic.Melody m = TerminalLogic.melodyState(cells(), 4);
                yield m.aligned() && m.buttonSlot() != null && m.buttonSlot() == slot;
            }
            default -> solution().contains(slot);
        };
        if (!valid) {
            return false;
        }
        if (startedAt == null) {
            startedAt = nowNanos;
        }
        acceptedClicks++;
        switch (type) {
            case PANES, NUMBERS -> state.put(slot, new TerminalLogic.Cell(slot, current.itemId(), current.displayName(),
                    current.count(), current.hasGlint(), current.allowsGlint(), DyeColor.LIME));
            case RUBIX -> state.put(slot, pane(slot, CYCLE.get(Math.floorMod(CYCLE.indexOf(current.paneColor()) + (button == 1 ? -1 : 1), CYCLE.size()))));
            case STARTS_WITH, SELECT_ALL -> state.put(slot, new TerminalLogic.Cell(slot, current.itemId(), current.displayName(),
                    current.count(), true, current.allowsGlint(), current.paneColor()));
            case MELODY -> {
                row++;
                targetColumn = 1 + random.nextInt(5);
                delay = 10;
                refreshMelody();
            }
        }
        if ((type == TerminalLogic.Type.MELODY && row > 4) || (type != TerminalLogic.Type.MELODY && solution().isEmpty())) {
            finishedAt = nowNanos;
        }
        return true;
    }

    private void refreshMelody() {
        for (int slot : slots) {
            DyeColor color = slot == targetColumn ? DyeColor.MAGENTA
                    : (row <= 4 && slot == row * 9 + movingColumn ? DyeColor.LIME : DyeColor.BLACK);
            state.put(slot, pane(slot, color));
        }
    }

    private static TerminalLogic.Cell pane(int slot, DyeColor color) {
        return new TerminalLogic.Cell(slot, color.name().toLowerCase(Locale.ROOT) + "_stained_glass_pane", "", 1, false, false, color);
    }
}
