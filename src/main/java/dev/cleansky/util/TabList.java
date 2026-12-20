package dev.cleansky.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the tab list (display names, colour codes stripped). Read-only. */
public final class TabList {
    private TabList() {}

    public static List<String> lines() {
        Minecraft mc = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        if (mc.getConnection() == null) {
            return out;
        }
        for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
            Component d = info.getTabListDisplayName();
            if (d != null) {
                String s = d.getString().replaceAll("\u00a7.", "").trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    /** First group of the first line matching {@code pattern}, or null. */
    public static String find(Pattern pattern) {
        for (String line : lines()) {
            Matcher m = pattern.matcher(line);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }
}
