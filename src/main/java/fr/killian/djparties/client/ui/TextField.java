package fr.killian.djparties.client.ui;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

/**
 * Champ de saisie sur une ligne, dessine avec la police du mod a la taille voulue (le champ de Minecraft calcule son curseur
 * avec la police par defaut, il se decale des qu'on change de police). Coordonnees virtuelles.
 * Gere : saisie, retour arriere, suppr, fleches, debut/fin, Ctrl+A (tout selectionner), Ctrl+V (coller).
 */
final class TextField {
    private static final int PAD = 18;

    private final int maxLength;
    private final String hint;
    private String value = "";
    private int cursor;
    private int offset;
    private boolean allSelected;
    boolean focused;
    private int x, y, w, h, size = 30;

    TextField(int maxLength, String hint) {
        this.maxLength = maxLength;
        this.hint = hint;
    }

    String value() {
        return value;
    }

    void setValue(String v) {
        value = v.length() > maxLength ? v.substring(0, maxLength) : v;
        cursor = value.length();
        offset = 0;
        allSelected = false;
    }

    void render(GuiGraphics g, int x, int y, int w, int h, int size) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.size = size;
        int inner = w - 2 * PAD;
        if (cursor < offset) {
            offset = cursor;
        }
        while (offset < cursor && Ui.textWidth(value.substring(offset, cursor), size) > inner) {
            offset++;
        }
        int textY = y + (h - size) / 2;
        if (value.isEmpty()) {
            Ui.text(g, hint, x + PAD, textY, size, Ui.MUTED);
        } else {
            String shown = value.substring(offset);
            while (shown.length() > 1 && Ui.textWidth(shown, size) > inner) {
                shown = shown.substring(0, shown.length() - 1);
            }
            if (allSelected && focused) {
                Ui.rect(g, x + PAD - 2, y + 8, Math.min(inner, Ui.textWidth(shown, size)) + 4, h - 16, Ui.withAlpha(Ui.ACCENT, 90));
            }
            Ui.text(g, shown, x + PAD, textY, size, Ui.TEXT);
        }
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) {
            int cx = x + PAD + Ui.textWidth(value.substring(offset, cursor), size);
            Ui.rect(g, cx, y + 10, 3, h - 20, Ui.TEXT);
        }
    }

    /** Un clic dans le champ le prend et place le curseur ; ailleurs il le perd. Renvoie vrai si le clic etait dedans. */
    boolean click(double vx, double vy) {
        boolean inside = vx >= x && vx < x + w && vy >= y && vy < y + h;
        focused = inside;
        allSelected = false;
        if (inside) {
            double target = vx - x - PAD;
            int best = offset;
            for (int i = offset; i <= value.length(); i++) {
                if (Ui.textWidth(value.substring(offset, i), size) <= target + 4) {
                    best = i;
                }
            }
            cursor = best;
        }
        return inside;
    }

    boolean keyPressed(int key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (ctrl && key == GLFW.GLFW_KEY_A) {
            allSelected = !value.isEmpty();
            cursor = value.length();
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_V) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            insert(clip == null ? "" : clip.replaceAll("[\\r\\n\\t]", " "));
            return true;
        }
        switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (allSelected) {
                    clear();
                } else if (cursor > 0) {
                    value = value.substring(0, cursor - 1) + value.substring(cursor);
                    cursor--;
                }
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (allSelected) {
                    clear();
                } else if (cursor < value.length()) {
                    value = value.substring(0, cursor) + value.substring(cursor + 1);
                }
            }
            case GLFW.GLFW_KEY_LEFT -> {
                allSelected = false;
                cursor = Math.max(0, cursor - 1);
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                allSelected = false;
                cursor = Math.min(value.length(), cursor + 1);
            }
            case GLFW.GLFW_KEY_HOME -> {
                allSelected = false;
                cursor = 0;
            }
            case GLFW.GLFW_KEY_END -> {
                allSelected = false;
                cursor = value.length();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    boolean charTyped(char c) {
        if (!SharedConstants.isAllowedChatCharacter(c)) {
            return false;
        }
        insert(String.valueOf(c));
        return true;
    }

    private void clear() {
        value = "";
        cursor = 0;
        offset = 0;
        allSelected = false;
    }

    private void insert(String text) {
        if (allSelected) {
            clear();
        }
        StringBuilder clean = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (SharedConstants.isAllowedChatCharacter(c)) {
                clean.append(c);
            }
        }
        String merged = value.substring(0, cursor) + clean + value.substring(cursor);
        if (merged.length() > maxLength) {
            merged = merged.substring(0, maxLength);
        }
        value = merged;
        cursor = Math.min(value.length(), cursor + Math.max(0, clean.length()));
    }
}
