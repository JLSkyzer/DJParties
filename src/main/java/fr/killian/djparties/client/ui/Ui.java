package fr.killian.djparties.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/**
 * Dessin sur une grille virtuelle de 1920 x 1080, quelle que soit la taille de la fenetre : les ecrans du mod
 * dessinent en coordonnees virtuelles et {@link VirtualLayout} les met a l'echelle. Tout est trace (rectangles,
 * degrades, texte TTF), donc net a toute resolution.
 */
public final class Ui {
    public static final int W = 1920;
    public static final int H = 1080;
    public static final ResourceLocation FONT = new ResourceLocation("djparties", "ui");

    public static final int BG = 0xFF0B0D12;
    public static final int PANEL = 0xFF151922;
    public static final int PANEL_HI = 0xFF1D222E;
    public static final int LINE = 0xFF2A3040;
    public static final int TEXT = 0xFFE8EAF0;
    public static final int MUTED = 0xFF8C93A6;
    public static final int ACCENT = 0xFF22D3EE;
    public static final int GOOD = 0xFF34D399;
    public static final int BAD = 0xFFF87171;
    public static final int[] CUE_COLORS = {0xFFF43F5E, 0xFFF59E0B, 0xFF34D399, 0xFF60A5FA, 0xFFA78BFA, 0xFFF472B6, 0xFFFACC15, 0xFF22D3EE};

