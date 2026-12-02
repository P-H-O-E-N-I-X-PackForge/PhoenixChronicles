package net.phoenixvine.chronicles.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Order;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Settings;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Shape;
import net.phoenixvine.chronicles.client.render.ChroniclesThemePalette;
import net.phoenixvine.chronicles.client.render.ChroniclesUIKit;
import net.phoenixvine.chronicles.common.model.QuestNode;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public class ArrangeScreen extends Screen {

    private static final int PANEL_W = 252;
    private static final int PAD = 8;
    private static final int HEADER_H = 22;
    private static final int BTN_H = 16;
    private static final int GAP = 3;
    private static final int LABEL_H = 10;
    private static final int SHAPE_COLUMNS = 3;
    private static final int SHAPE_ROWS = (Shape.values().length + SHAPE_COLUMNS - 1) / SHAPE_COLUMNS;
    private static final int[] SNAP_STEPS = { 0, 4, 8, 16, 32, 64 };
    private static final int PANEL_H = HEADER_H + PAD + (LABEL_H + 3) + (LABEL_H + 1) + SHAPE_ROWS * (BTN_H + GAP) + 4 +
            (BTN_H + GAP) + 4 + 3 * (LABEL_H + BTN_H + GAP + 2) + (BTN_H + GAP) + 4 + (BTN_H + GAP) + 6 + BTN_H + PAD;

    private record Label(String text, int x, int y) {}

    private final ChronicleOverviewScreen parent;
    private final List<QuestNode> nodes;
    private final Map<ResourceLocation, int[]> originals;
    private final boolean selectionOnly;
    private final int defaultSnap;
    private final Map<Shape, Button> shapeButtons = new EnumMap<>(Shape.class);
    private final List<Label> labels = new ArrayList<>();

    private Shape shape = Shape.KEEP;
    private Order order = Order.DEPENDENCY;
    private boolean reverse = false;
    private int spacingX = Settings.DEFAULT_SPACING;
    private int spacingY = Settings.DEFAULT_SPACING;
    private int columns = 0;
    private int arc = Settings.MAX_ARC;
    private int starPoints = Settings.DEFAULT_POINTS;
    private int angle = 0;
    private boolean flipX = false;
    private boolean flipY = false;
    private int offsetX = 0;
    private int offsetY = 0;
    private int snap;

    private Map<ResourceLocation, int[]> current;
    private boolean updatingBox = false;
    private boolean panning = false;
    private float uiScale = 1f;
    private int vw, vh;
    private int panelLeft, panelTop;

    public ArrangeScreen(ChronicleOverviewScreen parent) {
        super(Component.translatable("phoenix_chronicles.screen.arrange.title"));
        this.parent = parent;
        this.nodes = parent.arrangeTargets();
        this.originals = parent.snapshotPositions(nodes);
        this.current = originals;
        this.selectionOnly = !parent.multiSelectionIds().isEmpty();
        this.defaultSnap = parent.gridSnapEnabled() && parent.gridSnap() > 1 ? parent.gridSnap() : 0;
        this.snap = defaultSnap;
    }

    @Override
    protected void init() {
        shapeButtons.clear();
        labels.clear();

        uiScale = Math.min(1f, Math.min((width - 8f) / PANEL_W, (height - 8f) / PANEL_H));
        vw = Math.round(width / uiScale);
        vh = Math.round(height / uiScale);
        panelLeft = Mth.clamp(vw - PANEL_W - 6, 4, Math.max(4, vw - PANEL_W - 4));
        panelTop = Mth.clamp((vh - PANEL_H) / 2, 4, Math.max(4, vh - PANEL_H - 4));

        int fx = panelLeft + PAD;
        int fw = PANEL_W - PAD * 2;
        int y = panelTop + HEADER_H + PAD;

        String scope = nodes.isEmpty() ? ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.scope_empty") :
                selectionOnly ?
                        ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.scope_selected", nodes.size()) :
                        ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.scope_chapter", nodes.size());
        labels.add(new Label(scope, fx, y));
        y += LABEL_H + 3;

        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.shape_label"), fx, y));
        y += LABEL_H + 1;
        Shape[] shapes = Shape.values();
        int shapeW = (fw - GAP * (SHAPE_COLUMNS - 1)) / SHAPE_COLUMNS;
        for (int i = 0; i < shapes.length; i++) {
            Shape s = shapes[i];
            Button button = Button.builder(Component.empty(), b -> {
                shape = s;
                refreshShapeButtons();
                preview();
            }).bounds(fx + (i % SHAPE_COLUMNS) * (shapeW + GAP), y + (i / SHAPE_COLUMNS) * (BTN_H + GAP), shapeW, BTN_H)
                    .build();
            shapeButtons.put(s, addRenderableWidget(button));
        }
        refreshShapeButtons();
        y += SHAPE_ROWS * (BTN_H + GAP) + 4;

        int orderW = fw * 62 / 100;
        Button orderButton = Button.builder(Component.empty(), b -> {
            order = Order.values()[(order.ordinal() + 1) % Order.values().length];
            b.setMessage(orderLabel());
            preview();
        }).bounds(fx, y, orderW, BTN_H).build();
        orderButton.setMessage(orderLabel());
        addRenderableWidget(orderButton);
        Button reverseButton = Button.builder(Component.empty(), b -> {
            reverse = !reverse;
            b.setMessage(reverseLabel());
            preview();
        }).bounds(fx + orderW + GAP, y, fw - orderW - GAP, BTN_H).build();
        reverseButton.setMessage(reverseLabel());
        addRenderableWidget(reverseButton);
        y += BTN_H + GAP + 4;

        int half = (fw - GAP) / 2;
        int right = fx + half + GAP;
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.spacing_x"), fx, y));
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.spacing_y"), right, y));
        y += LABEL_H;
        stepper(fx, y, half, Settings.MIN_SPACING, Settings.MAX_SPACING, 8, () -> spacingX, v -> spacingX = v);
        stepper(right, y, half, Settings.MIN_SPACING, Settings.MAX_SPACING, 8, () -> spacingY, v -> spacingY = v);
        y += BTN_H + GAP + 2;

        int thirdW = (fw - GAP * 2) / 3;
        int thirdMid = fx + thirdW + GAP;
        int thirdLast = fx + (thirdW + GAP) * 2;
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.columns"), fx, y));
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.arc"), thirdMid, y));
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.star_points"), thirdLast, y));
        y += LABEL_H;
        stepper(fx, y, thirdW, 0, 30, 1, () -> columns, v -> columns = v);
        stepper(thirdMid, y, thirdW, Settings.MIN_ARC, Settings.MAX_ARC, 15, () -> arc, v -> arc = v);
        stepper(thirdLast, y, thirdW, Settings.MIN_POINTS, Settings.MAX_POINTS, 1, () -> starPoints,
                v -> starPoints = v);
        y += BTN_H + GAP + 2;

        int third = (fw - GAP * 2) / 3;
        int mid = fx + third + GAP;
        int last = fx + (third + GAP) * 2;
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.angle"), fx, y));
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.offset_x"), mid, y));
        labels.add(new Label(ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.offset_y"), last, y));
        y += LABEL_H;
        stepper(fx, y, third, -360, 360, 15, () -> angle, v -> angle = v);
        stepper(mid, y, third, -999, 999, 8, () -> offsetX, v -> offsetX = v);
        stepper(last, y, third, -999, 999, 8, () -> offsetY, v -> offsetY = v);
        y += BTN_H + GAP + 2;

        int quarter = (fw - GAP * 3) / 4;
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.rotate_cw"), b -> {
            turn(90);
        }).bounds(fx, y, quarter, BTN_H).build());
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.rotate_ccw"), b -> {
            turn(-90);
        }).bounds(fx + (quarter + GAP), y, quarter, BTN_H).build());
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.flip_x"), b -> {
            flipX = !flipX;
            preview();
        }).bounds(fx + (quarter + GAP) * 2, y, quarter, BTN_H).build());
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.flip_y"), b -> {
            flipY = !flipY;
            preview();
        }).bounds(fx + (quarter + GAP) * 3, y, quarter, BTN_H).build());
        y += BTN_H + GAP + 4;

        Button snapButton = Button.builder(Component.empty(), b -> {
            snap = nextSnap(snap);
            b.setMessage(snapLabel());
            preview();
        }).bounds(fx, y, fw, BTN_H).build();
        snapButton.setMessage(snapLabel());
        addRenderableWidget(snapButton);
        y += BTN_H + GAP + 6;

        int third2 = (fw - GAP * 2) / 3;
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.apply"),
                b -> finish(true)).bounds(fx, y, third2, BTN_H).build());
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.reset"), b -> reset())
                .bounds(fx + third2 + GAP, y, third2, BTN_H).build());
        addRenderableWidget(Button.builder(ChroniclesUIKit.tr("phoenix_chronicles.screen.arrange.cancel"),
                b -> finish(false)).bounds(fx + (third2 + GAP) * 2, y, third2, BTN_H).build());
    }

    private void stepper(int x, int y, int w, int min, int max, int step, IntSupplier get, IntConsumer set) {
        int buttonW = 14;
        EditBox box = new EditBox(font, x + buttonW + 2, y, w - buttonW * 2 - 4, BTN_H, Component.empty());
        box.setMaxLength(4);
        box.setFilter(text -> text.matches("-?\\d{0,3}"));
        box.setValue(String.valueOf(get.getAsInt()));
        box.setResponder(v -> {
            if (updatingBox) return;
            try {
                int value = Integer.parseInt(v.trim());
                if (value < min || value > max) return;
                set.accept(value);
                preview();
            } catch (NumberFormatException ignored) {}
        });
        addRenderableWidget(box);
        addRenderableWidget(Button.builder(Component.literal("-"), b -> bump(box, get, set, -step, min, max))
                .bounds(x, y, buttonW, BTN_H).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> bump(box, get, set, step, min, max))
                .bounds(x + w - buttonW, y, buttonW, BTN_H).build());
    }

    private void bump(EditBox box, IntSupplier get, IntConsumer set, int delta, int min, int max) {
        int value = Mth.clamp(get.getAsInt() + delta, min, max);
        set.accept(value);
        updatingBox = true;
        box.setValue(String.valueOf(value));
        updatingBox = false;
        preview();
    }

    private void turn(int degrees) {
        int value = angle + degrees;
        while (value > 180) value -= 360;
        while (value < -180) value += 360;
        angle = value;
        rebuildWidgets();
        preview();
    }

    private static int nextSnap(int current) {
        for (int step : SNAP_STEPS) {
            if (step > current) return step;
        }
        return SNAP_STEPS[0];
    }

    private Component orderLabel() {
        return ChroniclesUIKit.lit(ChroniclesUIKit
                .str("phoenix_chronicles.screen.arrange.order_" + order.name().toLowerCase(Locale.ROOT)));
    }

    private Component reverseLabel() {
        return ChroniclesUIKit
                .lit((reverse ? "§e" : "§7") + ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.reverse"));
    }

    private Component snapLabel() {
        return ChroniclesUIKit.lit(snap <= 1 ? ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.snap_off") :
                ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.snap_value", snap));
    }

    private void refreshShapeButtons() {
        for (Map.Entry<Shape, Button> e : shapeButtons.entrySet()) {
            String label = ChroniclesUIKit
                    .str("phoenix_chronicles.screen.arrange.shape_" + e.getKey().name().toLowerCase(Locale.ROOT));
            boolean active = e.getKey() == shape;
            e.getValue().setMessage(ChroniclesUIKit.lit((active ? "§e▶ " : "§7") + label));
        }
    }

    private void reset() {
        shape = Shape.KEEP;
        order = Order.DEPENDENCY;
        reverse = false;
        spacingX = Settings.DEFAULT_SPACING;
        spacingY = Settings.DEFAULT_SPACING;
        columns = 0;
        arc = Settings.MAX_ARC;
        starPoints = Settings.DEFAULT_POINTS;
        angle = 0;
        flipX = false;
        flipY = false;
        offsetX = 0;
        offsetY = 0;
        snap = defaultSnap;
        rebuildWidgets();
        preview();
    }

    private Settings settings() {
        return new Settings(shape, order, reverse, spacingX, spacingY, columns, arc, angle, flipX, flipY, offsetX,
                offsetY, snap, starPoints);
    }

    private void preview() {
        if (nodes.isEmpty()) return;
        boolean untouched = shape == Shape.KEEP && angle % 360 == 0 && !flipX && !flipY && offsetX == 0 &&
                offsetY == 0;
        current = untouched ? originals : parent.computeArrangement(nodes, settings());
        parent.previewArrangement(nodes, current);
    }

    private boolean unchanged() {
        if (current.size() != originals.size()) return false;
        for (Map.Entry<ResourceLocation, int[]> e : originals.entrySet()) {
            if (!Arrays.equals(e.getValue(), current.get(e.getKey()))) return false;
        }
        return true;
    }

    private void finish(boolean apply) {
        if (minecraft == null) return;
        if (apply && !nodes.isEmpty() && !unchanged()) {
            parent.commitArrangement(nodes, originals, current);
            minecraft.setScreen(parent);
            if (shape != Shape.KEEP) parent.fitToCanvas();
            return;
        }
        if (!nodes.isEmpty() && !unchanged()) parent.previewArrangement(nodes, originals);
        minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        finish(false);
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(@NotNull GuiGraphics g, int rawMx, int rawMy, float partial) {
        parent.renderForChildScreen(g);

        int mx = Math.round(rawMx / uiScale);
        int my = Math.round(rawMy / uiScale);

        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1f);
        g.pose().translate(0f, 0f, 300f);

        g.fill(panelLeft, panelTop, panelLeft + PANEL_W, panelTop + PANEL_H, ChroniclesThemePalette.PANEL);
        ChroniclesUIKit.drawBorder(g, panelLeft, panelTop, PANEL_W, PANEL_H, ChroniclesThemePalette.BORDER);
        g.fill(panelLeft, panelTop, panelLeft + PANEL_W, panelTop + HEADER_H, ChroniclesThemePalette.HEADER);
        g.fill(panelLeft, panelTop + HEADER_H - 1, panelLeft + PANEL_W, panelTop + HEADER_H,
                ChroniclesThemePalette.BORDER);
        g.drawCenteredString(font, ChroniclesUIKit.str("phoenix_chronicles.screen.arrange.title"),
                panelLeft + PANEL_W / 2, panelTop + (HEADER_H - font.lineHeight) / 2, ChroniclesThemePalette.TEXT);

        for (Label label : labels) {
            g.drawString(font, ChroniclesUIKit.fitText(font, label.text(), PANEL_W - PAD * 2), label.x(), label.y(),
                    ChroniclesThemePalette.TEXT_FAINT, false);
        }

        g.flush();
        super.render(g, mx, my, partial);
        g.pose().popPose();
        g.flush();
    }

    private boolean overPanel(double rawMx, double rawMy) {
        double mx = rawMx / uiScale;
        double my = rawMy / uiScale;
        return mx >= panelLeft && mx < panelLeft + PANEL_W && my >= panelTop && my < panelTop + PANEL_H;
    }

    @Override
    public boolean mouseClicked(double rawMx, double rawMy, int btn) {
        if (overPanel(rawMx, rawMy)) return super.mouseClicked(rawMx / uiScale, rawMy / uiScale, btn);
        setFocused(null);
        panning = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double rawMx, double rawMy, int btn) {
        if (panning) {
            panning = false;
            return true;
        }
        return super.mouseReleased(rawMx / uiScale, rawMy / uiScale, btn);
    }

    @Override
    public boolean mouseDragged(double rawMx, double rawMy, int btn, double dragX, double dragY) {
        if (panning) {
            parent.panViewBy((int) dragX, (int) dragY);
            return true;
        }
        return super.mouseDragged(rawMx / uiScale, rawMy / uiScale, btn, dragX / uiScale, dragY / uiScale);
    }

    @Override
    public boolean mouseScrolled(double rawMx, double rawMy, double scrollX, double delta) {
        if (!overPanel(rawMx, rawMy)) return parent.mouseScrolled(rawMx, rawMy, 0.0, delta);
        return super.mouseScrolled(rawMx / uiScale, rawMy / uiScale, 0.0, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
