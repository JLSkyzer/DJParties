package fr.killian.djparties.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/** Native console surfaces. All dimensions are logical; rendering and hit geometry share the same canvas. */
final class ConsoleSkin {
    static final int BASE=0xFF0C1118, SURFACE=0xFF141E29, INSET=0xFF080D14;
    static final int EDGE=0xFF334354, MUTED=0xFFA8B7C7, INK=0xFFF0F5FA;
    static final int NEUTRAL=0xFF273748;
    static void backplate(GuiGraphics g,int x,int y,int w,int h,int accent){
        Ui.rrect(g,x,y,w,h,12,EDGE);
        Ui.rrect(g,x+1,y+1,w-2,h-2,11,SURFACE);
        Ui.vgrad(g,x+8,y+5,w-16,38,0xFF202D3B,SURFACE);
        Ui.rect(g,x+16,y+2,w-32,3,accent);
    }
    static void well(GuiGraphics g,int x,int y,int w,int h){
        Ui.rrect(g,x,y,w,h,8,EDGE);
        Ui.rrect(g,x+1,y+1,w-2,h-2,7,INSET);
    }
    static void key(GuiGraphics g,int x,int y,int w,int h,int base,boolean enabled,boolean active,boolean hover){
        int tint=enabled?(active?Ui.mix(base,0xFFFFFFFF,.16f):hover?Ui.mix(base,0xFFFFFFFF,.12f):base):Ui.mix(base,BASE,.73f);
        int edge=enabled?(active?Ui.mix(base,0xFFFFFFFF,.5f):Ui.mix(base,0xFF56677A,.4f)):0xFF26313C;
        Ui.rrect(g,x,y,w,h,7,edge);
        Ui.rrect(g,x+1,y+1,w-2,h-2,6,Ui.mix(tint,BASE,.18f));
        if(w>12&&h>8)Ui.vgrad(g,x+5,y+3,w-10,h-6,Ui.mix(tint,0xFFFFFFFF,.065f),Ui.mix(tint,BASE,.18f));
        if(active)Ui.rect(g,x+5,y+h-4,w-10,2,Ui.mix(base,0xFFFFFFFF,.65f));
    }
    static int foreground(int color){
        int r=(color>>>16)&255, g=(color>>>8)&255,b=color&255;
        return (.2126*r+.7152*g+.0722*b)>145?0xFF081019:INK;
    }
    static void section(GuiGraphics g,String title,int x,int y,int end,int accent){
        Ui.rect(g,x,y+7,4,20,accent);
        Ui.text(g,title,x+14,y,28,INK);
        int at=x+Ui.textWidth(title,28)+30;
        if(end>at)Ui.rect(g,at,y+17,end-at,1,EDGE);
    }
    private ConsoleSkin(){}
}
