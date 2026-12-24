package dev.cleansky.features.prices;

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
 * Live prices for the Croesus helper and the item prices ({@link ItemPrices}) (user request, <b>not in the original</b>). Loads Hypixel's public price lists
 * through {@link HypixelApi}: no API key, no name, nothing about you or your chests is sent; always the whole list.
 * <ul>
 *   <li><b>Bazaar</b> (instant buy and sell, about 0.5 MB): at most once a minute, only while a Croesus menu is open or
 *       a price is being shown.</li>
 *   <li><b>Auction house</b> (lowest BIN, about 50 MB in some 45 pages): only if an item is shown that the
 *       bazaar doesn't have, at most every ten minutes.</li>
 * </ul>
 * Auctions are matched by item name (reforge and stars cut off), not by the packed item data. If a download fails, the
 * last prices stay and it's tried again after a minute. All parsing runs off the game thread.
 */
public final class LivePrices {
    private static final long BAZAAR_MS = 60_000;
    private static final long AUCTION_MS = 600_000;
    private static final long RETRY_MS = 60_000;
    private static final int LANES = 4;
    private static final Pattern PET = Pattern.compile("^\\[Lvl (\\d+)] (.+)$");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private static final AtomicBoolean BAZAAR_BUSY = new AtomicBoolean();
    private static final AtomicBoolean AUCTION_BUSY = new AtomicBoolean();
    /** ID to {instant sell, instant buy, instantly bought per week}. */
    private static volatile Map<String, double[]> bazaar = Map.of();
    private static volatile Map<String, Double> auctions = Map.of();
    /** Number of BINs per ID. */
    private static volatile Map<String, Integer> offers = Map.of();
    private static volatile long bazaarTime;
    private static volatile long auctionTime;
    private static volatile long bazaarNext;
    private static volatile long auctionNext;

    private LivePrices() {}

    /** Live price, or null if not loaded or not on sale. */
    public static Double get(String id) {
        double[] p = bazaar.get(id);
        return p != null ? (Double) p[0] : auctions.get(id);
    }

    /** {instant sell, instant buy, instantly bought per week} (0 = no orders / offers), or null if not in the bazaar. */
    /** Highest buy order and lowest sell offer, or null. */
    static double[] bestOrders(String id) {
        double[] p = id == null ? null : bazaar.get(id);
        return p == null ? null : new double[] {p[3], p[4]};
    }

    static double[] bazaar(String id) {
        return bazaar.get(id);
    }

    /** Lowest BIN, or null. Pets: any level, or level 100 and up with "+100" after the ID. */
    static Double lowestBin(String id) {
        return auctions.get(id);
    }

    static int offers(String id) {
        return offers.getOrDefault(id, 0);
    }

    static boolean auctionsLoaded() {
        return auctionTime != 0;
    }

    /** Changes whenever new prices arrived. */
    static long version() {
        return bazaarTime * 31 + auctionTime;
    }

    static boolean auctionsLoading() {
        return auctionTime == 0 && AUCTION_BUSY.get();
    }

    public static boolean bazaarLoaded() {
        return bazaarTime != 0;
    }

    public static boolean inBazaar(String id) {
        return bazaar.containsKey(id);
    }

    /** For the panel: "BZ 20:41 AH 20:39". */
    public static String status() {
        return "BZ " + state(bazaarTime, BAZAAR_BUSY) + (auctionTime == 0 && !AUCTION_BUSY.get() ? "" : "  AH " + state(auctionTime, AUCTION_BUSY));
    }

    private static String state(long time, AtomicBoolean busy) {
        return time != 0 ? TIME.format(Instant.ofEpochMilli(time)) : busy.get() ? "loading..." : "offline";
    }

