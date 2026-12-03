package vnt.addon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class VntScreen extends Screen {
    private static final int PANEL_W = 504;
    private static final int PANEL_H = 274;

    private static int activeTab = 0; // 0 = ГЛАВНАЯ, 1 = ЧАТ & БИНДЫ, 2 = КАРТА, 3 = ИГРОКИ

    // Persistent draft fields for Player Tag Editor
    private static String  draftTagName   = "";
    private static int     draftTagRole   = 0; // 0 = Соклан (VNT), 1 = Враг / Метка
    private static int     draftTagColor  = 1; // Default Emerald for Clanmate
    private static String  draftTagBadge  = "";
    private static boolean draftColorNick = true;
    private static int     tagFilterMode  = 0; // 0 = Все, 1 = Сокланы, 2 = Враги

    private record HitBox(int id, int x, int y, int w, int h, int kind, double min, double max) {
        boolean contains(double mx, double my) {
            return mx >= x && mx <= (x + w) && my >= y && my <= (y + h);
        }
    }

    private final Screen parent;
    private final List<HitBox> hits = new ArrayList<>();
    private int activeSliderId = 0;

    // 0=none, 1=clickerBind, 2=openGuiBind, 4=xrayToggleBind, 5=xrayPickBind, 6=zoomOut, 7=zoomIn, 1000+i=commandBind[i]
    private int capturingBindSlot = 0;

    // 0=none, 1=CPS, 2=autoMsgText, 4=draftTagName, 5=draftTagBadge, 1000+i=cmd, 2000+i=chatTitle, 3000+i=chatKw
    private int editingTextTarget = 0;
    private String textEditBuf = "";

    private int xrayScroll    = 0;
    private int bindScroll    = 0;
    private int chatWinScroll = 0;
    private int radarScroll   = 0;
    private int tagListScroll = 0;

    private int xrayListX, xrayListY, xrayListW, xrayListH;
    private int bindListX, bindListY, bindListW, bindListH;
    private int chatListX, chatListY, chatListW, chatListH;
    private int radarListX, radarListY, radarListW, radarListH;
    private int tagListX, tagListY, tagListW, tagListH;

    private String hoverTooltip = null;
    private long contactsSavedUntilMs = 0L;

    public VntScreen() {
        this(null);
    }

    public VntScreen(Screen parent) {
        super(Component.literal("VNT Addon"));
        this.parent = parent;
        VntRemoteSync.triggerImmediateSync();
    }

    public boolean isBusyInput() {
        return capturingBindSlot != 0 || editingTextTarget != 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (editingTextTarget != 0) {
            commitTextInput();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) {
            mc.gui.setScreen(this.parent);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            VntUiTheme.renderAnimatedBackdrop(gfx, this.width, this.height, 1.0f);
            gfx.fill(0, 0, this.width, this.height, 0x60050508);
        } else {
            gfx.fillGradient(0, 0, this.width, this.height, 0x66060508, 0x8C18060B);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float a) {
        this.extractBackground(gfx, mouseX, mouseY, a);
        hits.clear();
        hoverTooltip = null;
        xrayListW = bindListW = chatListW = radarListW = tagListW = 0;

        VntConfig cfg = VntAddonClient.CONFIG;
        boolean fullAccess = VntRemoteSync.hasFullAccess();
        if (!fullAccess && activeTab != 0) {
            activeTab = 0;
        }

        int px = (this.width - PANEL_W) / 2;
        int py = (this.height - PANEL_H) / 2;

        // Ambient crimson glow + soft drop shadow behind main window
        VntUiTheme.fillRounded(gfx, px - 4, py - 3, PANEL_W + 8, PANEL_H + 8, 0x24D8142A);
        VntUiTheme.drawSoftShadow(gfx, px, py, PANEL_W, PANEL_H);

        // Sleek rounded obsidian window
        VntUiTheme.fillRounded(gfx, px, py, PANEL_W, PANEL_H, VntUiTheme.BG_WINDOW);
        VntUiTheme.fillRoundedGrad(gfx, px + 1, py + 1, PANEL_W - 2, 35, VntUiTheme.BG_HEADER_TOP, VntUiTheme.BG_HEADER_BOT);
        VntUiTheme.drawRoundedOutline(gfx, px, py, PANEL_W, PANEL_H, VntUiTheme.RED_DARK_RIM);

        // Top Red-White-Red signature accent line
        gfx.fill(px + 12, py, px + PANEL_W - 12, py + 1, VntUiTheme.RED_CORE);
        gfx.fill(px + PANEL_W / 2 - 58, py, px + PANEL_W / 2 + 58, py + 1, VntUiTheme.WHITE_PURE);
        gfx.horizontalLine(px + 2, px + PANEL_W - 3, py + 36, 0xFF281720);

        // Left Header Brand: 26x26 High-Res Emblem + Pure White "VNT ADDON" + Red Version Pill
        gfx.blit(RenderPipelines.GUI_TEXTURED, VntAddonClient.LOGO_ID,
                px + 10, py + 5, 0.0f, 0.0f, 26, 26, 256, 256, 256, 256);
        gfx.text(this.font, "§f§lVNT ADDON", px + 40, py + 8, VntUiTheme.WHITE_PURE);
        VntUiTheme.fillRounded(gfx, px + 40, py + 19, 34, 10, 0xFF331019);
        VntUiTheme.drawRoundedOutline(gfx, px + 40, py + 19, 34, 10, VntUiTheme.RED_CORE);
        gfx.centeredText(this.font, "26.2", px + 57, py + 20, VntUiTheme.WHITE_SILVER);

        // Center 4-Tab Segmented Pill Bar (or input capture banner)
        int segX = px + 114;
        int segY = py + 8;
        int segW = 350;
        int segH = 21;

        if (capturingBindSlot != 0 || editingTextTarget != 0) {
            String prompt = (capturingBindSlot != 0)
                    ? "§fНажми клавишу/мышь §7(Del=сброс, Esc=отмена)"
                    : "§fВвод текста §7(Enter=ОК, Ctrl+V=вставить, Esc=отмена)";
            VntUiTheme.fillRounded(gfx, segX, segY, segW, segH, 0xFF2B1018);
            VntUiTheme.drawRoundedOutline(gfx, segX, segY, segW, segH, VntUiTheme.WHITE_PURE);
            gfx.centeredText(this.font, prompt, segX + segW / 2, segY + 6, VntUiTheme.WHITE_PURE);
        } else {
            VntUiTheme.fillRounded(gfx, segX, segY, segW, segH, 0xFF131218);
            VntUiTheme.drawRoundedOutline(gfx, segX, segY, segW, segH, VntUiTheme.BORDER_SUBTLE);
            drawTabPill(gfx, 1, segX + 2,   segY + 2, 78,  17, "ГЛАВНАЯ", activeTab == 0, true, mouseX, mouseY);
            drawTabPill(gfx, 3, segX + 82,  segY + 2, 70,  17, "КАРТА",   activeTab == 2, fullAccess, mouseX, mouseY);
            drawTabPill(gfx, 4, segX + 154, segY + 2, 82,  17, "ИГРОКИ",  activeTab == 3, fullAccess, mouseX, mouseY);
            drawTabPill(gfx, 2, segX + 238, segY + 2, 110, 17, "ЧАТ & БИНДЫ", activeTab == 1, fullAccess, mouseX, mouseY);
        }

        // Right Header Clean Close [✕] Button
        drawActionBtn(gfx, 99, px + PANEL_W - 32, py + 8, 22, 21, "✕", false, mouseX, mouseY);
        if (isRowHovered(px + PANEL_W - 32, py + 8, 22, 21, mouseX, mouseY)) {
            hoverTooltip = "Закрыть меню (Esc)";
        }

        int colY = py + 43;
        int colH = PANEL_H - 50; // 224px

        if (!fullAccess) {
            int colW = 158;
            int gap  = 7;
            int c1x  = px + 8;
            int rx   = c1x + colW + gap;
            int rw   = (PANEL_W - 16) - colW - gap;

            drawColumn1Clicker(gfx, cfg, c1x, colY, colW, colH, mouseX, mouseY);
            drawRestrictedAccessAndContacts(gfx, cfg, rx, colY, rw, colH, mouseX, mouseY);
        } else if (activeTab == 0) {
            int colW = 158;
            int gap  = 7;
            int c1x = px + 8;
            int c2x = c1x + colW + gap;
            int c3x = c2x + colW + gap;

            drawColumn1Clicker(gfx, cfg, c1x, colY, colW, colH, mouseX, mouseY);
            drawColumn2Xray(gfx, cfg, c2x, colY, colW, colH, mouseX, mouseY);
            drawColumn3QolBoosts(gfx, cfg, c3x, colY, colW, colH, mouseX, mouseY);
        } else if (activeTab == 2) {
            int wideW = 240;
            int gap   = 8;
            int leftX  = px + 8;
            int rightX = leftX + wideW + gap;

            drawTabMinimapSettings(gfx, cfg, leftX, colY, wideW, colH, mouseX, mouseY);
            drawTabMinimapRadar(gfx, cfg, rightX, colY, wideW, colH, mouseX, mouseY);
        } else if (activeTab == 3) {
            int wideW = 240;
            int gap   = 8;
            int leftX  = px + 8;
            int rightX = leftX + wideW + gap;

            drawTabPlayersEditor(gfx, cfg, leftX, colY, wideW, colH, mouseX, mouseY);
            drawTabPlayersList(gfx, cfg, rightX, colY, wideW, colH, mouseX, mouseY);
        } else {
            int wideW = 240;
            int gap   = 8;
            int leftX  = px + 8;
            int rightX = leftX + wideW + gap;

            drawTab2SplitChats(gfx, cfg, leftX, colY, wideW, colH, mouseX, mouseY);
            drawTab2BindsAndAutoMsg(gfx, cfg, rightX, colY, wideW, colH, mouseX, mouseY);
        }

        // Sleek floating tooltip
        if (hoverTooltip != null && !hoverTooltip.isEmpty()) {
            int tw = this.font.width(hoverTooltip) + 12;
            int tx = Math.max(4, Math.min(this.width - tw - 4, mouseX + 8));
            int ty = Math.max(4, mouseY - 18);
            VntUiTheme.drawSoftShadow(gfx, tx, ty, tw, 15);
            VntUiTheme.fillRounded(gfx, tx, ty, tw, 15, 0xF6100E14);
            VntUiTheme.drawRoundedOutline(gfx, tx, ty, tw, 15, VntUiTheme.WHITE_PURE);
            gfx.text(this.font, hoverTooltip, tx + 6, ty + 4, VntUiTheme.WHITE_PURE);
        }
    }

    private void drawTabPill(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, boolean selected, boolean unlocked, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        if (!unlocked) {
            if (hov) {
                hoverTooltip = "Доступно после выдачи полного доступа по нику";
            }
            gfx.centeredText(this.font, "§8" + label, x + w / 2, y + 5, VntUiTheme.TEXT_DIM);
            return;
        }
        if (selected) {
            VntUiTheme.fillRoundedGrad(gfx, x, y, w, h, VntUiTheme.RED_CORE, VntUiTheme.RED_DEEP);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, 0x99FFFFFF);
        } else if (hov) {
            VntUiTheme.fillRounded(gfx, x, y, w, h, VntUiTheme.BG_ROW_HOV);
        }
        gfx.centeredText(this.font, label, x + w / 2, y + 5, selected ? VntUiTheme.WHITE_PURE : (hov ? VntUiTheme.WHITE_SILVER : VntUiTheme.TEXT_MUTED));
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private static String resolveShownPlayerNick() {
        String curNick = VntRemoteSync.getCurrentNick();
        if (curNick == null || curNick.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            curNick = (mc != null && mc.getUser() != null) ? mc.getUser().getName() : "Player";
        }
        return curNick;
    }

    private void drawRestrictedAccessAndContacts(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "ДОСТУП ПО НИКУ & КОНТАКТЫ");
        int cy = y + 22;

        // 1. Access Info Banner
        int boxX = x + 8;
        int boxW = w - 16;
        VntUiTheme.fillRounded(gfx, boxX, cy, boxW, 54, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, boxX, cy, boxW, 54, 0xFF3A1A26);

        String curNick = resolveShownPlayerNick();
        int lvl = VntRemoteSync.getDetectedLevel();
        String nickLine = "Ваш ник: §f" + curNick + (lvl > 0 ? (" §8• §7Уровень: §e" + lvl) : "");
        gfx.text(this.font, trimTextStart(nickLine, boxW - 124), boxX + 8, cy + 7, VntUiTheme.TEXT_MUTED);

        String stateStr = !VntRemoteSync.isCheckedOnce()
                ? "§7Проверка..."
                : "§cТолько автокликер";
        gfx.text(this.font, "Режим: " + stateStr, boxX + 8, cy + 20, VntUiTheme.TEXT_MUTED);
        gfx.text(this.font, trimTextStart("§8Полный доступ к функциям выдаётся по нику.", boxW - 16), boxX + 8, cy + 35, VntUiTheme.TEXT_DIM);

        drawActionBtn(gfx, 140, boxX + boxW - 112, cy + 6, 106, 17, "Обновить доступ", false, mx, my);
        cy += 62;

        drawToggleRow(gfx, 18, boxX, cy, boxW, 17, "Оверлей HUD сверху экрана", cfg.showHud, mx, my);
        cy += 24;

        // 2. Voluntary Social Contacts Block (Telegram & Discord)
        gfx.horizontalLine(boxX, boxX + boxW - 1, cy - 3, 0xFF251A22);
        gfx.text(this.font, "§fСоцсети для связи §7(по желанию):", boxX, cy + 2, VntUiTheme.WHITE_PURE);
        gfx.text(this.font, trimTextStart("§8Укажите для связи с вами (отобразятся на сайте).", boxW - 4), boxX, cy + 13, VntUiTheme.TEXT_DIM);
        cy += 27;

        // Telegram Field
        gfx.text(this.font, "Telegram:", boxX, cy + 4, VntUiTheme.TEXT_MUTED);
        drawSocialInputField(gfx, 141, boxX + 56, cy, boxW - 110, 17,
                editingTextTarget == 6, cfg.contactTelegram, "§8@username (клик для ввода)", mx, my);
        drawMiniBtn(gfx, 144, boxX + boxW - 51, cy, 32, 17, "Вст.", mx, my);
        if (isRowHovered(boxX + boxW - 51, cy, 32, 17, mx, my)) {
            hoverTooltip = "Вставить Telegram из буфера обмена";
        }
        drawMiniBtn(gfx, 146, boxX + boxW - 17, cy, 17, 17, "✕", mx, my);
        if (isRowHovered(boxX + boxW - 17, cy, 17, 17, mx, my)) {
            hoverTooltip = "Очистить поле Telegram";
        }
        cy += 22;

        // Discord Field
        gfx.text(this.font, "Discord:", boxX, cy + 4, VntUiTheme.TEXT_MUTED);
        drawSocialInputField(gfx, 142, boxX + 56, cy, boxW - 110, 17,
                editingTextTarget == 7, cfg.contactDiscord, "§8username (клик для ввода)", mx, my);
        drawMiniBtn(gfx, 145, boxX + boxW - 51, cy, 32, 17, "Вст.", mx, my);
        if (isRowHovered(boxX + boxW - 51, cy, 32, 17, mx, my)) {
            hoverTooltip = "Вставить Discord из буфера обмена";
        }
        drawMiniBtn(gfx, 147, boxX + boxW - 17, cy, 17, 17, "✕", mx, my);
        if (isRowHovered(boxX + boxW - 17, cy, 17, 17, mx, my)) {
            hoverTooltip = "Очистить поле Discord";
        }
        cy += 23;

        boolean savedRecently = System.currentTimeMillis() < contactsSavedUntilMs;
        String btnText = savedRecently ? "§aКонтакты сохранены и отправлены" : "Сохранить контакты";
        drawActionBtn(gfx, 143, boxX, cy, boxW, 18, btnText, !savedRecently, mx, my);
    }

    private void drawSocialInputField(GuiGraphicsExtractor gfx, int hitId, int x, int y, int w, int h,
                                      boolean editing, String value, String placeholder, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        VntUiTheme.fillRounded(gfx, x, y, w, h, editing ? 0xFF34101B : (hov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_LIST));
        VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, editing ? VntUiTheme.WHITE_PURE : (hov ? VntUiTheme.RED_CORE : VntUiTheme.BORDER_SUBTLE));

        String shown;
        if (editing) {
            shown = "§f" + trimTextEnd(textEditBuf, w - 14) + "§c_";
        } else if (value != null && !value.isBlank()) {
            shown = "§f" + trimTextStart(value, w - 10);
        } else {
            shown = trimTextStart(placeholder, w - 10);
        }
        gfx.text(this.font, shown, x + 5, y + (h - 8) / 2, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(hitId, x, y, w, h, 3, 0, 0));
    }

    private void drawColumn1Clicker(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "АВТОКЛИКЕР");
        int cy = y + 22;

        drawToggleRow(gfx, 10, x + 6, cy, w - 12, 17, "Автокликер", cfg.clickerEnabled, mx, my);
        cy += 21;

        gfx.text(this.font, "Скорость CPS:", x + 7, cy + 3, VntUiTheme.TEXT_MUTED);
        boolean edCps = (editingTextTarget == 1);
        String cpsShown = edCps ? (textEditBuf + "_") : String.format(Locale.US, "%.2f", cfg.targetCps);
        int nbX = x + w - 52;
        boolean nbHov = isRowHovered(nbX, cy, 46, 14, mx, my);
        VntUiTheme.fillRounded(gfx, nbX, cy, 46, 14, edCps ? 0xFF38101C : (nbHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
        VntUiTheme.drawRoundedOutline(gfx, nbX, cy, 46, 14, edCps ? VntUiTheme.WHITE_PURE : VntUiTheme.RED_CORE);
        gfx.centeredText(this.font, cpsShown, nbX + 23, cy + 3, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(11, nbX, cy, 46, 14, 2, 0.1, 250.0));
        cy += 18;

        drawSliderBar(gfx, 12, x + 7, cy, w - 14, cfg.targetCps, 1.0, 100.0, true);
        cy += 16;

        String btnLbl = switch (cfg.buttonMode) {
            case 0 -> "Кнопка мыши: §cЛКМ";
            case 1 -> "Кнопка мыши: §cПКМ";
            default -> "Кнопка мыши: §cОбе";
        };
        drawCycleRow(gfx, 13, x + 6, cy, w - 12, 17, btnLbl, mx, my);
        cy += 20;

        String trigLbl = (cfg.triggerMode == 0) ? "Режим: §fУдержание" : "Режим: §cПо хоткею";
        drawCycleRow(gfx, 14, x + 6, cy, w - 12, 17, trigLbl, mx, my);
        cy += 20;

        drawToggleRow(gfx, 15, x + 6, cy, w - 12, 17, "Живой клик (±" + cfg.jitterMs + "мс)", cfg.jitterEnabled, mx, my);
        cy += 20;

        drawToggleRow(gfx, 16, x + 6, cy, w - 12, 17, "Ломать блоки", cfg.breakBlocksCheck, mx, my);
        cy += 20;

        drawToggleRow(gfx, 17, x + 6, cy, w - 12, 17, "Только оружие", cfg.weaponOnly, mx, my);
        cy += 22;

        int halfW = (w - 15) / 2;
        int rightW = w - 15 - halfW;
        String ckBind = (capturingBindSlot == 1) ? "§e..." : ("§c" + VntConfig.formatBind(cfg.toggleClickerBind));
        String gBind  = (capturingBindSlot == 2) ? "§e..." : ("§f" + VntConfig.formatBind(cfg.openGuiBind));
        drawCycleRow(gfx, 19, x + 6, cy, halfW, 17, trimTextStart("Клик: " + ckBind, halfW - 10), mx, my);
        drawCycleRow(gfx, 20, x + 6 + halfW + 3, cy, rightW, 17, trimTextStart("Меню: " + gBind, rightW - 10), mx, my);
    }

    private void drawColumn2Xray(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "X-RAY БЛОКИ");
        int cy = y + 22;

        String xrayTitle = cfg.xrayEnabled
                ? ("X-Ray блоки §c[" + VntAddonClient.XRAY.getFoundCount() + "]")
                : "X-Ray блоки";
        drawToggleRow(gfx, 30, x + 6, cy, w - 12, 17, xrayTitle, cfg.xrayEnabled, mx, my);
        cy += 20;

        int halfW = (w - 15) / 2;
        String xKey = (capturingBindSlot == 4) ? "§e..." : ("§c" + VntConfig.formatBindShort(cfg.xrayToggleBind));
        String yKey = (capturingBindSlot == 5) ? "§e..." : ("§f" + VntConfig.formatBindShort(cfg.xrayPickBind));
        drawCycleRow(gfx, 31, x + 6, cy, halfW, 15, "Вкл: " + xKey, mx, my);
        drawCycleRow(gfx, 32, x + 6 + halfW + 3, cy, w - 15 - halfW, 15, "Прицел: " + yKey, mx, my);
        if (isRowHovered(x + 6 + halfW + 3, cy, w - 15 - halfW, 15, mx, my)) {
            hoverTooltip = "Наведи прицел на блок или 3D-руну и нажми [" + VntConfig.formatBind(cfg.xrayPickBind) + "]";
        }
        cy += 18;

        drawActionBtn(gfx, 33, x + 6, cy, w - 12, 16, "+ По прицелу (" + VntConfig.formatBindShort(cfg.xrayPickBind) + ")", false, mx, my);
        cy += 19;

        gfx.text(this.font, "Радиус: §f" + cfg.xrayRadius + " §7бл.", x + 7, cy, VntUiTheme.TEXT_MUTED);
        cy += 10;
        drawSliderBar(gfx, 35, x + 7, cy, w - 14, cfg.xrayRadius, 16.0, 96.0, false);
        cy += 14;

        int chipW = 22;
        int cx = x + 6;
        drawMiniToggleChip(gfx, 36, cx, cy, chipW, 13, "Алм", cfg.hasPreset(VntConfig.PRESET_DIAMONDS), mx, my); cx += chipW + 2;
        drawMiniToggleChip(gfx, 37, cx, cy, chipW, 13, "Нез", cfg.hasPreset(VntConfig.PRESET_NETHERITE), mx, my); cx += chipW + 2;
        drawMiniToggleChip(gfx, 38, cx, cy, chipW, 13, "Руд", cfg.hasPreset(VntConfig.PRESET_ORES), mx, my); cx += chipW + 2;
        drawMiniToggleChip(gfx, 39, cx, cy, chipW, 13, "Сун", cfg.hasPreset(VntConfig.PRESET_STORAGE), mx, my); cx += chipW + 2;
        drawMiniToggleChip(gfx, 40, cx, cy, chipW, 13, "Спв", cfg.hasPreset(VntConfig.PRESET_SPAWNERS), mx, my); cx += chipW + 2;
        drawMiniToggleChip(gfx, 43, cx, cy, 26, 13, "3D", cfg.hasPreset(VntConfig.PRESET_CUSTOM_3D), mx, my);
        if (isRowHovered(cx, cy, 26, 13, mx, my)) {
            hoverTooltip = "Подсветка всех кастомных 3D-объектов и рун (ItemDisplay / BlockDisplay / ArmorStand)";
        }
        cy += 16;

        xrayListX = x + 6;
        xrayListY = cy;
        xrayListW = w - 12;
        xrayListH = (y + h - 20) - cy;

        VntUiTheme.fillRounded(gfx, xrayListX, xrayListY, xrayListW, xrayListH, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, xrayListX, xrayListY, xrayListW, xrayListH, VntUiTheme.BORDER_SUBTLE);

        int rowH = 12;
        int visibleRows = Math.max(1, xrayListH / rowH);
        int maxScroll = Math.max(0, cfg.xrayBlocks.size() - visibleRows);
        xrayScroll = Math.max(0, Math.min(maxScroll, xrayScroll));

        gfx.enableScissor(xrayListX + 1, xrayListY + 1, xrayListX + xrayListW - 1, xrayListY + xrayListH - 1);
        if (cfg.xrayBlocks.isEmpty()) {
            gfx.centeredText(this.font, "§8Список пуст [" + VntConfig.formatBindShort(cfg.xrayPickBind) + "]",
                    xrayListX + xrayListW / 2, xrayListY + xrayListH / 2 - 4, VntUiTheme.TEXT_DIM);
        } else {
            for (int i = xrayScroll; i < cfg.xrayBlocks.size() && (i - xrayScroll) < visibleRows; i++) {
                String id = cfg.xrayBlocks.get(i);
                int ry = xrayListY + 1 + (i - xrayScroll) * rowH;
                boolean rHov = isRowHovered(xrayListX + 1, ry, xrayListW - 2, rowH, mx, my);
                if (rHov) {
                    gfx.fill(xrayListX + 1, ry, xrayListX + xrayListW - 1, ry + rowH, VntUiTheme.BG_ROW_HOV);
                }

                int bCol = VntXrayRenderer.getBlockColor(id);
                gfx.fill(xrayListX + 4, ry + 3, xrayListX + 9, ry + 8, bCol);

                String bName = trimTextStart(VntXrayRenderer.getLocalizedBlockName(id), xrayListW - 26);
                gfx.text(this.font, bName, xrayListX + 12, ry + 2, VntUiTheme.WHITE_SILVER);

                int delX = xrayListX + xrayListW - 12;
                boolean delHov = isRowHovered(delX, ry, 11, rowH, mx, my);
                gfx.text(this.font, "✕", delX + 2, ry + 2, delHov ? VntUiTheme.RED_BRIGHT : VntUiTheme.TEXT_DIM);
                hits.add(new HitBox(2000 + i, delX, ry, 11, rowH, 0, 0, 0));
            }
        }
        gfx.disableScissor();

        if (maxScroll > 0) {
            int barH = Math.max(8, (xrayListH - 2) * visibleRows / Math.max(1, cfg.xrayBlocks.size()));
            int barY = xrayListY + 1 + (xrayListH - 2 - barH) * xrayScroll / maxScroll;
            gfx.fill(xrayListX + xrayListW - 2, barY, xrayListX + xrayListW - 1, barY + barH, VntUiTheme.RED_CORE);
        }

        int botY = y + h - 17;
        drawMiniBtn(gfx, 41, x + 6, botY, halfW, 13, "Стандарт", mx, my);
        drawMiniBtn(gfx, 42, x + 6 + halfW + 3, botY, w - 15 - halfW, 13, "Очистить", mx, my);
    }

    private void drawColumn3QolBoosts(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "ВИЗУАЛ & ПРОФИЛЬ");
        int cy = y + 19;

        // Player Nick + Level Banner (matching Restricted Mode display)
        String curNick = resolveShownPlayerNick();
        int lvl = VntRemoteSync.getDetectedLevel();
        VntUiTheme.fillRounded(gfx, x + 6, cy, w - 12, 14, 0xFF14101A);
        VntUiTheme.drawRoundedOutline(gfx, x + 6, cy, w - 12, 14, 0xFF3D1925);
        String fullProfile = "§f" + curNick + (lvl > 0 ? (" §8• §7Уровень: §e" + lvl) : "");
        if (this.font.width(fullProfile) > w - 20) {
            fullProfile = "§f" + trimTextStart(curNick, 74) + (lvl > 0 ? (" §8• §7Ур. §e" + lvl) : "");
        }
        gfx.centeredText(this.font, fullProfile, x + w / 2, cy + 3, VntUiTheme.WHITE_PURE);
        cy += 16;

        drawToggleRow(gfx, 50, x + 6, cy, w - 12, 13, "FullBright", cfg.fullBright, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Яркое освещение в шахтах и ночью (Gamma)";
        }
        cy += 15;

        drawToggleRow(gfx, 56, x + 6, cy, w - 12, 13, "Анти-слепота", cfg.antiBlind, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Убирает чёрный туман от эффектов Слепоты и Тьмы";
        }
        cy += 15;

        drawToggleRow(gfx, 51, x + 6, cy, w - 12, 13, "AutoSprint", cfg.autoSprint, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Автоматическое удержание клавиши бега";
        }
        cy += 15;

        drawToggleRow(gfx, 52, x + 6, cy, w - 12, 13, "Без частиц блоков", cfg.noBreakParticles, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Убирает осколки при ломании блоков — повышает FPS";
        }
        cy += 15;

        drawToggleRow(gfx, 53, x + 6, cy, w - 12, 13, "Низкий огонь", cfg.lowFire, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Low Fire — опускает пламя на экране в PvP";
        }
        cy += 15;

        drawToggleRow(gfx, 54, x + 6, cy, w - 12, 13, "Без тряски экрана", cfg.noHurtCam, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "No HurtCam — отключает покачивание камеры при уроне";
        }
        cy += 15;

        drawToggleRow(gfx, 55, x + 6, cy, w - 12, 13, "Склейка спама", cfg.chatStackDuplicates, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 13, mx, my)) {
            hoverTooltip = "Объединяет повторяющиеся сообщения чата в [x2], [x3]";
        }
        cy += 15;

        drawToggleRow(gfx, 18, x + 6, cy, w - 12, 13, "Оверлей HUD", cfg.showHud, mx, my);
        cy += 15;

        gfx.horizontalLine(x + 6, x + w - 7, cy, 0xFF261922);
        cy += 3;

        boolean savedOk = System.currentTimeMillis() < contactsSavedUntilMs;
        gfx.text(this.font, savedOk ? "§aКонтакты сохранены" : "§7Соцсети §8(по желанию):", x + 7, cy, VntUiTheme.TEXT_MUTED);
        cy += 10;

        boolean hasTg = cfg.contactTelegram != null && !cfg.contactTelegram.isEmpty();
        gfx.text(this.font, "§7TG", x + 7, cy + 3, VntUiTheme.TEXT_MUTED);
        drawSocialInputField(gfx, 141, x + 22, cy, hasTg ? (w - 44) : (w - 28), 14,
                editingTextTarget == 6, cfg.contactTelegram, "§8@telegram", mx, my);
        if (hasTg) {
            drawMiniBtn(gfx, 146, x + w - 20, cy, 14, 14, "✕", mx, my);
        }
        cy += 16;

        boolean hasDs = cfg.contactDiscord != null && !cfg.contactDiscord.isEmpty();
        gfx.text(this.font, "§7DS", x + 7, cy + 3, VntUiTheme.TEXT_MUTED);
        drawSocialInputField(gfx, 142, x + 22, cy, hasDs ? (w - 44) : (w - 28), 14,
                editingTextTarget == 7, cfg.contactDiscord, "§8discord", mx, my);
        if (hasDs) {
            drawMiniBtn(gfx, 147, x + w - 20, cy, 14, 14, "✕", mx, my);
        }
        cy += 16;

        drawMiniBtn(gfx, 143, x + 6, cy, w - 12, 14, "Сохранить контакты", mx, my);
    }

    private void drawTabMinimapSettings(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "HD МИНИ-КАРТА ЛОКАЦИИ");
        int cy = y + 22;

        drawToggleRow(gfx, 90, x + 6, cy, w - 12, 17, "Мини-карта на экране", cfg.minimapEnabled, mx, my);
        cy += 21;

        int halfW = (w - 16) / 2;
        drawMiniToggleChip(gfx, 91, x + 6, cy, halfW, 16, "2D Головы", cfg.minimapShowHeads, mx, my);
        drawMiniToggleChip(gfx, 92, x + 6 + halfW + 4, cy, w - 16 - halfW, 16, "Ники игроков", cfg.minimapShowNames, mx, my);
        cy += 20;

        drawMiniToggleChip(gfx, 93, x + 6, cy, halfW, 16, "Вращение", cfg.minimapRotate, mx, my);
        drawMiniToggleChip(gfx, 94, x + 6 + halfW + 4, cy, w - 16 - halfW, 16, "Коорд. X Y Z", cfg.minimapShowCoords, mx, my);
        cy += 21;

        String scanLbl = switch (cfg.minimapScanMode) {
            case 0 -> "Скан блоков: §fАвто (Улица+Шахты)";
            case 1 -> "Скан блоков: §cСрез уровня Y";
            default -> "Скан блоков: §7Поверхность";
        };
        drawCycleRow(gfx, 98, x + 6, cy, w - 12, 17, scanLbl, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 17, mx, my)) {
            hoverTooltip = "Реальное 3D-сканирование блоков (пробивает барьеры в небе и показывает шахты/этажи)";
        }
        cy += 23;

        gfx.text(this.font, "Отдаление: §f" + cfg.minimapZoomBlocks + " §7м", x + 7, cy + 2, VntUiTheme.TEXT_MUTED);
        String zOutTxt = (capturingBindSlot == 6) ? "§e..." : ("-:" + VntConfig.formatBind(cfg.minimapZoomOutBind));
        String zInTxt  = (capturingBindSlot == 7) ? "§e..." : ("+:" + VntConfig.formatBind(cfg.minimapZoomInBind));
        drawMiniBtn(gfx, 991, x + w - 90, cy, 40, 13, trimTextStart(zOutTxt, 36), mx, my);
        drawMiniBtn(gfx, 992, x + w - 46, cy, 40, 13, trimTextStart(zInTxt, 36), mx, my);
        if (isRowHovered(x + w - 90, cy, 84, 13, mx, my)) {
            hoverTooltip = "Клавиши отдаления (-) и приближения (+) мини-карты в игре";
        }
        cy += 15;
        drawSliderBar(gfx, 95, x + 7, cy, w - 14, cfg.minimapZoomBlocks, 16.0, 240.0, false);
        cy += 17;

        gfx.text(this.font, "Размер окна: §f" + cfg.minimapSize + " §7px", x + 7, cy, VntUiTheme.TEXT_MUTED);
        cy += 12;
        drawSliderBar(gfx, 96, x + 7, cy, w - 14, cfg.minimapSize, 72.0, 176.0, false);
        cy += 18;

        drawActionBtn(gfx, 97, x + 6, cy, w - 12, 18, "✥ Двигать / Зум в чате (T)", false, mx, my);
        if (isRowHovered(x + 6, cy, w - 12, 18, mx, my)) {
            hoverTooltip = "В открытом чате (T) перетаскивай карту мышкой, жми [-] [+] или крути колесо для зума";
        }
        cy += 23;

        gfx.centeredText(this.font, "§8Честная видимость игроков включена постоянно", x + w / 2, cy + 2, VntUiTheme.TEXT_DIM);
    }

    private void drawTabMinimapRadar(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        List<VntMinimapRenderer.NearbyPlayerEntry> nearby = VntAddonClient.MINIMAP.getNearbyPlayers(mc, 260.0);

        drawCardFrame(gfx, x, y, w, h, "ИГРОКИ РЯДОМ (" + nearby.size() + ")");

        radarListX = x + 6;
        radarListY = y + 22;
        radarListW = w - 12;
        radarListH = h - 28;

        VntUiTheme.fillRounded(gfx, radarListX, radarListY, radarListW, radarListH, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, radarListX, radarListY, radarListW, radarListH, VntUiTheme.BORDER_SUBTLE);

        int rowH = 20;
        int visRows = Math.max(1, radarListH / rowH);
        int maxScroll = Math.max(0, nearby.size() - visRows);
        radarScroll = Math.max(0, Math.min(maxScroll, radarScroll));

        gfx.enableScissor(radarListX + 1, radarListY + 1, radarListX + radarListW - 1, radarListY + radarListH - 1);
        if (nearby.isEmpty()) {
            gfx.centeredText(this.font, "§8Поблизости нет других игроков",
                    radarListX + radarListW / 2, radarListY + radarListH / 2 - 4, VntUiTheme.TEXT_DIM);
        } else {
            for (int i = radarScroll; i < nearby.size() && (i - radarScroll) < visRows; i++) {
                VntMinimapRenderer.NearbyPlayerEntry pe = nearby.get(i);
                int ry = radarListY + 2 + (i - radarScroll) * rowH;

                VntConfig.PlayerTagEntry existing = cfg.findPlayerTag(pe.name());
                boolean isClan  = (existing != null && existing.role == 0);
                boolean isEnemy = (existing != null && existing.role == 1);

                boolean hov = isRowHovered(radarListX + 2, ry, radarListW - 6, rowH - 2, mx, my);
                VntUiTheme.fillRounded(gfx, radarListX + 3, ry, radarListW - 7, rowH - 2,
                        hov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW);

                int headX = radarListX + 7;
                int headY = ry + 3;
                int rimCol = existing != null ? VntPlayerTags.getArgbColor(existing.colorIndex) : VntUiTheme.WHITE_PURE;
                gfx.fill(headX - 1, headY - 1, headX + 13, headY + 13, rimCol);
                PlayerFaceExtractor.extractRenderState(gfx, pe.skin(), headX, headY, 12);

                String arrow = pe.dy() >= 5 ? "§c▲" : (pe.dy() <= -5 ? "§7▼" : "");
                String labelStr = trimTextStart(pe.name(), 92) + " §7" + String.format(Locale.US, "%.0fм", pe.dist()) + arrow;
                gfx.text(this.font, labelStr, headX + 16, ry + 5,
                        existing != null ? rimCol : VntUiTheme.WHITE_PURE);

                // Quick 1-click Clan / Enemy buttons right on nearby radar row!
                int btnEnemyX = radarListX + radarListW - 38;
                int btnClanX  = btnEnemyX - 34;
                drawMiniToggleChip(gfx, 8000 + i, btnClanX,  ry + 2, 32, 14, "Клан", isClan,  mx, my);
                drawMiniToggleChip(gfx, 8200 + i, btnEnemyX, ry + 2, 32, 14, "Враг", isEnemy, mx, my);
            }
        }
        gfx.disableScissor();

        if (maxScroll > 0) {
            int barH = Math.max(10, (radarListH - 4) * visRows / Math.max(1, nearby.size()));
            int barY = radarListY + 2 + (radarListH - 4 - barH) * radarScroll / maxScroll;
            gfx.fill(radarListX + radarListW - 3, barY, radarListX + radarListW - 1, barY + barH, VntUiTheme.RED_CORE);
        }
    }

    private void drawTabPlayersEditor(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "ДОБАВИТЬ СОКЛАНА / МЕТКУ");
        int cy = y + 21;

        drawToggleRow(gfx, 110, x + 6, cy, w - 12, 16, "Метки игроков активны", cfg.playerTagsEnabled, mx, my);
        cy += 19;

        drawMiniToggleChip(gfx, 111, x + 6,   cy, 74, 14, "Над головой", cfg.playerTagsIn3d,      mx, my);
        drawMiniToggleChip(gfx, 112, x + 83,  cy, 74, 14, "В списке Tab", cfg.playerTagsInTab,    mx, my);
        drawMiniToggleChip(gfx, 113, x + 160, cy, 74, 14, "На карте",     cfg.playerTagsMinimap,  mx, my);
        cy += 18;

        gfx.text(this.font, "Никнейм игрока:", x + 7, cy, VntUiTheme.TEXT_MUTED);
        cy += 11;

        boolean edName = (editingTextTarget == 4);
        int boxW = w - 12;
        boolean nHov = isRowHovered(x + 6, cy, boxW, 15, mx, my);
        VntUiTheme.fillRounded(gfx, x + 6, cy, boxW, 15, edName ? 0xFF38101C : (nHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
        VntUiTheme.drawRoundedOutline(gfx, x + 6, cy, boxW, 15, edName ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
        String rawNameShown = edName ? (textEditBuf + "_") : (draftTagName.isEmpty() ? "§8Введи ник (Ctrl+V)..." : draftTagName);
        gfx.text(this.font, edName ? trimTextEnd(rawNameShown, boxW - 8) : trimTextStart(rawNameShown, boxW - 8),
                x + 10, cy + 4, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(114, x + 6, cy, boxW, 15, 3, 0, 0));
        cy += 18;

        int halfW = (w - 16) / 2;
        drawMiniToggleChip(gfx, 115, x + 6, cy, halfW, 15, "★ Соклан (Иконка VNT)", draftTagRole == 0, mx, my);
        drawMiniToggleChip(gfx, 116, x + 6 + halfW + 4, cy, w - 16 - halfW, 15, "⚔ Враг / Своя метка", draftTagRole == 1, mx, my);
        cy += 19;

        gfx.text(this.font, "Слово с цветным фоном:", x + 7, cy + 2, VntUiTheme.TEXT_MUTED);
        drawMiniToggleChip(gfx, 118, x + w - 70, cy, 64, 12, "Цвет ника", draftColorNick, mx, my);
        cy += 14;

        boolean edBadge = (editingTextTarget == 5);
        boolean bHov = isRowHovered(x + 6, cy, boxW, 15, mx, my);
        VntUiTheme.fillRounded(gfx, x + 6, cy, boxW, 15, edBadge ? 0xFF38101C : (bHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
        VntUiTheme.drawRoundedOutline(gfx, x + 6, cy, boxW, 15, edBadge ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
        String rawBadgeShown = edBadge
                ? (textEditBuf + "_")
                : (draftTagBadge.isEmpty() ? "§8пусто = без плашки (напр. ВРАГ, ЛИДЕР)" : draftTagBadge);
        gfx.text(this.font, edBadge ? trimTextEnd(rawBadgeShown, boxW - 8) : trimTextStart(rawBadgeShown, boxW - 8),
                x + 10, cy + 4, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(117, x + 6, cy, boxW, 15, 3, 0, 0));
        cy += 18;

        // 8 Clickable Color Swatches
        gfx.text(this.font, "Цвет метки:", x + 7, cy + 3, VntUiTheme.TEXT_MUTED);
        int swStartX = x + 98;
        for (int cIdx = 0; cIdx < VntPlayerTags.PALETTE.length; cIdx++) {
            int sx = swStartX + cIdx * 17;
            int colArgb = VntPlayerTags.getArgbColor(cIdx);
            boolean sel = (draftTagColor == cIdx);
            boolean sHov = isRowHovered(sx, cy, 14, 13, mx, my);
            if (sel || sHov) {
                gfx.fill(sx - 1, cy - 1, sx + 15, cy + 14, sel ? VntUiTheme.WHITE_PURE : 0x88FFFFFF);
            }
            gfx.fill(sx, cy, sx + 14, cy + 13, 0xFF0A090E);
            gfx.fill(sx + 1, cy + 1, sx + 13, cy + 12, colArgb);
            if (sHov) {
                hoverTooltip = "Цвет: " + VntPlayerTags.getColor(cIdx).title();
            }
            hits.add(new HitBox(120 + cIdx, sx, cy, 14, 13, 0, 0, 0));
        }
        cy += 17;

        // Live In-Game Preview Strip (renders actual VNT font icon + actual colored pill background!)
        VntUiTheme.fillRounded(gfx, x + 6, cy, boxW, 19, 0xFF0B0A0F);
        VntUiTheme.drawRoundedOutline(gfx, x + 6, cy, boxW, 19, VntUiTheme.BORDER_SUBTLE);
        String previewName = (editingTextTarget == 4 && !textEditBuf.isBlank()) ? textEditBuf : draftTagName;
        String previewWord = (editingTextTarget == 5) ? textEditBuf : draftTagBadge;
        Component previewComp = VntPlayerTags.buildPreview(previewName, draftTagRole, draftTagColor, previewWord, draftColorNick);
        int pw = this.font.width(previewComp);
        gfx.enableScissor(x + 8, cy + 1, x + boxW - 2, cy + 18);
        gfx.text(this.font, previewComp, x + 6 + Math.max(4, (boxW - pw) / 2), cy + 6, VntUiTheme.WHITE_PURE);
        gfx.disableScissor();
        cy += 23;

        drawActionBtn(gfx, 119, x + 6, cy, boxW, 18, "+ Сохранить метку игрока", false, mx, my);
        cy += 21;

        gfx.centeredText(this.font, "§8Строго ванильная видимость (без шифта/инвиза)", x + w / 2, cy, VntUiTheme.TEXT_DIM);
    }

    private void drawTabPlayersList(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        int total = cfg.playerTags != null ? cfg.playerTags.size() : 0;
        int clans = 0;
        int enemies = 0;
        List<Integer> filteredIndices = new ArrayList<>();
        if (cfg.playerTags != null) {
            for (int i = 0; i < cfg.playerTags.size(); i++) {
                VntConfig.PlayerTagEntry t = cfg.playerTags.get(i);
                if (t == null) continue;
                if (t.role == 0) clans++; else enemies++;
                if (tagFilterMode == 1 && t.role != 0) continue;
                if (tagFilterMode == 2 && t.role != 1) continue;
                filteredIndices.add(i);
            }
        }

        drawCardFrame(gfx, x, y, w, h, "СОКЛАНЫ & ВРАГИ (" + total + ")");
        int cy = y + 21;

        drawMiniToggleChip(gfx, 130, x + 6,   cy, 74, 14, "Все (" + total + ")",      tagFilterMode == 0, mx, my);
        drawMiniToggleChip(gfx, 131, x + 83,  cy, 74, 14, "Клан (" + clans + ")",     tagFilterMode == 1, mx, my);
        drawMiniToggleChip(gfx, 132, x + 160, cy, 74, 14, "Враги (" + enemies + ")",  tagFilterMode == 2, mx, my);
        cy += 18;

        tagListX = x + 6;
        tagListY = cy;
        tagListW = w - 12;
        tagListH = (y + h - 6) - cy;

        VntUiTheme.fillRounded(gfx, tagListX, tagListY, tagListW, tagListH, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, tagListX, tagListY, tagListW, tagListH, VntUiTheme.BORDER_SUBTLE);

        int rowH = 20;
        int visRows = Math.max(1, tagListH / rowH);
        int maxScroll = Math.max(0, filteredIndices.size() - visRows);
        tagListScroll = Math.max(0, Math.min(maxScroll, tagListScroll));

        gfx.enableScissor(tagListX + 1, tagListY + 1, tagListX + tagListW - 1, tagListY + tagListH - 1);
        if (filteredIndices.isEmpty()) {
            gfx.centeredText(this.font, "§8Список пуст — добавь слева или во вкладке КАРТА",
                    tagListX + tagListW / 2, tagListY + tagListH / 2 - 4, VntUiTheme.TEXT_DIM);
        } else {
            for (int row = tagListScroll; row < filteredIndices.size() && (row - tagListScroll) < visRows; row++) {
                int realIdx = filteredIndices.get(row);
                VntConfig.PlayerTagEntry entry = cfg.playerTags.get(realIdx);
                int ry = tagListY + 2 + (row - tagListScroll) * rowH;

                boolean rHov = isRowHovered(tagListX + 3, ry, tagListW - 7, rowH - 2, mx, my);
                VntUiTheme.fillRounded(gfx, tagListX + 3, ry, tagListW - 7, rowH - 2,
                        rHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW);

                // 1. Enable switch
                int swX = tagListX + 6;
                boolean swHov = isRowHovered(swX, ry + 2, 20, 14, mx, my);
                VntUiTheme.drawSwitch(gfx, swX, ry + 4, entry.enabled, swHov);
                hits.add(new HitBox(9000 + realIdx, swX, ry + 2, 20, 14, 0, 0, 0));

                // 2. Live rendered badge + nickname (click to load into editor!)
                int prevX = swX + 23;
                int prevW = tagListW - 96;
                Component comp = VntPlayerTags.buildPreview(entry.name, entry.role, entry.colorIndex, entry.badgeText, entry.colorNick);
                gfx.enableScissor(prevX, ry + 1, prevX + prevW, ry + rowH - 2);
                gfx.text(this.font, comp, prevX + 2, ry + 5, entry.enabled ? VntUiTheme.WHITE_PURE : VntUiTheme.TEXT_DIM);
                gfx.disableScissor();
                if (isRowHovered(prevX, ry + 2, prevW, 14, mx, my)) {
                    hoverTooltip = "Нажми, чтобы редактировать [" + entry.name + "] слева";
                }
                hits.add(new HitBox(9100 + realIdx, prevX, ry + 2, prevW, 14, 0, 0, 0));

                // 3. Color cycle swatch
                int colX = tagListX + tagListW - 65;
                int cArgb = VntPlayerTags.getArgbColor(entry.colorIndex);
                boolean cHov = isRowHovered(colX, ry + 3, 12, 12, mx, my);
                gfx.fill(colX - 1, ry + 2, colX + 13, ry + 16, cHov ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
                gfx.fill(colX, ry + 3, colX + 12, ry + 15, cArgb);
                if (cHov) {
                    hoverTooltip = "Сменить цвет (" + VntPlayerTags.getColor(entry.colorIndex).title() + ")";
                }
                hits.add(new HitBox(9200 + realIdx, colX, ry + 2, 13, 14, 0, 0, 0));

                // 4. Role chip (Клан <-> Враг)
                int roleX = colX + 15;
                drawMiniToggleChip(gfx, 9300 + realIdx, roleX, ry + 2, 33, 14,
                        entry.role == 0 ? "Клан" : "Враг", entry.role == 0, mx, my);

                // 5. Delete [✕]
                int delX = roleX + 35;
                boolean delHov = isRowHovered(delX, ry + 2, 12, 14, mx, my);
                gfx.text(this.font, "✕", delX + 2, ry + 5, delHov ? VntUiTheme.RED_BRIGHT : VntUiTheme.TEXT_DIM);
                hits.add(new HitBox(9400 + realIdx, delX, ry + 2, 12, 14, 0, 0, 0));
            }
        }
        gfx.disableScissor();

        if (maxScroll > 0) {
            int barH = Math.max(10, (tagListH - 4) * visRows / Math.max(1, filteredIndices.size()));
            int barY = tagListY + 2 + (tagListH - 4 - barH) * tagListScroll / maxScroll;
            gfx.fill(tagListX + tagListW - 3, barY, tagListX + tagListW - 1, barY + barH, VntUiTheme.RED_CORE);
        }
    }

    private void drawTab2SplitChats(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "РАЗДЕЛЕНИЕ ЧАТОВ");
        int cy = y + 21;

        drawToggleRow(gfx, 80, x + 6, cy, w - 84, 17, "Отдельные окна", cfg.splitChatEnabled, mx, my);
        drawActionBtn(gfx, 81, x + w - 74, cy, 68, 17, "+ Окно", false, mx, my);
        cy += 20;

        gfx.text(this.font, "Позиция и размер окон:", x + 7, cy + 3, VntUiTheme.TEXT_MUTED);
        drawMiniBtn(gfx, 82, x + w - 74, cy, 68, 14, "✥ Двигать (T)", mx, my);
        cy += 17;

        chatListX = x + 6;
        chatListY = cy;
        chatListW = w - 12;
        chatListH = (y + h - 6) - cy;

        VntUiTheme.fillRounded(gfx, chatListX, chatListY, chatListW, chatListH, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, chatListX, chatListY, chatListW, chatListH, VntUiTheme.BORDER_SUBTLE);

        int cardH = 38;
        int visCards = Math.max(1, chatListH / cardH);
        int maxScroll = Math.max(0, cfg.chatWindows.size() - visCards);
        chatWinScroll = Math.max(0, Math.min(maxScroll, chatWinScroll));

        gfx.enableScissor(chatListX + 1, chatListY + 1, chatListX + chatListW - 1, chatListY + chatListH - 1);
        if (cfg.chatWindows.isEmpty()) {
            gfx.centeredText(this.font, "§8Нажми [+ Окно], чтобы добавить чат",
                    chatListX + chatListW / 2, chatListY + chatListH / 2 - 4, VntUiTheme.TEXT_DIM);
        } else {
            for (int i = chatWinScroll; i < cfg.chatWindows.size() && (i - chatWinScroll) < visCards; i++) {
                VntConfig.ChatFilterWindow cw = cfg.chatWindows.get(i);
                int ry = chatListY + 2 + (i - chatWinScroll) * cardH;
                int cwW = chatListW - 6;

                VntUiTheme.fillRounded(gfx, chatListX + 3, ry, cwW, cardH - 2, VntUiTheme.BG_ROW);
                VntUiTheme.drawRoundedOutline(gfx, chatListX + 3, ry, cwW, cardH - 2, cw.enabled ? VntUiTheme.RED_DARK_RIM : VntUiTheme.BORDER_SUBTLE);

                int topY = ry + 3;
                int swX = chatListX + 6;
                boolean swHov = isRowHovered(swX, topY, 20, 14, mx, my);
                VntUiTheme.drawSwitch(gfx, swX, topY + 2, cw.enabled, swHov);
                hits.add(new HitBox(7000 + i, swX, topY, 20, 14, 0, 0, 0));

                int titleX = swX + 23;
                int titleW = 86;
                boolean edTitle = (editingTextTarget == 2000 + i);
                boolean tHov = isRowHovered(titleX, topY, titleW, 14, mx, my);
                VntUiTheme.fillRounded(gfx, titleX, topY, titleW, 14, edTitle ? 0xFF38101C : (tHov ? VntUiTheme.BG_ROW_HOV : 0xFF111016));
                VntUiTheme.drawRoundedOutline(gfx, titleX, topY, titleW, 14, edTitle ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
                String tRaw = edTitle ? (textEditBuf + "_") : cw.title;
                gfx.text(this.font, edTitle ? trimTextEnd(tRaw, titleW - 6) : trimTextStart(tRaw, titleW - 6),
                        titleX + 4, topY + 3, VntUiTheme.WHITE_PURE);
                hits.add(new HitBox(7100 + i, titleX, topY, titleW, 14, 3, 0, 0));

                int hideX = titleX + titleW + 3;
                int hideW = 68;
                drawMiniToggleChip(gfx, 7200 + i, hideX, topY, hideW, 14,
                        cw.hideFromMain ? "Только тут" : "Дубль", cw.hideFromMain, mx, my);

                int pinX = hideX + hideW + 2;
                drawMiniToggleChip(gfx, 7300 + i, pinX, topY, 17, 14, "24/7", cw.alwaysVisible, mx, my);
                if (isRowHovered(pinX, topY, 17, 14, mx, my)) {
                    hoverTooltip = cw.alwaysVisible ? "Окно закреплено постоянно" : "Скрывать через 10 сек без новых сообщений";
                }

                int delX = pinX + 19;
                boolean delHov = isRowHovered(delX, topY, 12, 14, mx, my);
                gfx.text(this.font, "✕", delX + 2, topY + 3, delHov ? VntUiTheme.RED_BRIGHT : VntUiTheme.TEXT_DIM);
                hits.add(new HitBox(7400 + i, delX, topY, 12, 14, 0, 0, 0));

                int botY = ry + 19;
                gfx.text(this.font, "Слова:", chatListX + 7, botY + 3, VntUiTheme.TEXT_MUTED);
                int kwX = chatListX + 43;
                int kwW = cwW - 43;
                boolean edKw = (editingTextTarget == 3000 + i);
                boolean kwHov = isRowHovered(kwX, botY, kwW, 14, mx, my);
                VntUiTheme.fillRounded(gfx, kwX, botY, kwW, 14, edKw ? 0xFF38101C : (kwHov ? VntUiTheme.BG_ROW_HOV : 0xFF111016));
                VntUiTheme.drawRoundedOutline(gfx, kwX, botY, kwW, 14, edKw ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);

                String kwRaw = edKw ? (textEditBuf + "_") : (cw.keywords.isEmpty() ? "§8слово1, слово2..." : cw.keywords);
                gfx.text(this.font, edKw ? trimTextEnd(kwRaw, kwW - 6) : trimTextStart(kwRaw, kwW - 6),
                        kwX + 4, botY + 3, edKw ? VntUiTheme.WHITE_PURE : (cw.enabled ? VntUiTheme.WHITE_SILVER : VntUiTheme.TEXT_DIM));
                hits.add(new HitBox(7500 + i, kwX, botY, kwW, 14, 3, 0, 0));
            }
        }
        gfx.disableScissor();

        if (maxScroll > 0) {
            int barH = Math.max(10, (chatListH - 4) * visCards / Math.max(1, cfg.chatWindows.size()));
            int barY = chatListY + 2 + (chatListH - 4 - barH) * chatWinScroll / maxScroll;
            gfx.fill(chatListX + chatListW - 3, barY, chatListX + chatListW - 1, barY + barH, VntUiTheme.RED_CORE);
        }
    }

    private void drawTab2BindsAndAutoMsg(GuiGraphicsExtractor gfx, VntConfig cfg, int x, int y, int w, int h, int mx, int my) {
        drawCardFrame(gfx, x, y, w, h, "БИНДЫ & АВТО-ЧАТ");
        int cy = y + 21;

        gfx.text(this.font, "Бинды клавиш на команды:", x + 7, cy + 2, VntUiTheme.TEXT_MUTED);
        drawMiniBtn(gfx, 60, x + w - 64, cy, 58, 13, "+ Бинд", mx, my);
        cy += 15;

        bindListX = x + 6;
        bindListY = cy;
        bindListW = w - 12;
        bindListH = 76;

        VntUiTheme.fillRounded(gfx, bindListX, bindListY, bindListW, bindListH, VntUiTheme.BG_LIST);
        VntUiTheme.drawRoundedOutline(gfx, bindListX, bindListY, bindListW, bindListH, VntUiTheme.BORDER_SUBTLE);

        int rowH = 18;
        int visBinds = bindListH / rowH;
        int maxBindScroll = Math.max(0, cfg.commandBinds.size() - visBinds);
        bindScroll = Math.max(0, Math.min(maxBindScroll, bindScroll));

        gfx.enableScissor(bindListX + 1, bindListY + 1, bindListX + bindListW - 1, bindListY + bindListH - 1);
        if (cfg.commandBinds.isEmpty()) {
            gfx.centeredText(this.font, "§8Нет биндов (+ Бинд)",
                    bindListX + bindListW / 2, bindListY + bindListH / 2 - 4, VntUiTheme.TEXT_DIM);
        } else {
            for (int i = bindScroll; i < cfg.commandBinds.size() && (i - bindScroll) < visBinds; i++) {
                VntConfig.CommandBind b = cfg.commandBinds.get(i);
                int ry = bindListY + 2 + (i - bindScroll) * rowH;

                int swX = bindListX + 4;
                boolean swHov = isRowHovered(swX, ry, 20, 14, mx, my);
                VntUiTheme.drawSwitch(gfx, swX, ry + 2, b.enabled, swHov);
                hits.add(new HitBox(3000 + i, swX, ry, 20, 14, 0, 0, 0));

                int kx = swX + 23;
                int kw = 44;
                boolean capThis = (capturingBindSlot == 1000 + i);
                boolean kHov = isRowHovered(kx, ry, kw, 14, mx, my);
                VntUiTheme.fillRounded(gfx, kx, ry, kw, 14, capThis ? 0xFF38101C : (kHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
                VntUiTheme.drawRoundedOutline(gfx, kx, ry, kw, 14, capThis ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
                String kTxt = capThis ? "§e..." : VntConfig.formatBind(b.keyCode);
                gfx.centeredText(this.font, trimTextStart(kTxt, kw - 4), kx + kw / 2, ry + 3, VntUiTheme.WHITE_PURE);
                hits.add(new HitBox(4000 + i, kx, ry, kw, 14, 0, 0, 0));

                int cmdX = kx + kw + 3;
                int cmdW = bindListW - (cmdX - bindListX) - 16;
                boolean edThis = (editingTextTarget == 1000 + i);
                boolean cmdHov = isRowHovered(cmdX, ry, cmdW, 14, mx, my);
                VntUiTheme.fillRounded(gfx, cmdX, ry, cmdW, 14, edThis ? 0xFF38101C : (cmdHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
                VntUiTheme.drawRoundedOutline(gfx, cmdX, ry, cmdW, 14, edThis ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);

                String rawCmd = edThis ? (textEditBuf + "_") : (b.command.isEmpty() ? "§8/команда или текст" : b.command);
                String shownCmd = edThis ? trimTextEnd(rawCmd, cmdW - 6) : trimTextStart(rawCmd, cmdW - 6);
                gfx.text(this.font, shownCmd, cmdX + 4, ry + 3, edThis ? VntUiTheme.WHITE_PURE : (b.enabled ? VntUiTheme.WHITE_SILVER : VntUiTheme.TEXT_DIM));
                hits.add(new HitBox(5000 + i, cmdX, ry, cmdW, 14, 3, 0, 0));

                int dx = cmdX + cmdW + 2;
                boolean dHov = isRowHovered(dx, ry, 12, 14, mx, my);
                gfx.text(this.font, "✕", dx + 2, ry + 3, dHov ? VntUiTheme.RED_BRIGHT : VntUiTheme.TEXT_DIM);
                hits.add(new HitBox(6000 + i, dx, ry, 12, 14, 0, 0, 0));
            }
        }
        gfx.disableScissor();

        if (maxBindScroll > 0) {
            int barH = Math.max(10, (bindListH - 4) * visBinds / Math.max(1, cfg.commandBinds.size()));
            int barY = bindListY + 2 + (bindListH - 4 - barH) * bindScroll / maxBindScroll;
            gfx.fill(bindListX + bindListW - 3, barY, bindListX + bindListW - 1, barY + barH, VntUiTheme.RED_CORE);
        }

        cy += bindListH + 6;
        gfx.horizontalLine(x + 6, x + w - 7, cy - 2, VntUiTheme.BORDER_SUBTLE);
        cy += 3;

        String autoLabel = cfg.autoMsgEnabled
                ? ("Авто-сообщение §c[" + VntAddonClient.MACROS.formatCountdown(cfg) + "]")
                : "Авто-сообщение (1–7 мин)";
        drawToggleRow(gfx, 70, x + 6, cy, w - 12, 16, autoLabel, cfg.autoMsgEnabled, mx, my);
        cy += 19;

        gfx.text(this.font,
                String.format(Locale.US, "Интервал: §f%.1f §7мин", cfg.autoMsgIntervalMin), x + 7, cy + 2, VntUiTheme.TEXT_MUTED);
        drawMiniBtn(gfx, 71, x + w - 58, cy, 52, 12, "±" + cfg.autoMsgJitterSec + " сек", mx, my);
        cy += 13;

        drawSliderBar(gfx, 72, x + 7, cy, w - 14, cfg.autoMsgIntervalMin, 1.0, 7.0, false);
        cy += 13;

        gfx.text(this.font, "Текст сообщения (Ctrl+V):", x + 7, cy, VntUiTheme.TEXT_MUTED);
        cy += 11;

        boolean edAuto = (editingTextTarget == 2);
        int msgW = w - 12;
        boolean msgHov = isRowHovered(x + 6, cy, msgW, 15, mx, my);
        VntUiTheme.fillRounded(gfx, x + 6, cy, msgW, 15, edAuto ? 0xFF38101C : (msgHov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW));
        VntUiTheme.drawRoundedOutline(gfx, x + 6, cy, msgW, 15, edAuto ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);

        String rawMsg = edAuto ? (textEditBuf + "_") : (cfg.autoMsgText.isEmpty() ? "§8Введите сообщение..." : cfg.autoMsgText);
        String shownMsg = edAuto ? trimTextEnd(rawMsg, msgW - 8) : trimTextStart(rawMsg, msgW - 8);
        gfx.text(this.font, shownMsg, x + 10, cy + 4, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(73, x + 6, cy, msgW, 15, 3, 0, 0));
        cy += 18;

        int bHalf = (w - 15) / 2;
        drawActionBtn(gfx, 74, x + 6, cy, bHalf, 16, "Вставить буфер", false, mx, my);
        drawActionBtn(gfx, 75, x + 6 + bHalf + 3, cy, w - 15 - bHalf, 16, "Отправить тест", false, mx, my);
    }

    private static boolean isRowHovered(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private String trimTextStart(String s, int maxWidth) {
        if (s == null) return "";
        if (this.font.width(s) <= maxWidth) return s;
        String cur = s;
        while (cur.length() > 1 && this.font.width(cur + "..") > maxWidth) {
            cur = cur.substring(0, cur.length() - 1);
        }
        return cur + "..";
    }

    private String trimTextEnd(String s, int maxWidth) {
        if (s == null) return "";
        if (this.font.width(s) <= maxWidth) return s;
        String cur = s;
        while (cur.length() > 1 && this.font.width(cur) > maxWidth) {
            cur = cur.substring(1);
        }
        return cur;
    }

    private void drawCardFrame(GuiGraphicsExtractor gfx, int x, int y, int w, int h, String title) {
        VntUiTheme.fillRounded(gfx, x, y, w, h, VntUiTheme.BG_CARD);
        VntUiTheme.fillRoundedGrad(gfx, x + 1, y + 1, w - 2, 17, 0xFF1B0E14, 0xFF121016);
        VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, VntUiTheme.BORDER_SUBTLE);
        gfx.fill(x + 6, y + 5, x + 8, y + 13, VntUiTheme.RED_BRIGHT);
        gfx.text(this.font, "§f" + title, x + 12, y + 5, VntUiTheme.WHITE_PURE);
    }

    private void drawToggleRow(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, boolean state, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        int bg = state ? VntUiTheme.BG_ROW_ON : (hov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW);
        VntUiTheme.fillRounded(gfx, x, y, w, h, bg);
        VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, state ? 0xFF561826 : (hov ? 0xFF38242C : VntUiTheme.BORDER_SUBTLE));
        if (state) {
            gfx.fill(x + 1, y + 3, x + 3, y + h - 3, VntUiTheme.RED_BRIGHT);
        }

        VntUiTheme.drawSwitch(gfx, x + w - 24, y + (h - 10) / 2, state, hov);
        String safeLabel = trimTextStart(label, Math.max(20, w - 34));
        gfx.text(this.font, safeLabel, x + 6, y + (h - 8) / 2, state ? VntUiTheme.WHITE_PURE : (hov ? VntUiTheme.WHITE_SILVER : VntUiTheme.TEXT_MUTED));
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private void drawCycleRow(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        VntUiTheme.fillRounded(gfx, x, y, w, h, hov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW);
        VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, hov ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
        gfx.text(this.font, label, x + 6, y + (h - 8) / 2, VntUiTheme.WHITE_SILVER);
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private void drawActionBtn(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, boolean danger, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        if (danger) {
            VntUiTheme.fillRoundedGrad(gfx, x, y, w, h, hov ? VntUiTheme.RED_BRIGHT : VntUiTheme.RED_CORE, VntUiTheme.RED_DEEP);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, VntUiTheme.WHITE_PURE);
        } else if (hov) {
            VntUiTheme.fillRoundedGrad(gfx, x, y, w, h, VntUiTheme.RED_CORE, VntUiTheme.RED_DEEP);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, VntUiTheme.WHITE_PURE);
        } else {
            VntUiTheme.fillRounded(gfx, x, y, w, h, 0xFF211319);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, VntUiTheme.RED_CORE);
        }
        gfx.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, VntUiTheme.WHITE_PURE);
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private void drawMiniToggleChip(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, boolean state, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        if (state) {
            VntUiTheme.fillRoundedGrad(gfx, x, y, w, h, VntUiTheme.RED_CORE, VntUiTheme.RED_DEEP);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, 0xAAFFFFFF);
        } else {
            VntUiTheme.fillRounded(gfx, x, y, w, h, hov ? VntUiTheme.BG_ROW_HOV : VntUiTheme.BG_ROW);
            VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, VntUiTheme.BORDER_SUBTLE);
        }
        gfx.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, state ? VntUiTheme.WHITE_PURE : VntUiTheme.TEXT_MUTED);
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private void drawMiniBtn(GuiGraphicsExtractor gfx, int id, int x, int y, int w, int h, String label, int mx, int my) {
        boolean hov = isRowHovered(x, y, w, h, mx, my);
        VntUiTheme.fillRounded(gfx, x, y, w, h, hov ? VntUiTheme.RED_CORE : VntUiTheme.BG_ROW);
        VntUiTheme.drawRoundedOutline(gfx, x, y, w, h, hov ? VntUiTheme.WHITE_PURE : VntUiTheme.BORDER_SUBTLE);
        gfx.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, hov ? VntUiTheme.WHITE_PURE : VntUiTheme.WHITE_SILVER);
        hits.add(new HitBox(id, x, y, w, h, 0, 0, 0));
    }

    private void drawSliderBar(GuiGraphicsExtractor gfx, int id, int x, int y, int w, double val, double min, double max, boolean log) {
        double clamped = Math.max(min, Math.min(max, val));
        double t = log ? (Math.log(clamped / min) / Math.log(max / min)) : ((clamped - min) / (max - min));
        t = Math.max(0.0, Math.min(1.0, t));

        VntUiTheme.fillRounded(gfx, x, y + 3, w, 4, 0xFF22212B);
        int fillW = (int) Math.round(w * t);
        if (fillW > 0) {
            gfx.fill(x, y + 3, x + fillW, y + 7, VntUiTheme.RED_CORE);
        }
        int kx = x + fillW;
        gfx.fill(kx - 3, y + 1, kx + 3, y + 9, VntUiTheme.WHITE_PURE);
        gfx.fill(kx - 1, y + 3, kx + 1, y + 7, VntUiTheme.RED_BRIGHT);
        hits.add(new HitBox(id, x - 3, y - 1, w + 6, 12, 1, min, max));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();

        if (capturingBindSlot != 0 && btn != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            applyCapturedBind(-1 - btn);
            return true;
        }

        if (editingTextTarget != 0) {
            commitTextInput();
        }

        if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                HitBox hb = hits.get(i);
                if (hb.contains(mx, my)) {
                    if (hb.kind == 1) {
                        activeSliderId = hb.id;
                        capturingBindSlot = 0;
                        updateSlider(hb, mx);
                    } else if (hb.kind == 2) {
                        editingTextTarget = 1;
                        textEditBuf = "";
                        capturingBindSlot = 0;
                    } else if (hb.kind == 3) {
                        capturingBindSlot = 0;
                        startTextEditing(hb.id);
                    } else {
                        onButtonHit(hb.id);
                    }
                    return true;
                }
            }
            capturingBindSlot = 0;
        }
        return super.mouseClicked(event, doubled);
    }

    private void startTextEditing(int hitId) {
        VntConfig cfg = VntAddonClient.CONFIG;
        if (hitId == 73) {
            editingTextTarget = 2;
            textEditBuf = cfg.autoMsgText != null ? cfg.autoMsgText : "";
        } else if (hitId == 114) {
            editingTextTarget = 4;
            textEditBuf = draftTagName != null ? draftTagName : "";
        } else if (hitId == 117) {
            editingTextTarget = 5;
            textEditBuf = draftTagBadge != null ? draftTagBadge : "";
        } else if (hitId == 141) {
            editingTextTarget = 6;
            textEditBuf = cfg.contactTelegram != null ? cfg.contactTelegram : "";
        } else if (hitId == 142) {
            editingTextTarget = 7;
            textEditBuf = cfg.contactDiscord != null ? cfg.contactDiscord : "";
        } else if (hitId >= 5000 && hitId < 6000) {
            int idx = hitId - 5000;
            if (idx >= 0 && idx < cfg.commandBinds.size()) {
                editingTextTarget = 1000 + idx;
                textEditBuf = cfg.commandBinds.get(idx).command != null ? cfg.commandBinds.get(idx).command : "";
            }
        } else if (hitId >= 7100 && hitId < 7200) {
            int idx = hitId - 7100;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                editingTextTarget = 2000 + idx;
                textEditBuf = cfg.chatWindows.get(idx).title != null ? cfg.chatWindows.get(idx).title : "";
            }
        } else if (hitId >= 7500 && hitId < 7600) {
            int idx = hitId - 7500;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                editingTextTarget = 3000 + idx;
                textEditBuf = cfg.chatWindows.get(idx).keywords != null ? cfg.chatWindows.get(idx).keywords : "";
            }
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (activeSliderId != 0) {
            for (HitBox hb : hits) {
                if (hb.id == activeSliderId) {
                    updateSlider(hb, event.x());
                    return true;
                }
            }
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (activeSliderId != 0) {
            activeSliderId = 0;
            VntAddonClient.CONFIG.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int dir = scrollY > 0 ? 1 : (scrollY < 0 ? -1 : 0);
        if (dir == 0) return false;

        if (xrayListW > 0 && mouseX >= xrayListX && mouseX <= xrayListX + xrayListW && mouseY >= xrayListY && mouseY <= xrayListY + xrayListH) {
            xrayScroll = Math.max(0, xrayScroll - dir);
            return true;
        }
        if (bindListW > 0 && mouseX >= bindListX && mouseX <= bindListX + bindListW && mouseY >= bindListY && mouseY <= bindListY + bindListH) {
            bindScroll = Math.max(0, bindScroll - dir);
            return true;
        }
        if (chatListW > 0 && mouseX >= chatListX && mouseX <= chatListX + chatListW && mouseY >= chatListY && mouseY <= chatListY + chatListH) {
            chatWinScroll = Math.max(0, chatWinScroll - dir);
            return true;
        }
        if (radarListW > 0 && mouseX >= radarListX && mouseX <= radarListX + radarListW && mouseY >= radarListY && mouseY <= radarListY + radarListH) {
            radarScroll = Math.max(0, radarScroll - dir);
            return true;
        }
        if (tagListW > 0 && mouseX >= tagListX && mouseX <= tagListX + tagListW && mouseY >= tagListY && mouseY <= tagListY + tagListH) {
            tagListScroll = Math.max(0, tagListScroll - dir);
            return true;
        }

        VntConfig cfg = VntAddonClient.CONFIG;
        for (HitBox hb : hits) {
            if (hb.contains(mouseX, mouseY)) {
                if (hb.id == 11 || hb.id == 12) {
                    long win = Minecraft.getInstance().getWindow().handle();
                    boolean shift = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                                 || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
                    boolean ctrl  = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS;
                    double step = shift ? 0.01 : (ctrl ? 1.00 : 0.10);
                    cfg.targetCps = Math.round((cfg.targetCps + dir * step) * 100.0) / 100.0;
                    cfg.save();
                    return true;
                } else if (hb.id == 15) {
                    cfg.jitterMs = Math.max(0, Math.min(250, cfg.jitterMs + dir * 2));
                    cfg.save();
                    return true;
                } else if (hb.id == 35) {
                    cfg.xrayRadius = Math.max(16, Math.min(96, cfg.xrayRadius + dir * 4));
                    VntAddonClient.XRAY.markDirty();
                    cfg.save();
                    return true;
                } else if (hb.id == 72) {
                    cfg.autoMsgIntervalMin = Math.max(0.5, Math.min(15.0,
                            Math.round((cfg.autoMsgIntervalMin + dir * 0.1) * 10.0) / 10.0));
                    cfg.save();
                    return true;
                } else if (hb.id == 95) {
                    cfg.minimapZoomBlocks = Math.max(16, Math.min(240, cfg.minimapZoomBlocks + dir * 8));
                    cfg.save();
                    return true;
                } else if (hb.id == 96) {
                    cfg.minimapSize = Math.max(72, Math.min(176, cfg.minimapSize + dir * 4));
                    cfg.save();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int mods = event.modifiers();
        boolean ctrlOrCmd = (mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0;

        if (capturingBindSlot != 0) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                capturingBindSlot = 0;
            } else if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
                applyCapturedBind(0);
            } else {
                applyCapturedBind(key);
            }
            return true;
        }

        if (editingTextTarget != 0) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitTextInput();
                return true;
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                editingTextTarget = 0;
                textEditBuf = "";
                return true;
            } else if (ctrlOrCmd && key == GLFW.GLFW_KEY_V) {
                if (editingTextTarget != 1) {
                    String clip = readClipboardClean();
                    if (!clip.isEmpty()) {
                        int maxL = getMaxLenForTarget(editingTextTarget);
                        textEditBuf = limitLen(textEditBuf + clip, maxL);
                    }
                }
                return true;
            } else if (ctrlOrCmd && key == GLFW.GLFW_KEY_C) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.keyboardHandler != null) {
                    mc.keyboardHandler.setClipboard(textEditBuf);
                }
                return true;
            } else if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (ctrlOrCmd) {
                    textEditBuf = "";
                } else if (!textEditBuf.isEmpty()) {
                    textEditBuf = textEditBuf.substring(0, textEditBuf.length() - 1);
                }
                return true;
            }
            return true;
        }

        return super.keyPressed(event);
    }

    private static int getMaxLenForTarget(int target) {
        if (target == 4) return 32;
        if (target == 5) return 18;
        if (target == 6 || target == 7) return 64;
        if (target >= 2000 && target < 3000) return 28;
        return 240;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        String s = event.codepointAsString();
        if (editingTextTarget == 1) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == ',') c = '.';
                if ((c >= '0' && c <= '9') || (c == '.' && !textEditBuf.contains("."))) {
                    if (textEditBuf.length() < 7) {
                        textEditBuf += c;
                    }
                }
            }
            return true;
        } else if (editingTextTarget != 0) {
            int maxL = getMaxLenForTarget(editingTextTarget);
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 32 && c != 127 && textEditBuf.length() < maxL) {
                    textEditBuf += c;
                }
            }
            return true;
        }
        return super.charTyped(event);
    }

    private String readClipboardClean() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.keyboardHandler == null) return "";
        String raw = mc.keyboardHandler.getClipboard();
        if (raw == null) return "";
        return raw.replace("\r", "").replace("\n", " ").trim();
    }

    private static String limitLen(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void commitTextInput() {
        VntConfig cfg = VntAddonClient.CONFIG;
        int target = editingTextTarget;
        editingTextTarget = 0;

        if (target == 1) {
            if (!textEditBuf.isBlank()) {
                try {
                    double val = Double.parseDouble(textEditBuf.replace(',', '.'));
                    cfg.targetCps = Math.max(0.10, Math.min(250.00, val));
                    cfg.save();
                } catch (NumberFormatException ignored) {
                }
            }
        } else if (target == 2) {
            cfg.autoMsgText = limitLen(textEditBuf.trim(), 240);
            cfg.save();
        } else if (target == 4) {
            draftTagName = limitLen(textEditBuf.trim(), 32);
        } else if (target == 5) {
            draftTagBadge = limitLen(textEditBuf.trim(), 18);
        } else if (target == 6) {
            cfg.contactTelegram = limitLen(textEditBuf.trim(), 64);
            cfg.save();
            contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
            VntRemoteSync.triggerImmediateSync();
        } else if (target == 7) {
            cfg.contactDiscord = limitLen(textEditBuf.trim(), 64);
            cfg.save();
            contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
            VntRemoteSync.triggerImmediateSync();
        } else if (target >= 1000 && target < 2000) {
            int idx = target - 1000;
            if (idx >= 0 && idx < cfg.commandBinds.size()) {
                cfg.commandBinds.get(idx).command = limitLen(textEditBuf.trim(), 240);
                cfg.save();
            }
        } else if (target >= 2000 && target < 3000) {
            int idx = target - 2000;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                String t = limitLen(textEditBuf.trim(), 28);
                cfg.chatWindows.get(idx).title = t.isEmpty() ? "Чат" : t;
                cfg.save();
            }
        } else if (target >= 3000 && target < 4000) {
            int idx = target - 3000;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                cfg.chatWindows.get(idx).keywords = limitLen(textEditBuf.trim(), 240);
                cfg.save();
            }
        }
        textEditBuf = "";
    }

    private void applyCapturedBind(int code) {
        VntConfig cfg = VntAddonClient.CONFIG;
        if (capturingBindSlot == 1) cfg.toggleClickerBind = code;
        else if (capturingBindSlot == 2) cfg.openGuiBind = (code == 0 ? GLFW.GLFW_KEY_RIGHT_SHIFT : code);
        else if (capturingBindSlot == 4) cfg.xrayToggleBind = code;
        else if (capturingBindSlot == 5) cfg.xrayPickBind = code;
        else if (capturingBindSlot == 6) cfg.minimapZoomOutBind = code;
        else if (capturingBindSlot == 7) cfg.minimapZoomInBind = code;
        else if (capturingBindSlot >= 1000) {
            int idx = capturingBindSlot - 1000;
            if (idx >= 0 && idx < cfg.commandBinds.size()) {
                cfg.commandBinds.get(idx).keyCode = code;
            }
        }
        capturingBindSlot = 0;
        cfg.save();
        VntKeybinds.applyConfigToVanilla(Minecraft.getInstance(), cfg);
    }

    private void updateSlider(HitBox hb, double mx) {
        VntConfig cfg = VntAddonClient.CONFIG;
        double t = Math.max(0.0, Math.min(1.0, (mx - (hb.x + 3)) / (double) Math.max(1, hb.w - 6)));
        if (hb.id == 12) {
            double v = hb.min * Math.pow(hb.max / hb.min, t);
            cfg.targetCps = Math.round(v * 100.0) / 100.0;
        } else if (hb.id == 35) {
            double v = hb.min + (hb.max - hb.min) * t;
            int newR = (int) Math.round(v);
            if (newR != cfg.xrayRadius) {
                cfg.xrayRadius = newR;
                VntAddonClient.XRAY.markDirty();
            }
        } else if (hb.id == 72) {
            double v = hb.min + (hb.max - hb.min) * t;
            cfg.autoMsgIntervalMin = Math.round(v * 10.0) / 10.0;
        } else if (hb.id == 95) {
            cfg.minimapZoomBlocks = (int) Math.round(hb.min + (hb.max - hb.min) * t);
        } else if (hb.id == 96) {
            cfg.minimapSize = (int) Math.round(hb.min + (hb.max - hb.min) * t);
        }
    }

    private void onButtonHit(int id) {
        VntConfig cfg = VntAddonClient.CONFIG;
        Minecraft mc = Minecraft.getInstance();
        boolean fullAccess = VntRemoteSync.hasFullAccess();

        if (id == 1) { activeTab = 0; return; }
        if (id == 2) { if (fullAccess) activeTab = 1; return; }
        if (id == 3) { if (fullAccess) activeTab = 2; return; }
        if (id == 4) { if (fullAccess) activeTab = 3; return; }

        if (id == 140) {
            VntRemoteSync.triggerImmediateSync();
            return;
        }
        if (id == 143) {
            cfg.save();
            contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
            VntRemoteSync.triggerImmediateSync();
            return;
        }
        if (id == 144) {
            String clip = readClipboardClean();
            if (!clip.isEmpty()) {
                cfg.contactTelegram = limitLen(clip, 64);
                cfg.save();
                contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
                VntRemoteSync.triggerImmediateSync();
            }
            return;
        }
        if (id == 145) {
            String clip = readClipboardClean();
            if (!clip.isEmpty()) {
                cfg.contactDiscord = limitLen(clip, 64);
                cfg.save();
                contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
                VntRemoteSync.triggerImmediateSync();
            }
            return;
        }
        if (id == 146) {
            cfg.contactTelegram = "";
            cfg.save();
            contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
            VntRemoteSync.triggerImmediateSync();
            return;
        }
        if (id == 147) {
            cfg.contactDiscord = "";
            cfg.save();
            contactsSavedUntilMs = System.currentTimeMillis() + 3000L;
            VntRemoteSync.triggerImmediateSync();
            return;
        }

        if (id >= 120 && id < 128) {
            draftTagColor = id - 120;
            return;
        }

        // Quick 1-click Clan / Enemy buttons inside Nearby Radar list
        if (id >= 8000 && id < 8400) {
            boolean clickEnemy = (id >= 8200);
            int idx = clickEnemy ? (id - 8200) : (id - 8000);
            List<VntMinimapRenderer.NearbyPlayerEntry> nearby = VntAddonClient.MINIMAP.getNearbyPlayers(mc, 260.0);
            if (idx >= 0 && idx < nearby.size()) {
                String pName = nearby.get(idx).name();
                VntConfig.PlayerTagEntry existing = cfg.findPlayerTag(pName);
                int targetRole = clickEnemy ? 1 : 0;
                if (existing != null && existing.role == targetRole) {
                    cfg.playerTags.remove(existing);
                    cfg.save();
                } else {
                    int defCol = clickEnemy ? 0 : 1;
                    String defWord = clickEnemy ? "ВРАГ" : "";
                    cfg.upsertPlayerTag(pName, targetRole, defCol, defWord, true);
                }
            }
            return;
        }

        // Player Tags List rows (9000..9499)
        if (id >= 9000 && id < 9100) {
            int idx = id - 9000;
            if (idx >= 0 && idx < cfg.playerTags.size()) {
                cfg.playerTags.get(idx).enabled = !cfg.playerTags.get(idx).enabled;
                cfg.save();
            }
            return;
        }
        if (id >= 9100 && id < 9200) {
            int idx = id - 9100;
            if (idx >= 0 && idx < cfg.playerTags.size()) {
                VntConfig.PlayerTagEntry t = cfg.playerTags.get(idx);
                draftTagName   = t.name;
                draftTagRole   = t.role;
                draftTagColor  = t.colorIndex;
                draftTagBadge  = t.badgeText != null ? t.badgeText : "";
                draftColorNick = t.colorNick;
            }
            return;
        }
        if (id >= 9200 && id < 9300) {
            int idx = id - 9200;
            if (idx >= 0 && idx < cfg.playerTags.size()) {
                VntConfig.PlayerTagEntry t = cfg.playerTags.get(idx);
                t.colorIndex = (t.colorIndex + 1) % VntPlayerTags.PALETTE.length;
                cfg.save();
            }
            return;
        }
        if (id >= 9300 && id < 9400) {
            int idx = id - 9300;
            if (idx >= 0 && idx < cfg.playerTags.size()) {
                VntConfig.PlayerTagEntry t = cfg.playerTags.get(idx);
                t.role = (t.role == 0) ? 1 : 0;
                if (t.role == 1 && t.colorIndex == 1) t.colorIndex = 0;
                else if (t.role == 0 && t.colorIndex == 0 && "ВРАГ".equalsIgnoreCase(t.badgeText)) {
                    t.colorIndex = 1;
                    t.badgeText = "";
                }
                cfg.save();
            }
            return;
        }
        if (id >= 9400 && id < 9500) {
            int idx = id - 9400;
            if (idx >= 0 && idx < cfg.playerTags.size()) {
                cfg.playerTags.remove(idx);
                cfg.save();
            }
            return;
        }

        if (id >= 2000 && id < 3000) {
            int idx = id - 2000;
            if (idx >= 0 && idx < cfg.xrayBlocks.size()) {
                cfg.xrayBlocks.remove(idx);
                VntAddonClient.XRAY.markDirty();
                cfg.save();
            }
            return;
        }
        if (id >= 3000 && id < 4000) {
            int idx = id - 3000;
            if (idx >= 0 && idx < cfg.commandBinds.size()) {
                cfg.commandBinds.get(idx).enabled = !cfg.commandBinds.get(idx).enabled;
                cfg.save();
            }
            return;
        }
        if (id >= 4000 && id < 5000) {
            capturingBindSlot = 1000 + (id - 4000);
            return;
        }
        if (id >= 6000 && id < 7000) {
            int idx = id - 6000;
            if (idx >= 0 && idx < cfg.commandBinds.size()) {
                cfg.commandBinds.remove(idx);
                cfg.save();
            }
            return;
        }

        if (id >= 7000 && id < 7100) {
            int idx = id - 7000;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                cfg.chatWindows.get(idx).enabled = !cfg.chatWindows.get(idx).enabled;
                cfg.save();
            }
            return;
        }
        if (id >= 7200 && id < 7300) {
            int idx = id - 7200;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                cfg.chatWindows.get(idx).hideFromMain = !cfg.chatWindows.get(idx).hideFromMain;
                cfg.save();
            }
            return;
        }
        if (id >= 7300 && id < 7400) {
            int idx = id - 7300;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                cfg.chatWindows.get(idx).alwaysVisible = !cfg.chatWindows.get(idx).alwaysVisible;
                cfg.save();
            }
            return;
        }
        if (id >= 7400 && id < 7500) {
            int idx = id - 7400;
            if (idx >= 0 && idx < cfg.chatWindows.size()) {
                int uid = cfg.chatWindows.get(idx).uid;
                VntAddonClient.CHAT.clearWindowMessages(uid);
                cfg.chatWindows.remove(idx);
                cfg.save();
            }
            return;
        }

        switch (id) {
            case 99 -> {
                onClose();
                return;
            }
            case 10 -> cfg.clickerEnabled = !cfg.clickerEnabled;
            case 13 -> cfg.buttonMode = (cfg.buttonMode + 1) % 3;
            case 14 -> cfg.triggerMode = (cfg.triggerMode + 1) % 2;
            case 15 -> cfg.jitterEnabled = !cfg.jitterEnabled;
            case 16 -> cfg.breakBlocksCheck = !cfg.breakBlocksCheck;
            case 17 -> cfg.weaponOnly = !cfg.weaponOnly;
            case 18 -> cfg.showHud = !cfg.showHud;
            case 19 -> { capturingBindSlot = 1; return; }
            case 20 -> { capturingBindSlot = 2; return; }

            case 30 -> {
                cfg.xrayEnabled = !cfg.xrayEnabled;
                VntAddonClient.XRAY.markDirty();
            }
            case 31 -> { capturingBindSlot = 4; return; }
            case 32 -> { capturingBindSlot = 5; return; }
            case 33 -> {
                if (mc.player != null) {
                    VntAddonClient.XRAY.toggleLookAtBlock(mc, cfg);
                }
                return;
            }
            case 36 -> { cfg.togglePreset(VntConfig.PRESET_DIAMONDS);  VntAddonClient.XRAY.markDirty(); }
            case 37 -> { cfg.togglePreset(VntConfig.PRESET_NETHERITE); VntAddonClient.XRAY.markDirty(); }
            case 38 -> { cfg.togglePreset(VntConfig.PRESET_ORES);      VntAddonClient.XRAY.markDirty(); }
            case 39 -> { cfg.togglePreset(VntConfig.PRESET_STORAGE);   VntAddonClient.XRAY.markDirty(); }
            case 40 -> { cfg.togglePreset(VntConfig.PRESET_SPAWNERS);  VntAddonClient.XRAY.markDirty(); }
            case 43 -> { cfg.togglePreset(VntConfig.PRESET_CUSTOM_3D); VntAddonClient.XRAY.markDirty(); }
            case 41 -> {
                cfg.xrayBlocks = VntConfig.createDefaultXrayBlocks();
                xrayScroll = 0;
                VntAddonClient.XRAY.markDirty();
            }
            case 42 -> {
                cfg.xrayBlocks.clear();
                xrayScroll = 0;
                VntAddonClient.XRAY.markDirty();
            }

            case 50 -> cfg.fullBright = !cfg.fullBright;
            case 56 -> cfg.antiBlind = !cfg.antiBlind;
            case 51 -> cfg.autoSprint = !cfg.autoSprint;
            case 52 -> cfg.noBreakParticles = !cfg.noBreakParticles;
            case 53 -> cfg.lowFire = !cfg.lowFire;
            case 54 -> cfg.noHurtCam = !cfg.noHurtCam;
            case 55 -> cfg.chatStackDuplicates = !cfg.chatStackDuplicates;

            case 80 -> cfg.splitChatEnabled = !cfg.splitChatEnabled;
            case 81 -> {
                int uid = ++cfg.nextWindowUid;
                int n = cfg.chatWindows.size() + 1;
                cfg.chatWindows.add(new VntConfig.ChatFilterWindow(
                        uid, "Окно " + n, "", true, true, false, -1, -1));
                cfg.splitChatEnabled = true;
                int idx = cfg.chatWindows.size() - 1;
                if (idx >= 4) chatWinScroll = idx - 3;
                editingTextTarget = 3000 + idx;
                textEditBuf = "";
                cfg.save();
                return;
            }
            case 82 -> {
                cfg.splitChatEnabled = true;
                cfg.save();
                if (mc.player != null && mc.gui != null) {
                    mc.gui.setScreen(new ChatScreen("", false));
                } else {
                    VntAddonClient.notifyChat("§7Зайди на сервер/в мир и открой чат (T), чтобы двигать окна!");
                }
                return;
            }

            case 60 -> {
                cfg.commandBinds.add(new VntConfig.CommandBind(0, "/home", true));
                int newIdx = cfg.commandBinds.size() - 1;
                if (newIdx >= 4) bindScroll = newIdx - 3;
                capturingBindSlot = 1000 + newIdx;
                cfg.save();
                return;
            }
            case 70 -> cfg.autoMsgEnabled = !cfg.autoMsgEnabled;
            case 71 -> {
                cfg.autoMsgJitterSec = switch (cfg.autoMsgJitterSec) {
                    case 0 -> 3;
                    case 3 -> 5;
                    case 5 -> 10;
                    case 10 -> 15;
                    default -> 0;
                };
            }
            case 74 -> {
                String clip = readClipboardClean();
                if (!clip.isEmpty()) {
                    cfg.autoMsgText = limitLen(clip, 240);
                }
            }
            case 75 -> {
                boolean sent = VntMacroManager.sendPlainChatOnly(mc, cfg.autoMsgText);
                if (sent) {
                    VntAddonClient.notifyChat("§aТестовое сообщение отправлено!");
                } else {
                    VntAddonClient.notifyChat("§cЗайди в мир/сервер и укажи текст сообщения.");
                }
                return;
            }

            case 90 -> cfg.minimapEnabled = !cfg.minimapEnabled;
            case 91 -> cfg.minimapShowHeads = !cfg.minimapShowHeads;
            case 92 -> cfg.minimapShowNames = !cfg.minimapShowNames;
            case 93 -> cfg.minimapRotate = !cfg.minimapRotate;
            case 94 -> cfg.minimapShowCoords = !cfg.minimapShowCoords;
            case 98 -> {
                cfg.minimapScanMode = (cfg.minimapScanMode + 1) % 3;
                VntAddonClient.MINIMAP.markForceRescan();
            }
            case 991 -> { capturingBindSlot = 6; return; }
            case 992 -> { capturingBindSlot = 7; return; }
            case 97 -> {
                cfg.minimapEnabled = true;
                cfg.save();
                if (mc.player != null && mc.gui != null) {
                    mc.gui.setScreen(new ChatScreen("", false));
                } else {
                    VntAddonClient.notifyChat("§7Зайди на сервер/в мир и открой чат (T), чтобы двигать мини-карту!");
                }
                return;
            }

            case 110 -> cfg.playerTagsEnabled = !cfg.playerTagsEnabled;
            case 111 -> cfg.playerTagsIn3d = !cfg.playerTagsIn3d;
            case 112 -> cfg.playerTagsInTab = !cfg.playerTagsInTab;
            case 113 -> cfg.playerTagsMinimap = !cfg.playerTagsMinimap;
            case 115 -> {
                draftTagRole = 0;
                if (draftTagColor == 0 && "ВРАГ".equalsIgnoreCase(draftTagBadge)) {
                    draftTagColor = 1;
                    draftTagBadge = "";
                }
                return;
            }
            case 116 -> {
                draftTagRole = 1;
                if (draftTagColor == 1 && draftTagBadge.isEmpty()) {
                    draftTagColor = 0;
                }
                return;
            }
            case 118 -> {
                draftColorNick = !draftColorNick;
                return;
            }
            case 119 -> {
                if (draftTagName == null || draftTagName.isBlank()) {
                    editingTextTarget = 4;
                    textEditBuf = "";
                    return;
                }
                cfg.playerTagsEnabled = true;
                cfg.upsertPlayerTag(draftTagName, draftTagRole, draftTagColor, draftTagBadge, draftColorNick);
                draftTagName = "";
                return;
            }
            case 130 -> { tagFilterMode = 0; tagListScroll = 0; return; }
            case 131 -> { tagFilterMode = 1; tagListScroll = 0; return; }
            case 132 -> { tagFilterMode = 2; tagListScroll = 0; return; }
        }
        cfg.save();
    }
}
