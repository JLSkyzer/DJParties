package fr.killian.djparties.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/** Passage entre la fenetre et la grille virtuelle 1920 x 1080 (ajustee sans deformation, centree). */
public final class VirtualLayout {
    private float scale = 1;
    private float offsetX;
    private float offsetY;

    public void update(int screenW, int screenH) {
        // A minimized window can briefly report zero; keep inverse mouse mapping finite.
        screenW=Math.max(1,screenW);screenH=Math.max(1,screenH);
        scale = Math.min(screenW / (float) Ui.W, screenH / (float) Ui.H);
        offsetX = (screenW - Ui.W * scale) / 2f;
        offsetY = (screenH - Ui.H * scale) / 2f;
    }

    public void push(GuiGraphics g) {
        g.pose().pushPose();
        g.pose().translate(offsetX, offsetY, 0);
        g.pose().scale(scale, scale, 1);
    }

    public void pop(GuiGraphics g) {
        g.pose().popPose();
    }

    public double toScreenX(double x) { return offsetX+x*scale; }
    public double toScreenY(double y) { return offsetY+y*scale; }

    public double toVirtualX(double screenX) {
        return (screenX - offsetX) / scale;
    }

    public double toVirtualY(double screenY) {
        return (screenY - offsetY) / scale;
    }
}
