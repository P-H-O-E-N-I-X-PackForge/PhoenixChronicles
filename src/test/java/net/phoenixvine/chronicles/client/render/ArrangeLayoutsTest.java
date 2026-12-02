package net.phoenixvine.chronicles.client.render;

import net.minecraft.resources.ResourceLocation;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Item;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Order;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Settings;
import net.phoenixvine.chronicles.client.render.ArrangeLayouts.Shape;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrangeLayoutsTest {

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("phoenix_chronicles", path);
    }

    private static List<Item> scattered(int count) {
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            items.add(new Item(id("q" + i), 300 + (i * 37) % 151, 200 + (i * 53) % 173, List.of()));
        }
        return items;
    }

    private static Settings of(Shape shape) {
        return Settings.of(shape);
    }

    private static double distance(int[] a, int[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    private static List<Item> moved(List<Item> items, Map<ResourceLocation, int[]> positions) {
        List<Item> out = new ArrayList<>();
        for (Item item : items) {
            int[] p = positions.get(item.id());
            out.add(new Item(item.id(), p[0], p[1], item.prerequisites()));
        }
        return out;
    }

    @Test
    void keepWithNoTransformChangesNothing() {
        List<Item> items = scattered(7);
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, Settings.keep());
        for (Item item : items) assertArrayEquals(new int[] { item.x(), item.y() }, out.get(item.id()));
    }

    @Test
    void aQuarterTurnRotatesAroundTheCenterOfTheSelection() {
        List<Item> items = List.of(
                new Item(id("a"), 0, 0, List.of()),
                new Item(id("b"), 100, 0, List.of()));
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, Settings.keep().withAngle(90));
        assertArrayEquals(new int[] { 50, -50 }, out.get(id("a")));
        assertArrayEquals(new int[] { 50, 50 }, out.get(id("b")));
    }

    @Test
    void aFullTurnGivesTheOriginalPositions() {
        List<Item> items = scattered(9);
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, Settings.keep().withAngle(360));
        for (Item item : items) assertArrayEquals(new int[] { item.x(), item.y() }, out.get(item.id()));
    }

    @Test
    void anyAngleKeepsTheDistancesBetweenQuests() {
        List<Item> items = scattered(8);
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, Settings.keep().withAngle(37));
        for (int i = 0; i < items.size(); i++) {
            for (int j = i + 1; j < items.size(); j++) {
                double before = Math.hypot(items.get(i).x() - items.get(j).x(), items.get(i).y() - items.get(j).y());
                double after = distance(out.get(items.get(i).id()), out.get(items.get(j).id()));
                assertEquals(before, after, 1.5);
            }
        }
    }

    @Test
    void flippingTwiceGivesTheOriginalPositions() {
        List<Item> items = scattered(6);
        Settings flip = new Settings(Shape.KEEP, Order.DEPENDENCY, false, 80, 80, 0, 360, 0, true, true, 0, 0, 0);
        List<Item> twice = moved(moved(items, ArrangeLayouts.compute(items, flip)),
                ArrangeLayouts.compute(moved(items, ArrangeLayouts.compute(items, flip)), flip));
        for (int i = 0; i < items.size(); i++) {
            assertEquals(items.get(i).x(), twice.get(i).x());
            assertEquals(items.get(i).y(), twice.get(i).y());
        }
    }

    @Test
    void everyShapeKeepsQuestsApart() {
        for (Shape shape : Shape.values()) {
            if (shape == Shape.KEEP) continue;
            List<Item> items = scattered(13);
            Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, of(shape));
            assertEquals(items.size(), out.size(), shape + " must place every quest");

            List<int[]> points = new ArrayList<>(out.values());
            for (int i = 0; i < points.size(); i++) {
                for (int j = i + 1; j < points.size(); j++) {
                    assertTrue(distance(points.get(i), points.get(j)) >= 50,
                            shape + " puts two quests too close together");
                }
            }
        }
    }

    @Test
    void circleQuestsAreEquallyFarFromTheCenter() {
        List<Item> items = scattered(10);
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, of(Shape.CIRCLE));
        double cx = 0, cy = 0;
        for (int[] p : out.values()) {
            cx += p[0];
            cy += p[1];
        }
        cx /= out.size();
        cy /= out.size();
        double first = Math.hypot(out.get(id("q0"))[0] - cx, out.get(id("q0"))[1] - cy);
        for (int[] p : out.values()) assertEquals(first, Math.hypot(p[0] - cx, p[1] - cy), 3.0);
    }

    @Test
    void starPlacesEveryQuestForAnyCount() {
        for (int count : new int[] { 1, 2, 5, 10, 11, 23 }) {
            Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(scattered(count), of(Shape.STAR));
            assertEquals(count, out.size());
        }
    }

    @Test
    void aShortArcSpansLessThanAFullCircle() {
        List<Item> items = scattered(9);
        Settings full = of(Shape.CIRCLE);
        Settings arc = new Settings(Shape.CIRCLE, Order.DEPENDENCY, false, 80, 80, 0, 120, 0, false, false, 0, 0, 0);
        int[] a = ArrangeLayouts.compute(items, arc).get(id("q0"));
        int[] b = ArrangeLayouts.compute(items, arc).get(id("q8"));
        int[] c = ArrangeLayouts.compute(items, full).get(id("q0"));
        int[] d = ArrangeLayouts.compute(items, full).get(id("q8"));
        assertTrue(distance(a, b) > distance(c, d),
                "the ends of an open arc sit further apart than neighbours on a ring");
    }

    @Test
    void gridUsesTheRequestedColumnsAndSeparateSpacing() {
        List<Item> items = scattered(6);
        Settings grid = new Settings(Shape.GRID, Order.LEFT_TO_RIGHT, false, 100, 50, 3, 360, 0, false, false, 0, 0,
                0);
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, grid);
        List<int[]> points = new ArrayList<>(out.values());
        long distinctX = points.stream().map(p -> p[0]).distinct().count();
        long distinctY = points.stream().map(p -> p[1]).distinct().count();
        assertEquals(3, distinctX);
        assertEquals(2, distinctY);
        int minX = points.stream().mapToInt(p -> p[0]).min().orElseThrow();
        int maxX = points.stream().mapToInt(p -> p[0]).max().orElseThrow();
        int minY = points.stream().mapToInt(p -> p[1]).min().orElseThrow();
        int maxY = points.stream().mapToInt(p -> p[1]).max().orElseThrow();
        assertEquals(200, maxX - minX);
        assertEquals(50, maxY - minY);
    }

    @Test
    void orderByNameThenReverseFlipsTheSequence() {
        List<Item> items = List.of(
                new Item(id("b"), 0, 0, List.of()),
                new Item(id("a"), 10, 0, List.of()),
                new Item(id("c"), 20, 0, List.of()));
        Settings forward = new Settings(Shape.ROW, Order.NAME, false, 80, 80, 0, 360, 0, false, false, 0, 0, 0);
        Settings backward = new Settings(Shape.ROW, Order.NAME, true, 80, 80, 0, 360, 0, false, false, 0, 0, 0);
        Map<ResourceLocation, int[]> f = ArrangeLayouts.compute(items, forward);
        Map<ResourceLocation, int[]> r = ArrangeLayouts.compute(items, backward);
        assertTrue(f.get(id("a"))[0] < f.get(id("b"))[0]);
        assertTrue(f.get(id("b"))[0] < f.get(id("c"))[0]);
        assertTrue(r.get(id("c"))[0] < r.get(id("b"))[0]);
        assertTrue(r.get(id("b"))[0] < r.get(id("a"))[0]);
    }

    @Test
    void snapPutsEveryQuestOnTheGridAndOffsetMovesTheWholeSet() {
        List<Item> items = scattered(7);
        Settings snapped = new Settings(Shape.CIRCLE, Order.DEPENDENCY, false, 80, 80, 0, 360, 25, false, false, 0, 0,
                16);
        for (int[] p : ArrangeLayouts.compute(items, snapped).values()) {
            assertEquals(0, Math.floorMod(p[0], 16));
            assertEquals(0, Math.floorMod(p[1], 16));
        }

        Settings base = Settings.keep();
        Settings shifted = new Settings(Shape.KEEP, Order.DEPENDENCY, false, 80, 80, 0, 360, 0, false, false, 30, -20,
                0);
        Map<ResourceLocation, int[]> a = ArrangeLayouts.compute(items, base);
        Map<ResourceLocation, int[]> b = ArrangeLayouts.compute(items, shifted);
        for (Item item : items) {
            assertEquals(a.get(item.id())[0] + 30, b.get(item.id())[0]);
            assertEquals(a.get(item.id())[1] - 20, b.get(item.id())[1]);
        }
    }

    @Test
    void treePutsADependentToTheRightOfItsPrerequisite() {
        List<Item> items = List.of(
                new Item(id("root"), 500, 500, List.of()),
                new Item(id("mid"), 100, 100, List.of(id("root"))),
                new Item(id("leaf"), 900, 100, List.of(id("mid"))));
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, of(Shape.TREE));
        assertTrue(out.get(id("mid"))[0] > out.get(id("root"))[0]);
        assertTrue(out.get(id("leaf"))[0] > out.get(id("mid"))[0]);
    }

    @Test
    void prerequisitesOutsideTheSetAreIgnored() {
        List<Item> items = List.of(
                new Item(id("a"), 0, 0, List.of(id("elsewhere"))),
                new Item(id("b"), 50, 0, List.of(id("a"))));
        Map<ResourceLocation, int[]> out = ArrangeLayouts.compute(items, of(Shape.TREE));
        assertTrue(out.get(id("b"))[0] > out.get(id("a"))[0]);
    }

    @Test
    void emptyInputGivesEmptyOutput() {
        assertTrue(ArrangeLayouts.compute(List.of(), of(Shape.GRID)).isEmpty());
    }
}
