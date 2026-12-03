package vnt.addon;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffects;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class VntAddonClient implements ClientModInitializer {
    public static final Identifier LOGO_ID = Identifier.fromNamespaceAndPath("vntaddon", "textures/gui/vnt_logo.png");
    public static final String CHAT_PREFIX = "§c[§fVNT Addon§c] §f";

    public static VntConfig CONFIG;
    public static final VntClickerEngine   ENGINE  = new VntClickerEngine();
    public static final VntXrayRenderer    XRAY    = new VntXrayRenderer();
    public static final VntMacroManager    MACROS  = new VntMacroManager();
    public static final VntChatManager     CHAT    = new VntChatManager();
    public static final VntMinimapRenderer MINIMAP = new VntMinimapRenderer();

    public static boolean inRenderFrame = false;
    public static boolean inClientTick  = false;

    private static boolean prevGuiKey       = false;
    private static boolean prevClickKey     = false;
    private static boolean prevXrayKey      = false;
    private static boolean prevXrayPickKey  = false;
    private static boolean prevZoomInKey    = false;
    private static boolean prevZoomOutKey   = false;
    private static boolean wasForcingSprint = false;

    private static int  fpsAccumFrames = 0;
    private static long fpsWindowStartNs = System.nanoTime();
    private static int  measuredFps = 120;

    @Override
    public void onInitializeClient() {
        CONFIG = VntConfig.load();
    }

    public static boolean isFullBrightActive() {
        return CONFIG != null && CONFIG.fullBright && VntRemoteSync.hasFullAccess();
    }

    public static boolean isAntiBlindActive() {
        return CONFIG != null && CONFIG.antiBlind && VntRemoteSync.hasFullAccess();
    }

    public static boolean isAntiBlindRenderPassActive() {
        return inRenderFrame && !inClientTick && isAntiBlindActive();
    }

    public static boolean isNoBreakParticlesActive() {
        return CONFIG != null && CONFIG.noBreakParticles && VntRemoteSync.hasFullAccess();
    }

    public static boolean isLowFireActive() {
        return CONFIG != null && CONFIG.lowFire && VntRemoteSync.hasFullAccess();
    }

    public static boolean isNoHurtCamActive() {
        return CONFIG != null && CONFIG.noHurtCam && VntRemoteSync.hasFullAccess();
    }

    public static boolean isBindDown(long windowHandle, int bindCode) {
        if (bindCode == 0 || windowHandle == 0L) return false;
        if (bindCode < 0) {
            int btn = -1 - bindCode;
            return GLFW.glfwGetMouseButton(windowHandle, btn) == GLFW.GLFW_PRESS;
        }
        return GLFW.glfwGetKey(windowHandle, bindCode) == GLFW.GLFW_PRESS;
    }

    public static void notifyChat(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() != null) {
            mc.gui.hud.getChat().addClientSystemMessage(Component.literal(CHAT_PREFIX + message));
        }
    }

    public static void onFrame(Minecraft client) {
        fpsAccumFrames++;
        long nowNs = System.nanoTime();
        long elapsedNs = nowNs - fpsWindowStartNs;
        if (elapsedNs >= 500_000_000L) {
            measuredFps = Math.max(1, (int) Math.round(fpsAccumFrames * 1_000_000_000.0 / elapsedNs));
            fpsAccumFrames = 0;
            fpsWindowStartNs = nowNs;
        }

        if (CONFIG == null || client.getWindow() == null || client.gui == null) return;
        VntRemoteSync.onFrame(client);
        VntKeybinds.tickSync(client, CONFIG);
        long win = client.getWindow().handle();
        boolean fullAccess = VntRemoteSync.hasFullAccess();

        Screen curScreen = client.gui.screen();
        boolean inVanillaKeybinds = curScreen != null
                && curScreen.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("keybind");
        boolean capturing = ((curScreen instanceof VntScreen vs) && vs.isBusyInput()) || inVanillaKeybinds;

        boolean guiDown      = isBindDown(win, CONFIG.openGuiBind);
        boolean clickDown    = isBindDown(win, CONFIG.toggleClickerBind);
        boolean xrayDown     = fullAccess && isBindDown(win, CONFIG.xrayToggleBind);
        boolean xrayPickDown = fullAccess && isBindDown(win, CONFIG.xrayPickBind);
        boolean zoomInDown   = fullAccess && isBindDown(win, CONFIG.minimapZoomInBind);
        boolean zoomOutDown  = fullAccess && isBindDown(win, CONFIG.minimapZoomOutBind);

        if (guiDown && !prevGuiKey && !capturing) {
            if (curScreen == null) {
                client.gui.setScreen(new VntScreen(null));
            } else if (curScreen instanceof TitleScreen) {
                client.gui.setScreen(new VntScreen(curScreen));
            } else if (curScreen instanceof VntScreen vs) {
                vs.onClose();
            }
        }

        if (curScreen == null && client.isWindowActive()) {
            if (clickDown && !prevClickKey && CONFIG.triggerMode == 1) {
                CONFIG.clickerEnabled = !CONFIG.clickerEnabled;
                CONFIG.save();
            }
            if (fullAccess) {
                if (xrayDown && !prevXrayKey) {
                    CONFIG.xrayEnabled = !CONFIG.xrayEnabled;
                    XRAY.markDirty();
                    CONFIG.save();
                    notifyChat(CONFIG.xrayEnabled ? "§aX-Ray блоки: ВКЛ" : "§7X-Ray блоки: ВЫКЛ");
                }
                if (xrayPickDown && !prevXrayPickKey) {
                    XRAY.toggleLookAtBlock(client, CONFIG);
                }
                if (CONFIG.minimapEnabled) {
                    if (zoomInDown && !prevZoomInKey) {
                        MINIMAP.adjustZoom(CONFIG, -1);
                    }
                    if (zoomOutDown && !prevZoomOutKey) {
                        MINIMAP.adjustZoom(CONFIG, 1);
                    }
                }
            }
        }

        prevGuiKey      = guiDown;
        prevClickKey    = clickDown;
        prevXrayKey     = xrayDown;
        prevXrayPickKey = xrayPickDown;
        prevZoomInKey   = zoomInDown;
        prevZoomOutKey  = zoomOutDown;

        if (fullAccess && CONFIG.autoSprint && client.player != null
                && !client.player.hasEffect(MobEffects.BLINDNESS)
                && curScreen == null && client.isWindowActive()) {
            client.options.keySprint.setDown(true);
            wasForcingSprint = true;
        } else if (wasForcingSprint && client.options != null) {
            client.options.keySprint.setDown(false);
            wasForcingSprint = false;
        }

        ENGINE.onFrame(client, CONFIG);
        if (fullAccess) {
            MACROS.onFrame(client, CONFIG);
        } else {
            MACROS.reset();
        }
    }

    private record HudLine(String text, int width) {
    }

    private static long lastHudRefreshMs = 0L;
    private static String cachedHudHeader = "§f§lVNT ADDON";
    private static int cachedHudHeaderW = 60;
    private static final List<HudLine> cachedHudLines = new ArrayList<>(10);

    private static void refreshHudStringsIfNeeded(Font font, boolean fullAccess) {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastHudRefreshMs < 120L && !cachedHudHeader.isEmpty()) {
            return;
        }
        lastHudRefreshMs = nowMs;

        double liveCps = ENGINE.getMeasuredCps(CONFIG.targetCps);
        double shownCps = liveCps > 0.01 ? liveCps : CONFIG.targetCps;
        cachedHudHeader = String.format(Locale.US, "§f§lVNT ADDON §8• §c%.2f CPS §8• §7%d FPS", shownCps, measuredFps);
        cachedHudHeaderW = font.width(cachedHudHeader);

        cachedHudLines.clear();
        if (CONFIG.clickerEnabled) {
            addHudLine(font, String.format(Locale.US, "§fАвтокликер §c%.2f", CONFIG.targetCps));
        }
        if (fullAccess) {
            if (CONFIG.xrayEnabled) {
                addHudLine(font, String.format(Locale.US, "§fX-Ray блоки §c%d §7(%dm)", XRAY.getFoundCount(), CONFIG.xrayRadius));
            }
            if (CONFIG.playerTagsEnabled && CONFIG.playerTags != null && !CONFIG.playerTags.isEmpty()) {
                addHudLine(font, "§fМетки §c" + CONFIG.playerTags.size());
            }
            if (CONFIG.autoSprint)       addHudLine(font, "§fAutoSprint");
            if (CONFIG.fullBright)       addHudLine(font, "§fFullBright");
            if (CONFIG.antiBlind)        addHudLine(font, "§fAntiBlind");
            if (CONFIG.splitChatEnabled) addHudLine(font, "§fМини-чаты §c" + CONFIG.chatWindows.size());
            if (CONFIG.autoMsgEnabled) {
                addHudLine(font, "§fАвто-чат §c" + MACROS.formatCountdown(CONFIG));
            }
            int activeBinds = MACROS.countActiveBinds(CONFIG);
            if (activeBinds > 0) {
                addHudLine(font, "§fБинды §c" + activeBinds);
            }
        }

        cachedHudLines.sort((a, b) -> Integer.compare(b.width(), a.width()));
    }

    private static void addHudLine(Font font, String s) {
        cachedHudLines.add(new HudLine(s, font.width(s)));
    }

    public static void renderHud(GuiGraphicsExtractor gfx) {
        if (CONFIG == null) return;
        Minecraft mc = Minecraft.getInstance();
        boolean fullAccess = VntRemoteSync.hasFullAccess();

        if (fullAccess) {
            if (CONFIG.xrayEnabled) {
                XRAY.renderEsp(gfx, CONFIG);
            }
            if (CONFIG.splitChatEnabled) {
                CHAT.renderMiniWindows(gfx, CONFIG);
            }
            if (CONFIG.minimapEnabled && (mc.getDebugOverlay() == null || !mc.getDebugOverlay().showDebugScreen())) {
                MINIMAP.render(gfx, CONFIG);
            }
        }

        if (!CONFIG.showHud) return;
        if (mc.getDebugOverlay() != null && mc.getDebugOverlay().showDebugScreen()) return;

        Font font = mc.font;
        int sw = gfx.guiWidth();

        refreshHudStringsIfNeeded(font, fullAccess);
        int boxW = cachedHudHeaderW + 30;
        int boxH = 20;
        int bx   = sw - boxW - 7;
        int by   = 7;

        VntUiTheme.drawSoftShadow(gfx, bx, by, boxW, boxH);
        VntUiTheme.fillRoundedGrad(gfx, bx, by, boxW, boxH, 0xEC160B10, 0xF20B0A0E);
        VntUiTheme.drawRoundedOutline(gfx, bx, by, boxW, boxH, 0xFF4A1824);
        gfx.fill(bx + 6, by, bx + 42, by + 1, VntUiTheme.WHITE_PURE);
        gfx.fill(bx + 42, by, bx + boxW - 4, by + 1, VntUiTheme.RED_CORE);
        gfx.fill(bx + boxW - 2, by + 4, bx + boxW - 1, by + boxH - 4, VntUiTheme.RED_BRIGHT);

        gfx.blit(RenderPipelines.GUI_TEXTURED, LOGO_ID,
                bx + 5, by + 2, 0.0f, 0.0f, 16, 16, 256, 256, 256, 256);
        gfx.text(font, cachedHudHeader, bx + 24, by + 6, VntUiTheme.WHITE_PURE);

        int ry = by + boxH + 4;
        for (int i = 0; i < cachedHudLines.size(); i++) {
            HudLine hl = cachedHudLines.get(i);
            int mw = hl.width() + 12;
            int mx = sw - mw - 7;
            VntUiTheme.fillRounded(gfx, mx, ry, mw, 14, 0xDC0E0D12);
            VntUiTheme.drawRoundedOutline(gfx, mx, ry, mw, 14, 0xFF2E1720);
            gfx.fill(mx + mw - 2, ry + 3, mx + mw - 1, ry + 11, VntUiTheme.RED_CORE);
            gfx.text(font, hl.text(), mx + 5, ry + 3, VntUiTheme.WHITE_SILVER);
            ry += 16;
        }
    }
}
