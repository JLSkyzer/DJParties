package fr.killian.djparties.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/** Passage entre la fenetre et la grille virtuelle 1920 x 1080 (ajustee sans deformation, centree). */
public final class VirtualLayout {
    private float scale = 1;
    private float offsetX;
    private float offsetY;

    public void update(int screenW, int screenH) {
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

    public double toVirtualX(double screenX) {
        return (screenX - offsetX) / scale;
    }

    public double toVirtualY(double screenY) {
        return (screenY - offsetY) / scale;
    }
}