    public static void rect(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, color);
    }

    public static void border(GuiGraphics g, int x, int y, int w, int h, int t, int color) {
        rect(g, x, y, w, t, color);
        rect(g, x, y + h - t, w, t, color);
        rect(g, x, y + t, t, h - 2 * t, color);
        rect(g, x + w - t, y + t, t, h - 2 * t, color);
    }

    public static void vgrad(GuiGraphics g, int x, int y, int w, int h, int top, int bottom) {
        g.fillGradient(x, y, x + w, y + h, top, bottom);
    }

    /** Rectangle aux coins arrondis (rayon <= 12) : bandes horizontales de largeur decroissante aux coins. */
    public static void rrect(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        rect(g, x, y + r, w, h - 2 * r, color);
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
            rect(g, x + inset, y + i, w - 2 * inset, 1, color);
            rect(g, x + inset, y + h - 1 - i, w - 2 * inset, 1, color);
        }
    }

    /** Trait epais entre deux points, en petits carres (suffisant pour des icones). */
    public static void line(GuiGraphics g, int x1, int y1, int x2, int y2, int thickness, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (steps == 0 ? 0 : (x2 - x1) * i / steps);
            int y = y1 + (steps == 0 ? 0 : (y2 - y1) * i / steps);
            rect(g, x - thickness / 2, y - thickness / 2, thickness, thickness, color);
        }
    }

    public static void triangleUp(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int i = 0; i <= half; i++) {
            rect(g, cx - i, cy - half / 2 + i, 2 * i + 1, 1, color);
        }
    }

    public static void triangleDown(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int i = 0; i <= half; i++) {
            rect(g, cx - i, cy + half / 2 - i, 2 * i + 1, 1, color);
        }
    }

    private static Component styled(String s) {
        return Component.literal(s).withStyle(Style.EMPTY.withFont(FONT));
    }

    /** Texte dont la hauteur de ligne vaut {@code size} unites virtuelles (le haut du texte est en y). */
    public static void text(GuiGraphics g, String s, int x, int y, int size, int color) {
        float k = size / 9f;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(k, k, 1);
        g.drawString(Minecraft.getInstance().font, styled(s), 0, 0, color, false);
        g.pose().popPose();
    }

    public static int textWidth(String s, int size) {
        return Math.round(Minecraft.getInstance().font.width(styled(s)) * size / 9f);
    }

    public static void textCentered(GuiGraphics g, String s, int cx, int y, int size, int color) {
        text(g, s, cx - textWidth(s, size) / 2, y, size, color);
    }

    public static void textRight(GuiGraphics g, String s, int right, int y, int size, int color) {
        text(g, s, right - textWidth(s, size), y, size, color);
    }

    /** Coupe le texte avec "..." pour qu'il tienne dans maxWidth. */
    public static String fit(String s, int size, int maxWidth) {
        if (textWidth(s, size) <= maxWidth) {
            return s;
        }
        String cut = s;
        while (cut.length() > 1 && textWidth(cut + "...", size) > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    /** m:ss.d */
    public static String time(long ms) {
        long tenths = Math.max(0, ms) / 100;
        return String.format("%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    public static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gr = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | gr << 8 | bl;
    }

    // ------------------------------------------------------------------ formes tracees directement (sans fill() par pixel)

    private static BufferBuilder begin(VertexFormat.Mode mode) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(mode, DefaultVertexFormat.POSITION_COLOR);
        return b;
    }

    private static void finish(BufferBuilder b) {
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
    }

    private static void vertex(BufferBuilder b, Matrix4f m, float x, float y, int c) {
        b.vertex(m, x, y, 0).color((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >>> 24) & 255).endVertex();
    }

    private static int segments(float r) {
        return Math.max(24, Math.min(120, (int) (r * 0.9f)));
    }

    public static void disc(GuiGraphics g, float cx, float cy, float r, int color) {
        g.flush();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = begin(VertexFormat.Mode.TRIANGLE_FAN);
        vertex(b, m, cx, cy, color);
        int n = segments(r);
        for (int i = 0; i <= n; i++) {
            double a = 2 * Math.PI * i / n;
            vertex(b, m, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, color);
        }
        finish(b);
    }

    /** Portion de couronne entre deux rayons, de a0 a a1 (radians, 0 = droite, sens des aiguilles d'une montre a l'ecran). */
    public static void arc(GuiGraphics g, float cx, float cy, float rIn, float rOut, double a0, double a1, int color) {
        g.flush();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = begin(VertexFormat.Mode.TRIANGLE_STRIP);
        int n = Math.max(2, (int) (segments(rOut) * Math.abs(a1 - a0) / (2 * Math.PI)) + 1);
        for (int i = 0; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            vertex(b, m, cx + c * rOut, cy + s * rOut, color);
            vertex(b, m, cx + c * rIn, cy + s * rIn, color);
        }
        finish(b);
    }

    public static void triangle(GuiGraphics g, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        g.flush();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = begin(VertexFormat.Mode.TRIANGLES);
        vertex(b, m, x1, y1, color);
        vertex(b, m, x2, y2, color);
        vertex(b, m, x3, y3, color);
        finish(b);
    }

    public static void ring(GuiGraphics g, float cx, float cy, float rIn, float rOut, int color) {
        arc(g, cx, cy, rIn, rOut, 0, 2 * Math.PI, color);
    }

    /** Lot de rectangles de couleurs differentes dessines en un seul envoi (formes d'onde, vu-metres). */
    public static final class RectBatch {
        private final java.util.ArrayList<float[]> rects = new java.util.ArrayList<>();
        private final java.util.ArrayList<Integer> colors = new java.util.ArrayList<>();

        public void add(float x, float y, float w, float h, int color) {
            rects.add(new float[]{x, y, w, h});
            colors.add(color);
        }

        public void draw(GuiGraphics g) {
            if (rects.isEmpty()) {
                return;
            }
            g.flush();
            Matrix4f m = g.pose().last().pose();
            BufferBuilder b = begin(VertexFormat.Mode.QUADS);
            for (int i = 0; i < rects.size(); i++) {
                float[] r = rects.get(i);
                int c = colors.get(i);
                vertex(b, m, r[0], r[1], c);
                vertex(b, m, r[0], r[1] + r[3], c);
                vertex(b, m, r[0] + r[2], r[1] + r[3], c);
                vertex(b, m, r[0] + r[2], r[1], c);
            }
            finish(b);
        }
    }

    private Ui() {}
}
