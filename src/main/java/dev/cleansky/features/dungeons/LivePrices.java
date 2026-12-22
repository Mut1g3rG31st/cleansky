package dev.cleansky.features.dungeons;

import com.google.gson.stream.JsonReader;
import dev.cleansky.net.HypixelApi;

import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live prices for {@link CroesusHelper} (user request, <b>not in the original</b>). Loads Hypixel's public price lists
 * through {@link HypixelApi}: no API key, no name, nothing about you or your chests is sent; always the whole list.
 * <ul>
 *   <li><b>Bazaar</b> (instant sell, about 0.5 MB): at most once a minute while a Croesus menu is open.</li>
 *   <li><b>Auction house</b> (lowest BIN, about 50 MB in some 45 pages): only if a chest holds an item the bazaar
 *       doesn't have, at most every ten minutes.</li>
 * </ul>
 * Auctions are matched by item name (reforge and stars cut off), not by the packed item data. If a download fails, the
 * last prices stay and it's tried again after a minute. All parsing runs off the game thread.
 */
final class LivePrices {
    private static final long BAZAAR_MS = 60_000;
    private static final long AUCTION_MS = 600_000;
    private static final long RETRY_MS = 60_000;
    private static final int LANES = 4;
    private static final Pattern PET = Pattern.compile("^\\[Lvl \\d+] (.+)$");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private static final AtomicBoolean BAZAAR_BUSY = new AtomicBoolean();
    private static final AtomicBoolean AUCTION_BUSY = new AtomicBoolean();
    private static volatile Map<String, Double> bazaar = Map.of();
    private static volatile Map<String, Double> auctions = Map.of();
    private static volatile long bazaarTime;
    private static volatile long auctionTime;
    private static volatile long bazaarNext;
    private static volatile long auctionNext;

    private LivePrices() {}

    /** Live price, or null if not loaded or not on sale. */
    static Double get(String id) {
        Double p = bazaar.get(id);
        return p != null ? p : auctions.get(id);
    }

    static boolean bazaarLoaded() {
        return bazaarTime != 0;
    }

    static boolean inBazaar(String id) {
        return bazaar.containsKey(id);
    }

    /** For the panel: "BZ 20:41 AH 20:39". */
    static String status() {
        return "BZ " + state(bazaarTime, BAZAAR_BUSY) + (auctionTime == 0 && !AUCTION_BUSY.get() ? "" : "  AH " + state(auctionTime, AUCTION_BUSY));
    }

    private static String state(long time, AtomicBoolean busy) {
        return time != 0 ? TIME.format(Instant.ofEpochMilli(time)) : busy.get() ? "loading..." : "offline";
    }

    static void refreshBazaar() {
        long now = System.currentTimeMillis();
        if (now < bazaarNext || !BAZAAR_BUSY.compareAndSet(false, true)) {
            return;
        }
        HypixelApi.bazaar(in -> {
            Map<String, Double> map = new HashMap<>();
            long updated = readBazaar(in, map);
            if (map.isEmpty()) {
                throw new IOException("empty");
            }
            bazaar = map;
            bazaarTime = updated;
            bazaarNext = System.currentTimeMillis() + BAZAAR_MS;
            BAZAAR_BUSY.set(false);
        }, status -> {
            bazaarNext = System.currentTimeMillis() + RETRY_MS;
            BAZAAR_BUSY.set(false);
        });
    }

    /** @param names item name in lower case to SkyBlock id */
    static void refreshAuctions(Map<String, String> names) {
        if (System.currentTimeMillis() < auctionNext || !AUCTION_BUSY.compareAndSet(false, true)) {
            return;
        }
        Map<String, Double> map = new ConcurrentHashMap<>();
        HypixelApi.auctions(0, in -> {
            int pages = readAuctions(in, names, map);
            AtomicInteger next = new AtomicInteger(1);
            AtomicInteger open = new AtomicInteger(LANES);
            AtomicBoolean failed = new AtomicBoolean();
            for (int i = 0; i < LANES; i++) {
                lane(next, pages, open, failed, names, map);
            }
        }, status -> auctionsDone(null));
    }

