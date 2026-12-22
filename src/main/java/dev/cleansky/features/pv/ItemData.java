package dev.cleansky.features.pv;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.cleansky.features.inventory.ItemList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ResolvableProfile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Reads the item data in Hypixel's profile answer (inventory, armor, ender chest, backpacks, ...): Hypixel
 * stores it as base-64 text of a gzipped NBT list. This class ONLY DECODES that text, which came from
 * api.hypixel.net, into item names, lore, IDs and head textures for the Profile Viewer; it never encodes,
 * writes, sends or runs anything. {@code tools/audit.sh} allows {@code Base64.getDecoder()} in this one file only.
 */
final class ItemData {
    /** One slot: SkyBlock ID (or ""), name and lore with § codes, and the stack to draw. */
    record PvItem(String id, String name, List<String> lore, ItemStack stack) {
        List<Component> tooltip() {
            return dev.cleansky.util.ItemTooltips.linesFromText(name, lore);
        }

        /** Colour of the rarity line at the end of the lore ("\u00a76\u00a7lLEGENDARY SWORD"), or of the name; -1 = none. */
        int rarityColor() {
            for (int i = lore.size() - 1; i >= 0; i--) {
                String l = lore.get(i);
                if (l.length() > 3 && l.charAt(0) == '\u00a7' && l.contains("\u00a7l")) {
                    return code(l.charAt(1));
                }
            }
            return name.length() > 1 && name.charAt(0) == '\u00a7' ? code(name.charAt(1)) : -1;
        }

        private static int code(char c) {
            var f = net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.getByCode(c));
            return f == null ? -1 : f.getValue();
        }
    }

    private ItemData() {}

    /** Decodes one {"data": "..."} text; empty slots are null. Broken data gives an empty list. */
    static List<PvItem> decode(String data) {
        List<PvItem> out = new ArrayList<>();
        if (data == null || data.isEmpty()) {
            return out;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(data);
            CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(16L * 1024 * 1024));
            ListTag list = root.getListOrEmpty("i");
            for (int i = 0; i < list.size(); i++) {
                Tag t = list.get(i);
                if (!(t instanceof CompoundTag c) || !c.contains("tag")) {
                    out.add(null);
                    continue;
                }
                CompoundTag tag = c.getCompoundOrEmpty("tag");
                CompoundTag display = tag.getCompoundOrEmpty("display");
                List<String> lore = new ArrayList<>();
                ListTag l = display.getListOrEmpty("Lore");
                for (int j = 0; j < l.size(); j++) {
                    lore.add(l.getStringOr(j, ""));
                }
                String skin = null;
                ListTag tex = tag.getCompoundOrEmpty("SkullOwner").getCompoundOrEmpty("Properties").getListOrEmpty("textures");
                if (!tex.isEmpty()) {
                    skin = tex.getCompoundOrEmpty(0).getStringOr("Value", null);
                }
                String id = tag.getCompoundOrEmpty("ExtraAttributes").getStringOr("id", "");
                String name = display.getStringOr("Name", "?");
                out.add(new PvItem(id, name, lore, stack(id, name, skin, display.getIntOr("color", -1),
                        Math.max(1, c.getByteOr("Count", (byte) 1)), tag.contains("ench"))));
            }
        } catch (Exception e) {
            // not readable: show nothing
        }
        return out;
    }

    private static ItemStack stack(String id, String name, String skin, int color, int count, boolean glint) {
        ItemStack st = id.isEmpty() ? null : ItemList.stackFor(id);
        if (st == null) {
            st = new ItemStack(skin != null ? Items.PLAYER_HEAD : Items.PAPER);
        }
        st.setCount(Math.min(count, 99));
        st.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        if (skin != null) {
            // the texture value is passed on as-is, like a head in any SkyBlock menu
            UUID uuid = UUID.nameUUIDFromBytes(skin.getBytes(StandardCharsets.UTF_8));
            PropertyMap props = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", skin)));
            st.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(uuid, "cleansky", props)));
        }
        if (color >= 0) {
            st.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
        }
        if (glint) {
            st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return st;
    }

    /** A head with the given texture (pets). */
    static ItemStack head(String skin, String name) {
        return stack("", name, skin, -1, 1, false);
    }
}
