package net.phoenixvine.chronicles.client.render;

import net.minecraft.resources.ResourceLocation;
import net.phoenixvine.chronicles.client.screen.ChronicleOverviewScreen;
import net.phoenixvine.chronicles.client.screen.utils.ScreenContext;
import net.phoenixvine.chronicles.common.codec.QuestFileSaver;
import net.phoenixvine.chronicles.common.model.QuestNode;
import net.phoenixvine.chronicles.common.model.QuestState;
import net.phoenixvine.chronicles.common.registry.QuestTreeRegistry;

import java.util.*;

public class GraphLayoutEngine {

    private final ScreenContext ctx;
    private final ChronicleOverviewScreen dragState;
    private final ChronicleOverviewScreen layoutState;

    public GraphLayoutEngine(ScreenContext ctx, ChronicleOverviewScreen dragState,
                             ChronicleOverviewScreen layoutState) {
        this.ctx = ctx;
        this.dragState = dragState;
        this.layoutState = layoutState;
    }

    public void placeNodeRecursive(QuestNode node, int cl, int cr) {
        if (dragState.nodeButtons().containsKey(node.getId())) return;
        if (layoutState.hiddenByCollapse().contains(node.getId())) return;

        if (layoutState.hideCompleted() && layoutState.playerData() != null &&
                layoutState.playerData().getQuestState(node.getId(), QuestState.LOCKED) == QuestState.COMPLETED) {
            for (QuestNode child : node.getChildren()) placeNodeRecursive(child, cl, cr);
            return;
        }

        int cx = node.getCustomX();
        int cy = node.getCustomY();

        int sz = scaledNodeSize(node);
        int sx = (int) (cx * ctx.posZoom()) + dragState.viewOffX() + cl - sz / 2;
        int sy = (int) (cy * ctx.posZoom()) + dragState.viewOffY() + ChronicleOverviewScreen.HEADER_H - sz / 2;

        boolean offCanvas = sx < cl - sz - 2 || sx > cr + 2 || sy < ChronicleOverviewScreen.HEADER_H - sz - 2 ||
                sy > ctx.height() + 2;

        ChronicleOverviewScreen.NodeHitbox hb = new ChronicleOverviewScreen.NodeHitbox();
        hb.x = sx;
        hb.y = sy;
        hb.w = sz;
        hb.h = sz;
        hb.visible = !offCanvas;
        if (!ctx.isDevMode() && layoutState.isGatedHidden(node)) hb.active = false;
        dragState.nodeButtons().put(node.getId(), hb);
        ctx.nodeScreenPos().put(node.getId(), new int[] { sx, sy });

        for (QuestNode child : node.getChildren()) {
            if (layoutState.catMatches(child)) placeNodeRecursive(child, cl, cr);
        }
    }

    private static final int MIN_NODE_FLOOR_PX = 12;
    private static final float NORMAL_NODE_PX = 40f;

    public int scaledNodeSize(QuestNode node) {
        float pixelSize = node.getNodePixelSize();
        if (node.getSizeOverridePx() <= 0) pixelSize *= NodeShapeRenderer.visualSizeScale(node.getShapeType());
        float zoom = ctx.rawZoom();
        int floorPx = Math.max(MIN_NODE_FLOOR_PX / 4, Math.round(MIN_NODE_FLOOR_PX * pixelSize / NORMAL_NODE_PX));
        return Math.max(floorPx, Math.round(pixelSize * zoom));
    }

    public int scaledNodeSize() {
        return Math.max(ChronicleOverviewScreen.MIN_NODE_PX,
                Math.round(ChronicleOverviewScreen.NODE_SIZE * ctx.rawZoom()));
    }

    public List<QuestNode> arrangeTargets() {
        String chapter = ctx.selectedChapter();
        Set<ResourceLocation> selection = layoutState.multiSelectionIds();
        return QuestTreeRegistry.getAllQuests().values().stream()
                .filter(n -> chapter.equalsIgnoreCase(n.getChapter()))
                .filter(n -> selection.isEmpty() || selection.contains(n.getId()))
                .toList();
    }

    public Map<ResourceLocation, int[]> snapshotPositions(List<QuestNode> nodes) {
        Map<ResourceLocation, int[]> out = new LinkedHashMap<>();
        for (QuestNode n : nodes) out.put(n.getId(), new int[] { n.getCustomX(), n.getCustomY() });
        return out;
    }

    public Map<ResourceLocation, int[]> computeArrangement(List<QuestNode> nodes, ArrangeLayouts.Settings settings) {
        List<ArrangeLayouts.Item> items = new ArrayList<>();
        for (QuestNode n : nodes) {
            List<ResourceLocation> prereqs = new ArrayList<>();
            for (QuestNode p : n.getPrerequisites()) prereqs.add(p.getId());
            items.add(new ArrangeLayouts.Item(n.getId(), n.getCustomX(), n.getCustomY(), prereqs));
        }
        return ArrangeLayouts.compute(items, settings);
    }

    public void previewPositions(List<QuestNode> nodes, Map<ResourceLocation, int[]> positions) {
        for (QuestNode n : nodes) {
            int[] pos = positions.get(n.getId());
            if (pos != null) n.setCustomPosition(pos[0], pos[1]);
        }
        dragState.rebuild();
    }

    public void commitArrangement(List<QuestNode> nodes, Map<ResourceLocation, int[]> oldPositions,
                                  Map<ResourceLocation, int[]> newPositions) {
        for (QuestNode n : nodes) {
            int[] pos = newPositions.get(n.getId());
            if (pos != null) n.setCustomPosition(pos[0], pos[1]);
            QuestFileSaver.saveOneQuestToDisk(n, false);
        }
        dragState.rebuild();
        ctx.setFeedback(ChroniclesUIKit.label("phoenix_chronicles.screen.arrange.arranged_d_quest_s"), nodes.size());
        ctx.undoRedo().push(
                () -> applyPositions(nodes, oldPositions),
                () -> applyPositions(nodes, newPositions));
    }

    public void arrange(ArrangeLayouts.Settings settings) {
        List<QuestNode> nodes = arrangeTargets();
        if (nodes.isEmpty()) return;
        Map<ResourceLocation, int[]> oldPositions = snapshotPositions(nodes);
        commitArrangement(nodes, oldPositions, computeArrangement(nodes, settings));
    }

    public void swap(QuestNode a, QuestNode b) {
        List<QuestNode> nodes = List.of(a, b);
        Map<ResourceLocation, int[]> before = snapshotPositions(nodes);
        Map<ResourceLocation, int[]> after = new LinkedHashMap<>();
        after.put(a.getId(), before.get(b.getId()));
        after.put(b.getId(), before.get(a.getId()));
        applyPositions(nodes, after);
        ctx.setFeedback(ChroniclesUIKit.label("phoenix_chronicles.screen.graph_layout_engine.swapped_quests"));
        ctx.undoRedo().push(
                () -> applyPositions(nodes, before),
                () -> applyPositions(nodes, after));
    }

    public void autoArrangeChapter() {
        arrange(ArrangeLayouts.Settings.of(ArrangeLayouts.Shape.TREE));
    }

    public void rotateChapter90() {
        arrange(ArrangeLayouts.Settings.keep().withAngle(90));
    }

    private void applyPositions(List<QuestNode> nodes, Map<ResourceLocation, int[]> positions) {
        for (QuestNode n : nodes) {
            int[] pos = positions.get(n.getId());
            if (pos != null) {
                n.setCustomPosition(pos[0], pos[1]);
                QuestFileSaver.saveOneQuestToDisk(n, false);
            }
        }
        dragState.rebuild();
    }
}