    /** One of the parallel downloads: takes the next page until none is left. */
    private static void lane(AtomicInteger next, int pages, AtomicInteger open, AtomicBoolean failed,
                             Map<String, String> names, Map<String, Double> map) {
        int page = failed.get() ? pages : next.getAndIncrement();
        if (page >= pages) {
            if (open.decrementAndGet() == 0) {
                auctionsDone(failed.get() ? null : map);
            }
            return;
        }
        HypixelApi.auctions(page, in -> {
            readAuctions(in, names, map);
            lane(next, pages, open, failed, names, map);
        }, status -> {
            // 404: the list got shorter meanwhile. Anything else: a page is missing, its lowest prices would be wrong.
            if (status != 404) {
                failed.set(true);
            }
            lane(next, pages, open, failed, names, map);
        });
    }

    private static void auctionsDone(Map<String, Double> map) {
        long now = System.currentTimeMillis();
        if (map != null && !map.isEmpty()) {
            auctions = map;
            auctionTime = now;
            auctionNext = now + AUCTION_MS;
        } else {
            auctionNext = now + RETRY_MS;
        }
        AUCTION_BUSY.set(false);
    }

    // ---- reading ----

    private static long readBazaar(Reader in, Map<String, Double> out) throws IOException {
        long updated = System.currentTimeMillis();
        JsonReader r = new JsonReader(in);
        r.beginObject();
        while (r.hasNext()) {
            String key = r.nextName();
            if (key.equals("lastUpdated")) {
                updated = r.nextLong();
            } else if (key.equals("products")) {
                r.beginObject();
                while (r.hasNext()) {
                    String id = r.nextName();
                    r.beginObject();
                    while (r.hasNext()) {
                        if (!r.nextName().equals("quick_status")) {
                            r.skipValue();
                            continue;
                        }
                        r.beginObject();
                        while (r.hasNext()) {
                            if (r.nextName().equals("sellPrice")) {
                                out.put(id, r.nextDouble());
                            } else {
                                r.skipValue();
                            }
                        }
                        r.endObject();
                    }
                    r.endObject();
                }
                r.endObject();
            } else {
                r.skipValue();
            }
        }
        r.endObject();
        return updated;
    }

    /** Adds the page's lowest BINs, returns the number of pages. */
    private static int readAuctions(Reader in, Map<String, String> names, Map<String, Double> out) throws IOException {
        int pages = 0;
        JsonReader r = new JsonReader(in);
        r.beginObject();
        while (r.hasNext()) {
            String key = r.nextName();
            if (key.equals("totalPages")) {
                pages = r.nextInt();
            } else if (key.equals("auctions")) {
                r.beginArray();
                while (r.hasNext()) {
                    readAuction(r, names, out);
                }
                r.endArray();
            } else {
                r.skipValue();
            }
        }
        r.endObject();
        return pages;
    }

    private static void readAuction(JsonReader r, Map<String, String> names, Map<String, Double> out) throws IOException {
        String name = "";
        String tier = "";
        double price = 0;
        boolean bin = false;
        boolean claimed = false;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "item_name" -> name = r.nextString();
                case "tier" -> tier = r.nextString();
                case "starting_bid" -> price = r.nextDouble();
                case "bin" -> bin = r.nextBoolean();
                case "claimed" -> claimed = r.nextBoolean();
                default -> r.skipValue();
            }
        }
        r.endObject();
        String id = bin && !claimed ? id(name, tier, names) : null;
        if (id != null) {
            out.merge(id, price, Math::min);
        }
    }

    /** "Ancient Necron's Chestplate \u272a\u272a" -> POWER_WITHER_CHESTPLATE: longest end of the name that is a known item. */
    private static String id(String name, String tier, Map<String, String> names) {
        Matcher pet = PET.matcher(name);
        if (pet.matches()) {
            return "PET_" + pet.group(1).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "").trim().replace(' ', '_') + "_" + tier;
        }
        String rest = name.replaceAll("[^A-Za-z0-9'\\- ]", "").trim().replaceAll(" +", " ").toLowerCase(Locale.ROOT);
        if (rest.endsWith(" dye")) {
            return "DYE_" + rest.substring(0, rest.length() - 4).toUpperCase(Locale.ROOT).replace("'", "").replace(' ', '_');
        }
        while (true) {
            String id = names.get(rest);
            int space = rest.indexOf(' ');
            if (id != null || space < 0) {
                return id;
            }
            rest = rest.substring(space + 1);
        }
    }
}
