package net.phoenixvine.chronicles.client.render;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;

public final class ArrangeLayouts {

    public enum Shape {
        KEEP,
        TREE,
        GRID,
        ROW,
        COLUMN,
        CIRCLE,
        SPIRAL,
        DIAMOND,
        STAR,
        WAVE,
        STAIRCASE
    }

    public enum Order {
        DEPENDENCY,
        LEFT_TO_RIGHT,
        TOP_TO_BOTTOM,
        NAME
    }

    public record Item(ResourceLocation id, int x, int y, List<ResourceLocation> prerequisites) {}

    public record Settings(Shape shape, Order order, boolean reverse, int spacingX, int spacingY, int columns,
                           int arcDegrees, int angle, boolean flipX, boolean flipY, int offsetX, int offsetY,
                           int snap, int points) {

        public static final int DEFAULT_POINTS = 5;
        public static final int MIN_POINTS = 3;
        public static final int MAX_POINTS = 16;
        public static final int DEFAULT_SPACING = 80;
        public static final int MIN_SPACING = 16;
        public static final int MAX_SPACING = 400;
        public static final int MIN_ARC = 20;
        public static final int MAX_ARC = 360;

        public Settings(Shape shape, Order order, boolean reverse, int spacingX, int spacingY, int columns,
                        int arcDegrees, int angle, boolean flipX, boolean flipY, int offsetX, int offsetY, int snap) {
            this(shape, order, reverse, spacingX, spacingY, columns, arcDegrees, angle, flipX, flipY, offsetX, offsetY,
                    snap, DEFAULT_POINTS);
        }

        public static Settings keep() {
            return new Settings(Shape.KEEP, Order.DEPENDENCY, false, DEFAULT_SPACING, DEFAULT_SPACING, 0, MAX_ARC, 0,
                    false, false, 0, 0, 0);
        }

        public static Settings of(Shape shape) {
            return keep().withShape(shape);
        }

        public Settings withShape(Shape newShape) {
            return new Settings(newShape, order, reverse, spacingX, spacingY, columns, arcDegrees, angle, flipX, flipY,
                    offsetX, offsetY, snap, points);
        }

        public Settings withAngle(int newAngle) {
            return new Settings(shape, order, reverse, spacingX, spacingY, columns, arcDegrees, newAngle, flipX, flipY,
                    offsetX, offsetY, snap, points);
        }

        public boolean isIdentity() {
            return shape == Shape.KEEP && angle % 360 == 0 && !flipX && !flipY && offsetX == 0 && offsetY == 0 &&
                    snap <= 1;
        }
    }

    private ArrangeLayouts() {}

    public static Map<ResourceLocation, int[]> compute(List<Item> items, Settings settings) {
        Map<ResourceLocation, int[]> out = new LinkedHashMap<>();
        if (items.isEmpty()) return out;

        double[] origin = center(originalPositions(items));
        Map<ResourceLocation, double[]> base = settings.shape() == Shape.KEEP ? originalPositions(items) :
                layout(items, settings);

        double[] baseCenter = center(base);
        double radians = Math.toRadians(settings.angle());
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        int snap = settings.snap();

        for (Map.Entry<ResourceLocation, double[]> e : base.entrySet()) {
            double dx = e.getValue()[0] - baseCenter[0];
            double dy = e.getValue()[1] - baseCenter[1];
            if (settings.flipX()) dx = -dx;
            if (settings.flipY()) dy = -dy;
            double rx = dx * cos - dy * sin;
            double ry = dx * sin + dy * cos;
            double x = origin[0] + rx + settings.offsetX();
            double y = origin[1] + ry + settings.offsetY();
            int ix = (int) Math.round(x);
            int iy = (int) Math.round(y);
            if (snap > 1) {
                ix = Math.round((float) ix / snap) * snap;
                iy = Math.round((float) iy / snap) * snap;
            }
            out.put(e.getKey(), new int[] { ix, iy });
        }
        return out;
    }

    public static int clampSpacing(int spacing) {
        return Math.max(Settings.MIN_SPACING, Math.min(Settings.MAX_SPACING, spacing));
    }

    private static Map<ResourceLocation, double[]> originalPositions(List<Item> items) {
        Map<ResourceLocation, double[]> out = new LinkedHashMap<>();
        for (Item item : items) out.put(item.id(), new double[] { item.x(), item.y() });
        return out;
    }

