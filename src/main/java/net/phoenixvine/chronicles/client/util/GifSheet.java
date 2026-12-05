package net.phoenixvine.chronicles.client.util;

import net.minecraft.resources.ResourceLocation;

import com.mojang.blaze3d.platform.NativeImage;
import org.w3c.dom.Node;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;

final class GifSheet {

    private static final int MAX_SHEET_HEIGHT = 8192;
    private static final Map<ResourceLocation, int[]> FRAME_SIZES = new HashMap<>();

    private GifSheet() {}

    static int[] frameSize(ResourceLocation rl, NativeImage img) {
        int[] frame = FRAME_SIZES.get(rl);
        return frame != null ? frame.clone() : new int[] { img.getWidth(), img.getHeight() };
    }

    static NativeImage load(ResourceLocation rl, Path file) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) throw new IOException("No GIF reader available");
            ImageReader reader = readers.next();
            reader.setInput(in);
            try {
                int count = reader.getNumImages(true);
                int[] logical = logicalSize(reader);
                int w = logical[0], h = logical[1];
                count = Math.max(1, Math.min(count, MAX_SHEET_HEIGHT / h));

                BufferedImage canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                NativeImage sheet = new NativeImage(w, h * count, true);
                List<Integer> ticks = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    BufferedImage frame = reader.read(i);
                    IIOMetadata meta = reader.getImageMetadata(i);
                    int[] pos = framePosition(meta);
                    String disposal = disposal(meta);
                    BufferedImage before = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;

                    Graphics2D g = canvas.createGraphics();
                    g.drawImage(frame, pos[0], pos[1], null);
                    g.dispose();

                    for (int y = 0; y < h; y++) {
                        for (int x = 0; x < w; x++) {
                            sheet.setPixelRGBA(x, i * h + y, toAbgr(canvas.getRGB(x, y)));
                        }
                    }
                    ticks.add(Math.max(1, Math.round(delayCentis(meta) / 5f)));

                    if ("restoreToBackgroundColor".equals(disposal)) {
                        Graphics2D c = canvas.createGraphics();
                        c.setComposite(AlphaComposite.Clear);
                        c.fillRect(pos[0], pos[1], frame.getWidth(), frame.getHeight());
                        c.dispose();
                    } else if (before != null) {
                        canvas = before;
                    }
                }
                FRAME_SIZES.put(rl, new int[] { w, h });
                AnimatedTexture.registerSheet(rl, w, h * count, w, h,
                        ticks.stream().mapToInt(Integer::intValue).toArray());
                return sheet;
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static int toAbgr(int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return a << 24 | b << 16 | gr << 8 | r;
    }

    private static int[] logicalSize(ImageReader reader) throws IOException {
        IIOMetadata stream = reader.getStreamMetadata();
        if (stream != null) {
            Node root = stream.getAsTree(stream.getNativeMetadataFormatName());
            Node screen = child(root, "LogicalScreenDescriptor");
            if (screen != null) {
                int w = attr(screen, "logicalScreenWidth", 0), h = attr(screen, "logicalScreenHeight", 0);
                if (w > 0 && h > 0) return new int[] { w, h };
            }
        }
        BufferedImage first = reader.read(0);
        return new int[] { first.getWidth(), first.getHeight() };
    }

    private static int[] framePosition(IIOMetadata meta) {
        Node desc = child(meta.getAsTree(meta.getNativeMetadataFormatName()), "ImageDescriptor");
        return desc == null ? new int[] { 0, 0 } :
                new int[] { attr(desc, "imageLeftPosition", 0), attr(desc, "imageTopPosition", 0) };
    }

    private static String disposal(IIOMetadata meta) {
        Node gce = child(meta.getAsTree(meta.getNativeMetadataFormatName()), "GraphicControlExtension");
        return gce == null ? "none" : ((org.w3c.dom.Element) gce).getAttribute("disposalMethod");
    }

    private static int delayCentis(IIOMetadata meta) {
        Node gce = child(meta.getAsTree(meta.getNativeMetadataFormatName()), "GraphicControlExtension");
        return gce == null ? 10 : attr(gce, "delayTime", 10);
    }

    private static Node child(Node root, String name) {
        for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals(name)) return n;
        }
        return null;
    }

    private static int attr(Node node, String name, int fallback) {
        Node a = node.getAttributes().getNamedItem(name);
        if (a == null) return fallback;
        try {
            return Integer.parseInt(a.getNodeValue());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
