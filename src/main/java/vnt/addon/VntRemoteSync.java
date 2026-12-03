package vnt.addon;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VntRemoteSync {
    public static volatile String API_ENDPOINT = "https://vnt-addon-panel.helltrilla.workers.dev/api/heartbeat";

    private static final long HEARTBEAT_INTERVAL_MS = 25_000L;
    private static final long SAMPLE_INTERVAL_MS    = 2_000L;

    private static final Pattern BRACKET_LVL_PATTERN = Pattern.compile("\\[(\\d{1,5})]");
    private static final Pattern TEXT_LVL_PATTERN    = Pattern.compile(
            "(?:уровень|ур\\.?|level|lvl)\\s*[:\\-]?\\s*(\\d{1,5})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vnt-remote-sync");
        t.setDaemon(true);
        return t;
    });

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    private static final AtomicBoolean requestInFlight = new AtomicBoolean(false);

    private static volatile boolean fullAccessGranted = false;
    private static volatile boolean checkedOnce       = false;
    private static volatile boolean lastConnectionOk  = false;

    private static volatile String cachedNick      = "";
    private static volatile boolean cachedInWorld  = false;
    private static volatile String cachedServerIp  = "";
    private static volatile int cachedPlayerLevel  = 0;

    private static long lastSampleMs    = 0L;
    private static long lastHeartbeatMs = 0L;
    private static boolean prevInWorld  = false;
    private static String prevNick      = "";

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            String nick = cachedNick;
            if (nick != null && !nick.isEmpty()) {
                sendSyncBlocking(nick, false, cachedServerIp, cachedPlayerLevel, true);
            }
        }, "vnt-remote-bye"));
    }

    private VntRemoteSync() {
    }

    public static boolean hasFullAccess() {
        return fullAccessGranted;
    }

    public static boolean isCheckedOnce() {
        return checkedOnce;
    }

    public static boolean isConnectionOk() {
        return lastConnectionOk;
    }

    public static String getCurrentNick() {
        return cachedNick;
    }

    public static int getDetectedLevel() {
        return cachedPlayerLevel;
    }

    public static void triggerImmediateSync() {
        lastHeartbeatMs = 0L;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            sampleClientState(mc);
        }
        dispatchHeartbeatAsync(false);
    }

    public static void onFrame(Minecraft mc) {
        if (mc == null) return;
        long now = System.currentTimeMillis();

        if (now - lastSampleMs >= SAMPLE_INTERVAL_MS || cachedNick.isEmpty()) {
            lastSampleMs = now;
            sampleClientState(mc);
        }

        boolean worldChanged = (cachedInWorld != prevInWorld);
        boolean nickChanged  = !cachedNick.equalsIgnoreCase(prevNick);
        if (worldChanged || nickChanged || (now - lastHeartbeatMs) >= HEARTBEAT_INTERVAL_MS) {
            prevInWorld = cachedInWorld;
            prevNick = cachedNick;
            lastHeartbeatMs = now;
            dispatchHeartbeatAsync(false);
        }
    }

    private static void sampleClientState(Minecraft mc) {
        String nick = "";
        if (mc.player != null) {
            nick = mc.player.getScoreboardName();
        }
        if ((nick == null || nick.isBlank()) && mc.getUser() != null) {
            nick = mc.getUser().getName();
        }
        if (nick != null) {
            cachedNick = nick.trim();
        }

        boolean inWorld = (mc.level != null && mc.player != null);
        cachedInWorld = inWorld;

        if (inWorld) {
            ServerData sd = mc.getCurrentServer();
            if (sd != null && sd.ip != null && !sd.ip.isBlank()) {
                cachedServerIp = sd.ip.trim();
            } else if (mc.isLocalServer()) {
                cachedServerIp = "Singleplayer";
            }
            int lvl = detectPlayerLevel(mc, cachedNick);
            if (lvl > 0) {
                cachedPlayerLevel = lvl;
            }
        }
    }

    private static int detectPlayerLevel(Minecraft mc, String rawNick) {
        if (mc.player == null || mc.level == null) return 0;

        // 1. Check formatted Display Name (e.g. DiamondWorld "[B] [140] Nymaso")
        Component disp = mc.player.getDisplayName();
        if (disp != null) {
            int parsed = parseBracketOrTextLevel(disp.getString(), rawNick);
            if (parsed > 0) return parsed;
        }

        // 2. Check Tab List Display Name & PlayerTeam prefix/suffix
        ClientPacketListener conn = mc.getConnection();
        if (conn != null) {
            PlayerInfo info = conn.getPlayerInfo(mc.player.getUUID());
            if (info != null) {
                if (info.getTabListDisplayName() != null) {
                    int parsed = parseBracketOrTextLevel(info.getTabListDisplayName().getString(), rawNick);
                    if (parsed > 0) return parsed;
                }
                if (info.getTeam() != null) {
                    String teamStr = info.getTeam().getPlayerPrefix().getString() + " " + info.getTeam().getPlayerSuffix().getString();
                    int parsed = parseBracketOrTextLevel(teamStr, rawNick);
                    if (parsed > 0) return parsed;
                }
            }
        }

        // 3. Check Scoreboard Teams (sidebar lines like "Уровень: 140")
        Scoreboard sb = mc.level.getScoreboard();
        if (sb != null) {
            for (PlayerTeam team : sb.getPlayerTeams()) {
                String line = VntChatManager.stripFormatting(
                        team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()
                ).trim();
                if (line.isEmpty()) continue;
                Matcher m = TEXT_LVL_PATTERN.matcher(line);
                if (m.find()) {
                    int val = safeParsePositiveInt(m.group(1));
                    if (val > 0) return val;
                }
            }
        }

        // 4. Fallback to vanilla XP bar level
        if (mc.player.experienceLevel > 0) {
            return mc.player.experienceLevel;
        }
        return 0;
    }

    private static int parseBracketOrTextLevel(String rawFormatted, String rawNick) {
        if (rawFormatted == null || rawFormatted.isEmpty()) return 0;
        String clean = VntChatManager.stripFormatting(rawFormatted);
        if (rawNick != null && !rawNick.isEmpty()) {
            clean = clean.replace(rawNick, " ");
        }

        Matcher tm = TEXT_LVL_PATTERN.matcher(clean);
        if (tm.find()) {
            int v = safeParsePositiveInt(tm.group(1));
            if (v > 0) return v;
        }

        int bestBracket = 0;
        Matcher bm = BRACKET_LVL_PATTERN.matcher(clean);
        while (bm.find()) {
            int v = safeParsePositiveInt(bm.group(1));
            if (v > 0) {
                bestBracket = v;
            }
        }
        return bestBracket;
    }

    private static int safeParsePositiveInt(String s) {
        try {
            int v = Integer.parseInt(s);
            return v > 0 ? v : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void dispatchHeartbeatAsync(boolean closing) {
        String nick = cachedNick;
        if (nick == null || nick.isBlank()) return;
        if (!requestInFlight.compareAndSet(false, true)) return;

        final boolean inWorld = cachedInWorld;
        final String serverIp = cachedServerIp;
        final int level       = cachedPlayerLevel;

        EXECUTOR.execute(() -> {
            try {
                sendSyncBlocking(nick, inWorld, serverIp, level, closing);
            } finally {
                requestInFlight.set(false);
            }
        });
    }

    private static void sendSyncBlocking(String nick, boolean inWorld, String serverIp, int level, boolean closing) {
        String endpoint = API_ENDPOINT;
        if (endpoint == null || endpoint.isBlank()) return;

        try {
            VntConfig cfg = VntAddonClient.CONFIG;
            JsonObject payload = new JsonObject();
            payload.addProperty("nick", nick);
            payload.addProperty("inWorld", inWorld);
            payload.addProperty("closing", closing);
            payload.addProperty("server", serverIp != null ? serverIp : "");
            payload.addProperty("level", level);
            if (cfg != null) {
                payload.addProperty("hasContacts", true);
                payload.addProperty("telegram", cfg.contactTelegram != null ? cfg.contactTelegram.trim() : "");
                payload.addProperty("discord", cfg.contactDiscord != null ? cfg.contactDiscord.trim() : "");
            }

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("User-Agent", "VNT-Addon/26.2")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200 && resp.body() != null) {
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (obj.has("ok") && obj.get("ok").getAsBoolean()) {
                    boolean granted = obj.has("fullAccess") && obj.get("fullAccess").getAsBoolean();
                    boolean wasGranted = fullAccessGranted;
                    fullAccessGranted = granted;
                    checkedOnce = true;
                    lastConnectionOk = true;

                    if (granted && !wasGranted) {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null) {
                            mc.execute(() -> VntAddonClient.notifyChat("§aПолный доступ к VNT Addon активирован для ника §f" + nick));
                        }
                    } else if (!granted && wasGranted) {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null) {
                            mc.execute(() -> VntAddonClient.notifyChat("§7Полный доступ отключён (доступен автокликер)."));
                        }
                    }
                    return;
                }
            }
            lastConnectionOk = false;
            checkedOnce = true;
        } catch (Exception ignored) {
            lastConnectionOk = false;
            checkedOnce = true;
        }
    }
}