    private static double[] center(Map<ResourceLocation, double[]> positions) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] p : positions.values()) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]);
            maxY = Math.max(maxY, p[1]);
        }
        return new double[] { (minX + maxX) / 2.0, (minY + maxY) / 2.0 };
    }

    private static Map<ResourceLocation, double[]> layout(List<Item> items, Settings settings) {
        int sx = clampSpacing(settings.spacingX());
        int sy = clampSpacing(settings.spacingY());
        double yScale = sy / (double) sx;
        boolean tree = settings.shape() == Shape.TREE;
        List<List<Item>> layers = dependencyLayers(items, tree ? settings.order() : Order.DEPENDENCY,
                tree && settings.reverse());
        Map<ResourceLocation, double[]> out = new LinkedHashMap<>();

        if (tree) {
            for (int layer = 0; layer < layers.size(); layer++) {
                List<Item> column = layers.get(layer);
                for (int slot = 0; slot < column.size(); slot++) {
                    out.put(column.get(slot).id(), new double[] { layer * (double) sx, slot * sy * 0.7 });
                }
            }
            return out;
        }

        List<Item> ordered = settings.order() == Order.DEPENDENCY ? flatten(layers) :
                sortedBy(items, settings.order(), settings.reverse());
        if (settings.order() == Order.DEPENDENCY && settings.reverse()) Collections.reverse(ordered);
        int n = ordered.size();
        if (settings.shape() == Shape.STAR) {
            double[][] points = starPoints(n, sx, settings.points());
            for (int i = 0; i < n; i++) {
                out.put(ordered.get(i).id(), new double[] { points[i][0], points[i][1] * yScale });
            }
            return out;
        }
        for (int i = 0; i < n; i++) {
            double[] p = slot(settings, i, n, sx);
            out.put(ordered.get(i).id(), new double[] { p[0], p[1] * yScale });
        }
        return out;
    }

    private static List<Item> flatten(List<List<Item>> layers) {
        List<Item> ordered = new ArrayList<>();
        for (List<Item> layer : layers) ordered.addAll(layer);
        return ordered;
    }

    private static List<Item> sortedBy(List<Item> items, Order order, boolean reverse) {
        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(comparatorFor(order));
        if (reverse) Collections.reverse(sorted);
        return sorted;
    }

    private static Comparator<Item> comparatorFor(Order order) {
        return switch (order) {
            case LEFT_TO_RIGHT -> Comparator.<Item>comparingInt(Item::x).thenComparingInt(Item::y);
            case TOP_TO_BOTTOM -> Comparator.<Item>comparingInt(Item::y).thenComparingInt(Item::x);
            case NAME -> Comparator.comparing(item -> item.id().getPath());
            default -> Comparator.<Item>comparingInt(Item::y).thenComparingInt(Item::x);
        };
    }

    private static double[] slot(Settings settings, int i, int n, int s) {
        return switch (settings.shape()) {
            case GRID -> {
                int columns = settings.columns() > 0 ? settings.columns() : (int) Math.ceil(Math.sqrt(n));
                yield new double[] { (i % columns) * (double) s, (i / columns) * (double) s };
            }
            case ROW -> new double[] { i * (double) s, 0 };
            case COLUMN -> new double[] { 0, i * (double) s };
            case CIRCLE -> circleSlot(i, n, s, settings.arcDegrees());
            case SPIRAL -> spiralSlot(i, s);
            case DIAMOND -> diamondSlot(i, s);
            case WAVE -> new double[] { i * (double) s, Math.sin(i * 0.9) * s * 0.9 };
            case STAIRCASE -> {
                int step = i / 2;
                yield new double[] { (step + (i % 2)) * (double) s, step * (double) s };
            }
            default -> new double[] { 0, 0 };
        };
    }

    private static double[] circleSlot(int i, int n, int s, int arcDegrees) {
        if (n <= 1) return new double[] { 0, 0 };
        int arc = Math.max(Settings.MIN_ARC, Math.min(Settings.MAX_ARC, arcDegrees));
        double angle;
        double radius;
        if (arc >= Settings.MAX_ARC) {
            radius = Math.max(s, s * n / (2 * Math.PI));
            angle = 2 * Math.PI * i / n - Math.PI / 2;
        } else {
            double sweep = Math.toRadians(arc);
            radius = Math.max(s, s * (n - 1) / sweep);
            angle = -Math.PI / 2 - sweep / 2 + sweep * i / (n - 1);
        }
        return new double[] { Math.cos(angle) * radius, Math.sin(angle) * radius };
    }

    private static double[] spiralSlot(int i, int s) {
        if (i == 0) return new double[] { 0, 0 };
        double a = s / (2 * Math.PI);
        double theta = s * 0.8 / a;
        for (int k = 1; k < i; k++) {
            theta += s / Math.max(a * theta, s * 0.6);
        }
        double radius = a * theta;
        return new double[] { Math.cos(theta) * radius, Math.sin(theta) * radius };
    }

    private static double[][] starPoints(int n, int s, int requestedPoints) {
        double[][] points = new double[n][];
        if (n <= 1) {
            if (n == 1) points[0] = new double[] { 0, 0 };
            return points;
        }

        int tips = Math.max(Settings.MIN_POINTS, Math.min(Settings.MAX_POINTS, requestedPoints));
        int count = tips * 2;
        double inner = Math.max(0.25, Math.min(0.6,
                Math.cos(2 * Math.PI / tips) / Math.cos(Math.PI / tips)));
        double[][] vertices = new double[count][];
        for (int k = 0; k < count; k++) {
            double angle = -Math.PI / 2 + k * Math.PI / tips;
            double radius = k % 2 == 0 ? 1.0 : inner;
            vertices[k] = new double[] { Math.cos(angle) * radius, Math.sin(angle) * radius };
        }

        int placed = 0;
        if (n <= count) {
            java.util.TreeSet<Integer> chosen = new java.util.TreeSet<>();
            int tipCount = Math.min(n, tips);
            for (int i = 0; i < tipCount; i++) chosen.add(2 * (i * tips / tipCount));
            int valleys = n - tipCount;
            for (int j = 0; j < valleys; j++) chosen.add(2 * (j * tips / valleys) + 1);
            for (int index : chosen) points[placed++] = vertices[index].clone();
        } else {
            for (int i = 0; i < n; i++) {
                double u = i * (double) count / n;
                int edge = Math.min(count - 1, (int) u);
                double t = u - edge;
                double[] from = vertices[edge];
                double[] to = vertices[(edge + 1) % count];
                points[i] = new double[] { from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t };
            }
            for (int k = 0; k < count; k++) {
                points[(int) Math.round(k * (double) n / count) % n] = vertices[k].clone();
            }
        }

        double closest = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                closest = Math.min(closest, Math.hypot(points[i][0] - points[j][0], points[i][1] - points[j][1]));
            }
        }
        double scale = closest > 1e-6 ? s / closest : s;
        for (double[] p : points) {
            p[0] *= scale;
            p[1] *= scale;
        }
        return points;
    }

    private static double[] diamondSlot(int i, int s) {
        if (i == 0) return new double[] { 0, 0 };
        int ring = 1;
        int index = i - 1;
        while (index >= 4 * ring) {
            index -= 4 * ring;
            ring++;
        }
        int side = index / ring;
        int along = index % ring;
        int dx, dy;
        switch (side) {
            case 0 -> {
                dx = ring - along;
                dy = along;
            }
            case 1 -> {
                dx = -along;
                dy = ring - along;
            }
            case 2 -> {
                dx = -(ring - along);
                dy = -along;
            }
            default -> {
                dx = along;
                dy = -(ring - along);
            }
        }
        return new double[] { dx * (double) s, dy * (double) s };
    }

    static List<List<Item>> dependencyLayers(List<Item> items, Order order, boolean reverse) {
        Map<ResourceLocation, Item> byId = new LinkedHashMap<>();
        for (Item item : items) byId.put(item.id(), item);

        Map<ResourceLocation, List<ResourceLocation>> prereqsInSet = new HashMap<>();
        Map<ResourceLocation, List<ResourceLocation>> childrenInSet = new HashMap<>();
        for (Item item : items) {
            List<ResourceLocation> inSet = new ArrayList<>();
            for (ResourceLocation p : item.prerequisites()) {
                if (byId.containsKey(p) && !p.equals(item.id())) {
                    inSet.add(p);
                    childrenInSet.computeIfAbsent(p, k -> new ArrayList<>()).add(item.id());
                }
            }
            prereqsInSet.put(item.id(), inSet);
        }

        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.<Item>comparingInt(Item::y).thenComparingInt(Item::x));

        Map<ResourceLocation, Integer> layerOf = new HashMap<>();
        Queue<ResourceLocation> queue = new ArrayDeque<>();
        for (Item item : sorted) {
            if (prereqsInSet.get(item.id()).isEmpty()) {
                layerOf.put(item.id(), 0);
                queue.add(item.id());
            }
        }

        int safety = items.size() * items.size() + 1;
        while (!queue.isEmpty() && safety-- > 0) {
            ResourceLocation id = queue.poll();
            int mine = layerOf.getOrDefault(id, 0);
            for (ResourceLocation child : childrenInSet.getOrDefault(id, List.of())) {
                if (layerOf.getOrDefault(child, -1) < mine + 1) {
                    layerOf.put(child, mine + 1);
                    queue.add(child);
                }
            }
        }
        for (Item item : items) layerOf.putIfAbsent(item.id(), 0);

        Map<Integer, List<Item>> byLayer = new TreeMap<>();
        for (Item item : sorted) byLayer.computeIfAbsent(layerOf.get(item.id()), k -> new ArrayList<>()).add(item);

        for (Map.Entry<Integer, List<Item>> e : byLayer.entrySet()) {
            if (order == Order.DEPENDENCY) {
                if (e.getKey() > 0) {
                    e.getValue().sort(
                            Comparator.comparingDouble(item -> barycenter(item, prereqsInSet, layerOf, byLayer)));
                }
            } else {
                e.getValue().sort(comparatorFor(order));
            }
            if (reverse) Collections.reverse(e.getValue());
        }
        return new ArrayList<>(byLayer.values());
    }

    private static double barycenter(Item item, Map<ResourceLocation, List<ResourceLocation>> prereqsInSet,
                                     Map<ResourceLocation, Integer> layerOf, Map<Integer, List<Item>> byLayer) {
        List<ResourceLocation> prereqs = prereqsInSet.get(item.id());
        if (prereqs.isEmpty()) return 0.0;
        double sum = 0;
        for (ResourceLocation p : prereqs) {
            List<Item> column = byLayer.getOrDefault(layerOf.getOrDefault(p, 0), List.of());
            int index = 0;
            for (int i = 0; i < column.size(); i++) {
                if (column.get(i).id().equals(p)) {
                    index = i;
                    break;
                }
            }
            sum += index;
        }
        return sum / prereqs.size();
    }
}
