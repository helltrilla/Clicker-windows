package vnt.addon;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class VntPlayerTags {
    public static final FontDescription ICONS_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("vntaddon", "icons"));

    public static final String VNT_ICON_CHAR       = "\ue001";
    public static final String DECORATED_INSERTION = "vnt_decorated";
    public static final String BG_PREFIX           = "vnt_bg:";

    public record TagColor(String title, int textRgb, int pillBgArgb, int pillFgRgb) {
    }

    public static final TagColor[] PALETTE = {
            new TagColor("Алый",     0xFF2840, 0xE2C81026, 0xFFFFFF),
            new TagColor("Изумруд",  0x26EB82, 0xE20C8A46, 0xFFFFFF),
            new TagColor("Белый",    0xFFFFFF, 0xEAEAEAF2, 0x100E16),
            new TagColor("Золотой",  0xFFC42E, 0xE2B87606, 0xFFFFFF),
            new TagColor("Голубой",  0x38CCFF, 0xE20B74A6, 0xFFFFFF),
            new TagColor("Фиолет",   0xBC5CFF, 0xE26A1EB6, 0xFFFFFF),
            new TagColor("Оранж",    0xFF7A28, 0xE2BE4408, 0xFFFFFF),
            new TagColor("Розовый",  0xFF56B2, 0xE2B41A70, 0xFFFFFF)
    };

    private record CachedDecoration(Component original, Component decorated) {
    }

    private static final Map<String, CachedDecoration> WORLD_CACHE = new HashMap<>(64);
    private static final Map<String, CachedDecoration> TAB_CACHE   = new HashMap<>(64);
    private static int cachedTagVersion = -1;

    private VntPlayerTags() {
    }

    public static TagColor getColor(int idx) {
        int safe = Math.max(0, Math.min(PALETTE.length - 1, idx));
        return PALETTE[safe];
    }

    public static int getArgbColor(int idx) {
        return 0xFF000000 | getColor(idx).textRgb();
    }

    public static int parseBgInsertion(String ins) {
        if (ins == null || !ins.startsWith(BG_PREFIX)) return 0;
        try {
            return (int) Long.parseUnsignedLong(ins.substring(BG_PREFIX.length()), 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void syncCacheVersion(int currentVersion) {
        if (cachedTagVersion != currentVersion) {
            cachedTagVersion = currentVersion;
            WORLD_CACHE.clear();
            TAB_CACHE.clear();
        } else if (WORLD_CACHE.size() > 256 || TAB_CACHE.size() > 256) {
            WORLD_CACHE.clear();
            TAB_CACHE.clear();
        }
    }

    public static Component decorateForWorld(String rawName, Component original) {
        if (!VntRemoteSync.hasFullAccess()) return original;
        VntConfig cfg = VntAddonClient.CONFIG;
        if (cfg == null || !cfg.playerTagsEnabled || !cfg.playerTagsIn3d || original == null) return original;
        VntConfig.PlayerTagEntry tag = cfg.findPlayerTag(rawName);
        if (tag == null) return original;

        syncCacheVersion(cfg.getTagVersion());
        CachedDecoration hit = WORLD_CACHE.get(rawName);
        if (hit != null && (hit.original == original || hit.original.equals(original))) {
            return hit.decorated;
        }
        Component built = decorateInternal(tag, rawName, original);
        WORLD_CACHE.put(rawName, new CachedDecoration(original, built));
        return built;
    }

    public static Component decorateForTab(String rawName, Component original) {
        if (!VntRemoteSync.hasFullAccess()) return original;
        VntConfig cfg = VntAddonClient.CONFIG;
        if (cfg == null || !cfg.playerTagsEnabled || !cfg.playerTagsInTab || original == null) return original;
        VntConfig.PlayerTagEntry tag = cfg.findPlayerTag(rawName);
        if (tag == null) return original;

        syncCacheVersion(cfg.getTagVersion());
        CachedDecoration hit = TAB_CACHE.get(rawName);
        if (hit != null && (hit.original == original || hit.original.equals(original))) {
            return hit.decorated;
        }
        Component built = decorateInternal(tag, rawName, original);
        TAB_CACHE.put(rawName, new CachedDecoration(original, built));
        return built;
    }

    public static Component buildPreview(String name, int role, int colorIndex, String badgeText, boolean colorNick) {
        String shownName = (name == null || name.isBlank()) ? "PlayerName" : name.trim();
        VntConfig.PlayerTagEntry temp = new VntConfig.PlayerTagEntry(shownName, role, colorIndex, badgeText, colorNick, true);
        return decorateInternal(temp, shownName, Component.literal(shownName));
    }

    public static Component decorateInternal(VntConfig.PlayerTagEntry tag, String rawName, Component original) {
        if (tag == null || original == null || !tag.enabled) return original;
        if (DECORATED_INSERTION.equals(original.getStyle().getInsertion())) {
            return original;
        }

        TagColor col = getColor(tag.colorIndex);
        MutableComponent out = Component.empty().withStyle(Style.EMPTY.withInsertion(DECORATED_INSERTION));

        // Clanmate: crisp VNT Emblem icon right before name (zero invisible control chars!)
        if (tag.role == 0) {
            Style iconStyle = Style.EMPTY
                    .withFont(ICONS_FONT)
                    .withColor(0xFFFFFF)
                    .withoutShadow();
            out.append(Component.literal(VNT_ICON_CHAR).withStyle(iconStyle));
            out.append(Component.literal(" "));
        }

        // Optional custom word on solid colored pill background
        String word = tag.badgeText != null ? tag.badgeText.trim() : "";
        if (!word.isEmpty()) {
            Style pillStyle = Style.EMPTY
                    .withColor(col.pillFgRgb())
                    .withInsertion(BG_PREFIX + Integer.toUnsignedString(col.pillBgArgb(), 16));
            if (col.pillFgRgb() == 0x100E16) {
                pillStyle = pillStyle.withoutShadow();
            }
            out.append(Component.literal(" " + word + " ").withStyle(pillStyle));
            out.append(Component.literal(" "));
        }

        if (tag.colorNick) {
            out.append(recolorNameInComponent(original, rawName, col.textRgb()));
        } else {
            out.append(original);
        }
        return out;
    }

    private static Component recolorNameInComponent(Component original, String rawName, int rgb) {
        if (rawName == null || rawName.isBlank()) {
            return original.copy().withStyle(Style.EMPTY.withColor(rgb));
        }

        List<Component> parts = original.toFlatList();
        if (parts.isEmpty()) {
            return original.copy().withStyle(Style.EMPTY.withColor(rgb));
        }

        String needleLower = rawName.toLowerCase(Locale.ROOT);
        MutableComponent rebuilt = Component.empty();
        boolean matchedAny = false;

        for (Component part : parts) {
            String txt = part.getString();
            int idx = txt.toLowerCase(Locale.ROOT).indexOf(needleLower);
            if (idx >= 0) {
                Style st = part.getStyle();
                matchedAny = true;
                if (idx > 0) {
                    rebuilt.append(Component.literal(txt.substring(0, idx)).withStyle(st));
                }
                String mid = txt.substring(idx, idx + rawName.length());
                rebuilt.append(Component.literal(mid).withStyle(st.withColor(rgb)));
                if (idx + rawName.length() < txt.length()) {
                    rebuilt.append(Component.literal(txt.substring(idx + rawName.length())).withStyle(st));
                }
            } else {
                rebuilt.append(part);
            }
        }

        if (!matchedAny) {
            return original.copy().withStyle(original.getStyle().withColor(rgb));
        }
        return rebuilt;
    }
}