    public static void refreshBazaar() {
        long now = System.currentTimeMillis();
        if (now < bazaarNext || !BAZAAR_BUSY.compareAndSet(false, true)) {
            return;
        }
        HypixelApi.bazaar(in -> {
            Map<String, double[]> map = new HashMap<>();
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

    public static void refreshAuctions() {
        if (System.currentTimeMillis() < auctionNext || !AUCTION_BUSY.compareAndSet(false, true)) {
            return;
        }
        Map<String, String> names = ItemPrices.names(); // item name in lower case to SkyBlock id
        Map<String, Double> map = new ConcurrentHashMap<>();
        Map<String, Integer> count = new ConcurrentHashMap<>();
        HypixelApi.auctions(0, in -> {
            int pages = readAuctions(in, names, map, count);
            AtomicInteger next = new AtomicInteger(1);
            AtomicInteger open = new AtomicInteger(LANES);
            AtomicBoolean failed = new AtomicBoolean();
            for (int i = 0; i < LANES; i++) {
                lane(next, pages, open, failed, names, map, count);
            }
        }, status -> auctionsDone(null, null));
    }

    /** One of the parallel downloads: takes the next page until none is left. */
    private static void lane(AtomicInteger next, int pages, AtomicInteger open, AtomicBoolean failed,
                             Map<String, String> names, Map<String, Double> map, Map<String, Integer> count) {
        int page = failed.get() ? pages : next.getAndIncrement();
        if (page >= pages) {
            if (open.decrementAndGet() == 0) {
                auctionsDone(failed.get() ? null : map, count);
            }
            return;
        }
        HypixelApi.auctions(page, in -> {
            readAuctions(in, names, map, count);
            lane(next, pages, open, failed, names, map, count);
        }, status -> {
            // 404: the list got shorter meanwhile. Anything else: a page is missing, its lowest prices would be wrong.
            if (status != 404) {
                failed.set(true);
            }
            lane(next, pages, open, failed, names, map, count);
        });
    }

    private static void auctionsDone(Map<String, Double> map, Map<String, Integer> count) {
        long now = System.currentTimeMillis();
        if (map != null && !map.isEmpty()) {
            offers = count;
            auctions = map;
            auctionTime = now;
            auctionNext = now + AUCTION_MS;
        } else {
            auctionNext = now + RETRY_MS;
        }
        AUCTION_BUSY.set(false);
    }

    // ---- reading ----

    private static long readBazaar(Reader in, Map<String, double[]> out) throws IOException {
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
                    double[] price = new double[5];
                    r.beginObject();
                    while (r.hasNext()) {
                        String part = r.nextName();
                        if (part.equals("sell_summary") || part.equals("buy_summary")) {
                            price[part.startsWith("sell") ? 3 : 4] = firstPrice(r);
                            continue;
                        }
                        if (!part.equals("quick_status")) {
                            r.skipValue();
                            continue;
                        }
                        r.beginObject();
                        while (r.hasNext()) {
                            switch (r.nextName()) {
                                case "sellPrice" -> price[0] = r.nextDouble();
                                case "buyPrice" -> price[1] = r.nextDouble();
                                case "buyMovingWeek" -> price[2] = r.nextDouble();
                                default -> r.skipValue();
                            }
                        }
                        r.endObject();
                        out.put(id, price);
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

    /** Price of the first (best) order in a summary, 0 if there is none. */
    private static double firstPrice(JsonReader r) throws IOException {
        double first = 0;
        r.beginArray();
        for (int i = 0; r.hasNext(); i++) {
            if (i > 0) {
                r.skipValue();
                continue;
            }
            r.beginObject();
            while (r.hasNext()) {
                if (r.nextName().equals("pricePerUnit")) {
                    first = r.nextDouble();
                } else {
                    r.skipValue();
                }
            }
            r.endObject();
        }
        r.endArray();
        return first;
    }

    /** Adds the page's lowest BINs, returns the number of pages. */
    private static int readAuctions(Reader in, Map<String, String> names, Map<String, Double> out,
                                    Map<String, Integer> count) throws IOException {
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
                    readAuction(r, names, out, count);
                }
                r.endArray();
            } else {
                r.skipValue();
            }
        }
        r.endObject();
        return pages;
    }

    private static void readAuction(JsonReader r, Map<String, String> names, Map<String, Double> out,
                                    Map<String, Integer> count) throws IOException {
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
            count.merge(id, 1, Integer::sum);
            Matcher pet = PET.matcher(name);
            if (pet.matches() && Integer.parseInt(pet.group(1)) >= 100) {
                out.merge(id + "+100", price, Math::min);
            }
        }
    }

    /** "Golden Dragon", "LEGENDARY" -> PET_GOLDEN_DRAGON_LEGENDARY. */
    static String petId(String name, String tier) {
        return "PET_" + name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "").trim().replace(' ', '_') + "_" + tier;
    }

    /** "Ancient Necron's Chestplate \u272a\u272a" -> POWER_WITHER_CHESTPLATE: longest end of the name that is a known item. */
    private static String id(String name, String tier, Map<String, String> names) {
        Matcher pet = PET.matcher(name);
        if (pet.matches()) {
            return petId(pet.group(2), tier);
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
