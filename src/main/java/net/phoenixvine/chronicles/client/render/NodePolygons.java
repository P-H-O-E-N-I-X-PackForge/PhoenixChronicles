package net.phoenixvine.chronicles.client.render;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class NodePolygons {

    public record Poly(String id, float[] xs, float[] ys, float iconInset) {

        public int size() {
            return xs.length;
        }

        public float[][] verts() {
            float[][] out = new float[xs.length][2];
            for (int i = 0; i < xs.length; i++) {
                out[i][0] = xs[i];
                out[i][1] = ys[i];
            }
            return out;
        }
    }

    private static final Map<String, Poly> BY_ID = new LinkedHashMap<>();
    private static final List<Poly> BY_INDEX = new ArrayList<>();

    static {
        add("OCTAGON", regular(8, Math.PI / 8, 1f / (float) Math.cos(Math.PI / 8)), 0.85f);
        add("GEAR", gear(8, 0.72f, 0.3f, 0.17f), 0.6f);
        add("HEART", heart(40), 0.6f);
        add("BOLT", new float[][] { { 0.5f, -1f }, { -0.5f, 0.1f }, { -0.05f, 0.1f }, { -0.4f, 1f },
                { 0.55f, -0.25f }, { 0.05f, -0.25f } }, 0.45f);
        add("ARROW", new float[][] { { 0f, -1f }, { 0.9f, 0f }, { 0.45f, 0f }, { 0.45f, 1f }, { -0.45f, 1f },
                { -0.45f, 0f }, { -0.9f, 0f } }, 0.55f);
        add("SPARKLE", new float[][] { { 0f, -1f }, { 0.25f, -0.25f }, { 1f, 0f }, { 0.25f, 0.25f }, { 0f, 1f },
                { -0.25f, 0.25f }, { -1f, 0f }, { -0.25f, -0.25f } }, 0.35f);
    }

    private NodePolygons() {}

    private static void add(String id, float[][] verts, float iconInset) {
        float[] xs = new float[verts.length], ys = new float[verts.length];
        for (int i = 0; i < verts.length; i++) {
            xs[i] = verts[i][0];
            ys[i] = verts[i][1];
        }
        Poly poly = new Poly(id, xs, ys, iconInset);
        BY_ID.put(id, poly);
        BY_INDEX.add(poly);
    }

    public static @Nullable Poly get(@Nullable String shape) {
        return shape == null ? null : BY_ID.get(shape.toUpperCase(Locale.ROOT));
    }

    public static int indexOf(@Nullable String shape) {
        Poly poly = get(shape);
        return poly == null ? -1 : BY_INDEX.indexOf(poly);
    }

    public static @Nullable Poly byIndex(int index) {
        return index >= 0 && index < BY_INDEX.size() ? BY_INDEX.get(index) : null;
    }

    public static float boundaryRadius(Poly poly, float angle, float radius) {
        float dirX = (float) Math.cos(angle), dirY = (float) Math.sin(angle);
        float best = 0f;
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x1 = poly.xs()[i], y1 = poly.ys()[i];
            float edgeDx = poly.xs()[j] - x1, edgeDy = poly.ys()[j] - y1;
            float denom = dirX * edgeDy - dirY * edgeDx;
            if (Math.abs(denom) < 1e-6f) continue;
            float r = (x1 * edgeDy - y1 * edgeDx) / denom;
            if (r < 0f) continue;
            float t = Math.abs(edgeDx) > Math.abs(edgeDy) ? (dirX * r - x1) / edgeDx : (dirY * r - y1) / edgeDy;
            if (t >= -0.01f && t <= 1.01f && r > best) best = r;
        }
        return best * radius;
    }

    private static float[][] regular(int sides, double startAngle, float r) {
        float[][] verts = new float[sides][2];
        for (int i = 0; i < sides; i++) {
            double a = startAngle + i * 2 * Math.PI / sides;
            verts[i][0] = (float) (Math.cos(a) * r);
            verts[i][1] = (float) (Math.sin(a) * r);
        }
        return verts;
    }

    private static float[][] gear(int teeth, float rootR, float rootHalf, float tipHalf) {
        float[][] verts = new float[teeth * 4][2];
        int k = 0;
        for (int t = 0; t < teeth; t++) {
            double c = -Math.PI / 2 + t * 2 * Math.PI / teeth;
            double[] angles = { c - rootHalf, c - tipHalf, c + tipHalf, c + rootHalf };
            float[] radii = { rootR, 1f, 1f, rootR };
            for (int i = 0; i < 4; i++) {
                verts[k][0] = (float) (Math.cos(angles[i]) * radii[i]);
                verts[k][1] = (float) (Math.sin(angles[i]) * radii[i]);
                k++;
            }
        }
        return verts;
    }

    private static float[][] heart(int points) {
        float[][] verts = new float[points][2];
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < points; i++) {
            double t = i * 2 * Math.PI / points;
            double x = 16 * Math.pow(Math.sin(t), 3);
            double y = -(13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t));
            verts[i][0] = (float) (x / 16.0);
            verts[i][1] = (float) y;
            minY = Math.min(minY, verts[i][1]);
            maxY = Math.max(maxY, verts[i][1]);
        }
        float mid = (minY + maxY) / 2f, half = (maxY - minY) / 2f;
        for (float[] v : verts) v[1] = (v[1] - mid) / half;
        return verts;
    }
}
