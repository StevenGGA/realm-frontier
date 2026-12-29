package mcc.live;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Reading never changes the character. Only the last-page study button makes a server request. */
public final class FolioScreen extends Screen {
    private static final int INK = 0xFF382B24, RED = 0xFF973C2B, RULE = 0xFFC5A477;
    private static final int MARGIN = 16, BODY_Y = 47, FOOTER = 46, LEADING = 13;
    private final Screen parent;
    private final int number;
    private final boolean archived;
    private final ResourceLocation icon;
    private final List<String> text;
    private final Map<Style, Style> inks = new HashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Spread> spreads = new ArrayList<>();
    // The fractional part of the position tracks a wrapped row within its source paragraph.
    private record Row(double position, FormattedCharSequence glyphs) {
        int paragraph() { return (int) position; }
    }
    private record Spread(int start, int split, int end) {}
    private int zoom, left, top, w, h, columns, page, pages;
    private Button first, previous, next, last, study;

    public FolioScreen(Screen parent, int number, boolean archived) {
        super(Component.literal(FolioText.name(number)).withStyle(ChatFormatting.BOLD));
        this.parent = parent;
        this.number = number;
        this.archived = archived;
        this.text = List.copyOf(FolioText.lines(number));
        this.icon = ResourceLocation.fromNamespaceAndPath("mcc",
                "textures/gui/gongfa/gf_" + (number < 10 ? "0" : "") + number + ".png");
    }

    @Override protected void init() {
        // Keep the reader's place across a window or GUI-scale change.
        double anchor = rows.isEmpty() ? 0 : rows.get(spreads.get(page).start()).position();
        boolean atEnd = pages > 1 && page == pages - 1;
        zoom = Math.max(1, Math.min(width / 540, height / 312));
        w = Math.min(560, width / zoom - 12) & ~1;
        h = Math.min(338, height / zoom - 12);
        left = (width - w * zoom) / 2;
        top = (height - h * zoom) / 2;
        columns = w >= 384 ? 2 : 1;
        int perLeaf = Math.max(1, (h - FOOTER - BODY_Y - 9) / LEADING);
        rows.clear();
        spreads.clear();
        inks.clear();
        int chapter = 0;
        for (int i = 0; i < text.size(); i++) {
            String raw = text.get(i);
            String heading = ChatFormatting.stripFormatting(raw).stripLeading();
            if (chapter == 0 && (heading.startsWith("五境") || heading.startsWith("奥义") || heading.startsWith("精研")))
                chapter = rows.size();
            var lines = font.split(Component.literal(raw), w / columns - 2 * MARGIN);
            for (int j = 0; j < lines.size(); j++) {
                var line = lines.get(j);
                // Preserve legacy formatting across wraps, substituting dark inks for chat colours.
                rows.add(new Row(i + (double) j / lines.size(), sink -> line.accept((index, style, cp) ->
                        sink.accept(index, inks.computeIfAbsent(style, FolioScreen::ink), cp))));
            }
        }
        // The advanced material opens on a fresh spread even when the entire book fits onscreen.
        if (chapter < 3 || rows.size() - chapter < 3) chapter = 0;
        paginate(0, chapter, perLeaf);
        paginate(chapter, rows.size(), perLeaf);
        if (spreads.isEmpty()) spreads.add(new Spread(0, 0, 0));
        pages = spreads.size();
        page = atEnd ? pages - 1 : 0;
        while (page + 1 < pages && rows.get(spreads.get(page + 1).start()).position() <= anchor) page++;

        int gap = Math.min(9, (w - 274) / 5);
        int x = (w - (archived ? 198 + 4 * gap : 266 + 5 * gap)) / 2;
        button("返回", x, 34, this::onClose);
        first = button("首页", x += 34 + gap, 36, () -> turn(0));
        previous = button("上一页", x += 36 + gap, 46, () -> turn(page - 1));
        next = button("下一页", x += 46 + gap, 46, () -> turn(page + 1));
        last = button("末页", x += 46 + gap, 36, () -> turn(pages - 1));
        if (!archived) study = button("研读并收录", x + 36 + gap, 68, this::study);
        syncButtons();
    }

    private void paginate(int start, int end, int perLeaf) {
        int capacity = perLeaf * columns;
        while (start < end) {
            int remaining = Math.ceilDiv(end - start, capacity);
            int stop = remaining == 1 ? end : boundary(end - (remaining - 1) * capacity,
                    start + capacity, start + Math.ceilDiv(end - start, remaining));
            int split = columns == 1 || stop - start == 1 ? stop :
                    boundary(Math.max(start + 1, stop - perLeaf), Math.min(stop - 1, start + perLeaf),
                            start + Math.ceilDiv(stop - start, 2));
            spreads.add(new Spread(start, split, stop));
            start = stop;
        }
    }

    // Prefer a nearby paragraph break without exceeding either leaf's line budget.
    private int boundary(int low, int high, int target) {
        int best = target;
        int distance = 4;
        for (int i = low; i <= high; i++) {
            if (Math.abs(i - target) < distance && rows.get(i - 1).paragraph() != rows.get(i).paragraph()) {
                best = i;
                distance = Math.abs(i - target);
            }
        }
        return best;
    }

    private static Style ink(Style style) {
        if (style.getColor() == null) return style;
        return style.withColor(switch (style.getColor().getValue()) {
            case 0xFFAA00, 0xFFFF55 -> 0x884909;
            case 0x00AAAA, 0x55FFFF -> 0x086066;
            case 0x00AA00, 0x55FF55 -> 0x285F37;
            case 0xAA0000, 0xFF5555 -> RED & 0xFFFFFF;
            case 0x0000AA, 0x5555FF -> 0x304D82;
            case 0xAA00AA, 0xFF55FF -> 0x793865;
            case 0xAAAAAA, 0x555555 -> 0x625346;
            default -> INK & 0xFFFFFF;
        });
    }

