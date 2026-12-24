package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * What the own features remember (waypoints, routes, alarms, found souls, statistics ...): plain fields, saved as JSON in
 * {@code config/cleansky-extras.json} by {@link Config}. Call {@link #changed()} after changing something.
 */
public final class Extras {
    public static final class Point {
        public String name = "";
        public int x;
        public int y;
        public int z;

        public Point() {}

        public Point(String name, int x, int y, int z) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static final class Alarm {
        public String text = "";
        public String banner = "";
    }

    public static final class Minion {
        public String name = "";
        public String where = "";
        /** Value left inside and when. */
        public double left;
        public long at;
        public double perDay;
        public boolean full;
    }

    public static final class Ghost {
        /** x, y, z relative to the arena centre, one triple per tick. */
        public float[] path = {};
        /** Ticks at which a block was reached. */
        public int[] points = {};
        public String setup = "";
    }

    public Map<String, List<Point>> waypoints = new TreeMap<>();
    public Map<String, List<Point>> routes = new TreeMap<>();
    public List<Alarm> alarms = new ArrayList<>();
    /** "Apple|soul:Hub" -> "x,y,z" */
    public Map<String, TreeSet<String>> found = new HashMap<>();
    /** "Apple|name" -> found */
    public Map<String, Boolean> rabbits = new TreeMap<>();
    public Map<String, Long> eggs = new HashMap<>();
    /** "Apple|name" -> kills in this tier, needed, kills in total, needed */
    public Map<String, double[]> bestiary = new TreeMap<>();
    /** "Apple|name" -> bronze, silver, gold, diamond */
    public Map<String, int[]> trophy = new TreeMap<>();
    public Map<String, Double> sacks = new HashMap<>();
    public Map<String, Minion> minions = new TreeMap<>();
    public Map<String, Long> daily = new HashMap<>();
    public Map<String, Integer> counts = new TreeMap<>();
    public Map<String, Long> achievements = new TreeMap<>();
    public Ghost ghost = new Ghost();
    public String plan = "";
    public int planAmount = 1;
    /** Last seen in the tab list: "Catacombs", "Mage" ... -> level with fraction */
    public Map<String, Double> levels = new TreeMap<>();

    private static final Pattern PROFILE = Pattern.compile("^Profile: (\\w+)");
    private static Extras instance;
    private static boolean dirty;
    private static int ticks;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 400 == 0) {
                save();
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> save());
    }

    public static Extras get() {
        if (instance == null) {
            instance = Config.loadExtras();
        }
        return instance;
    }

    public static void changed() {
        dirty = true;
    }

    private static void save() {
        if (dirty) {
            dirty = false;
            Config.saveExtras(get());
        }
    }

    /** "Apple|": in front of everything that belongs to one SkyBlock profile. */
    public static String profile() {
        String p = TabList.find(PROFILE);
        return (p == null ? "" : p) + "|";
    }

    public static int count(String what, int add) {
        changed();
        return get().counts.merge(what, add, Integer::sum);
    }
}
