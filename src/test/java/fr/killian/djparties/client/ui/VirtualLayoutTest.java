package fr.killian.djparties.client.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class VirtualLayoutTest {
    @Test void controlsRoundTripAtDifferentResolutionsAndGuiScales() {
        for(int[] size:new int[][]{{1920,1080},{1280,720},{2560,1440},{3840,2160},{3440,1440},{1024,768},{640,360},{320,180}}){
            VirtualLayout layout=new VirtualLayout();layout.update(size[0],size[1]);
            assertEquals(size[0]/2.0,layout.toScreenX(960),.001);
            assertEquals(size[1]/2.0,layout.toScreenY(540),.001);
            for(double x:new double[]{0,30,960,1890,1920})
                assertEquals(x,layout.toVirtualX(layout.toScreenX(x)),.001);
            for(double y:new double[]{0,100,540,780,1080})
                assertEquals(y,layout.toVirtualY(layout.toScreenY(y)),.001);
            assertTrue(layout.toScreenX(0)>=-.001);assertTrue(layout.toScreenY(0)>=-.001);
            assertTrue(layout.toScreenX(1920)<=size[0]+.001);assertTrue(layout.toScreenY(1080)<=size[1]+.001);
        }
    }
    @Test void minimizedViewportHasFiniteCoordinates() {
        VirtualLayout layout=new VirtualLayout();layout.update(0,0);
        assertTrue(Double.isFinite(layout.toVirtualX(0)));assertTrue(Double.isFinite(layout.toVirtualY(0)));
    }
}