    private Button button(String label, int x, int size, Runnable action) {
        return addRenderableWidget(new FolioButton(label, x, size, action));
    }

    // Keep real Button bounds in GUI coordinates for mouse, keyboard, narration and automation.
    private final class FolioButton extends Button {
        FolioButton(String label, int x, int size, Runnable action) {
            super(left + x * zoom, top + (h - 25) * zoom, size * zoom, 20 * zoom,
                    Component.literal(label), b -> action.run(), DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            boolean hot = active && isHoveredOrFocused();
            int edge = hot ? 0xFFFFE5AA : !active ? 0xFF445559 : this == study ? 0xFFF4C788 : 0xFF8A8973;
            int fill = this == study ? (hot ? 0xFFB75135 : RED) : hot ? 0xFF365459 : 0xFF1C3237;
            int color = active ? 0xFFFFF2D6 : 0xFF94A2A1;
            g.pose().pushPose();
            g.pose().translate(getX(), getY(), 0);
            g.pose().scale(zoom, zoom, 1);
            int size = getWidth() / zoom;
            g.fill(0, 0, size, 20, edge);
            g.fill(1, 1, size - 1, 19, fill);
            g.drawString(font, getMessage(), (size - font.width(getMessage())) / 2, 6, color, false);
            g.pose().popPose();
        }
    }

    private void syncButtons() {
        first.active = previous.active = page > 0;
        next.active = last.active = page < pages - 1;
        if (study != null) study.visible = study.active = page == pages - 1;
    }

    private void turn(int target) {
        if (target < 0 || target >= pages || target == page) return;
        page = target;
        syncButtons();
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1f));
    }

    private void study() {
        if (archived || page != pages - 1 || !study.active) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        study.active = false;
        player.connection.sendCommand("mcc study " + number);
        onClose();
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        switch (key) {
            case GLFW_KEY_HOME -> turn(0);
            case GLFW_KEY_END -> turn(pages - 1);
            case GLFW_KEY_LEFT, GLFW_KEY_PAGE_UP -> turn(page - 1);
            case GLFW_KEY_RIGHT, GLFW_KEY_PAGE_DOWN -> turn(page + 1);
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return false;
        turn(page + (dy > 0 ? -1 : 1));
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xA009111B, 0xD009111B);
        g.pose().pushPose();
        try {
            g.pose().translate(left, top, 0);
            g.pose().scale(zoom, zoom, 1);
            int bottom = h - FOOTER;
            g.fill(2, 3, w + 2, h + 3, 0x8005090F);
            g.fill(0, 0, w, h, 0xFF14292E);
            g.renderOutline(1, 1, w - 2, h - 2, 0xFFAA8958);
            for (int i = 0; i < columns; i++) {
                int a = i * w / columns + (i == 0 ? 5 : 1);
                int b = (i + 1) * w / columns - (i == columns - 1 ? 5 : 1);
                g.fill(a, 6, b, bottom + 2, 0xFFB99567);
                g.fillGradient(a, 5, b, bottom, 0xFFFFF5D9, 0xFFF4E3BB);
                g.fill(a + 9, BODY_Y - 8, b - 9, BODY_Y - 7, RULE);
                g.fill(a + 9, bottom - 6, b - 9, bottom - 5, RULE);
            }
            if (columns == 2) {
                int mid = w / 2;
                for (int d = 1; d <= 7; d++) {
                    int shade = ((8 - d) * 8 << 24) | 0x5D331C;
                    g.fill(mid - d - 1, 5, mid - d, bottom, shade);
                    g.fill(mid + d, 5, mid + d + 1, bottom, shade);
                }
            }
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.blit(icon, MARGIN, 9, 0f, 0f, 26, 26, 26, 26);
            RenderSystem.disableBlend();
            g.drawString(font, title, MARGIN + 32, 18, RED, false);
            String label = (archived ? "藏经阁 · 重读" : "功法书") + "    " + (page + 1) + " / " + pages;
            g.drawString(font, label, w - MARGIN - font.width(label), 18, INK, false);
            Spread spread = spreads.get(page);
            drawLeaf(g, MARGIN, spread.start(), spread.split());
            if (columns == 2) drawLeaf(g, w / 2 + MARGIN, spread.split(), spread.end());
            String hint = archived ? "已收录于个人藏经阁" : page == pages - 1
                    ? "研读后永久收录，请在角色志中自行装备。" : "翻至末页可研读，收录后可在角色志中装备。";
            g.drawString(font, hint, (w - font.width(hint)) / 2, bottom + 7, 0xFFEBD2A1, false);
        } finally {
            g.pose().popPose();
        }
    }

    private void drawLeaf(GuiGraphics g, int x, int start, int end) {
        int breaks = 0;
        for (int i = start + 1; i < end; i++)
            if (rows.get(i - 1).paragraph() != rows.get(i).paragraph()) breaks++;
        int spare = h - FOOTER - BODY_Y - 9 - (end - start) * LEADING;
        int gap = Math.clamp(spare / Math.max(1, breaks), 0, 4);
        int y = BODY_Y;
        for (int i = start; i < end; i++) {
            if (i > start && rows.get(i - 1).paragraph() != rows.get(i).paragraph()) y += gap;
            g.drawString(font, rows.get(i).glyphs(), x, y, INK, false);
            y += LEADING;
        }
    }
}
