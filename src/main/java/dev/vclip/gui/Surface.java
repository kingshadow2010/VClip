package dev.vclip.gui;

/** Keep common display sizes on a quarter-step type scale, independent of GUI scale. */
final class Surface {
    static float projection(int pixels,int units,int guiScale){
        return pixels/((float)units*guiScale);
    }
    static double scale(int w,int h){
        double fit=Math.min(w/960.,h/600.);
        double preferred=Math.rint(Math.min(w/1344.,h/780.)*4)/4;
        return Math.min(fit,Math.max(1,preferred));
    }
}
