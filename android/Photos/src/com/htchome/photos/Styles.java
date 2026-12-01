package com.htchome.photos;

/**
 * The Photos widget's animation styles: how the top photo is moved aside going forward and
 * comes back going back. Each style has its own top flipper in widget_frame.xml, animated by
 * res/anim/<key>_exit.xml and <key>_enter.xml; the rest of the pile moves the same way
 * in every style (res/anim/pile_*.xml). The ids must match the top flippers in
 * widget_frame.xml, and FORWARD_MS / BACK_MS are the longest of the top print's and the
 * pile's animations in each direction.
 */
final class Styles {
    private Styles() {}

    static final String[] KEYS = {"sweep", "flick", "drag", "glide"};
    static final String[] NAMES = {"Sweep", "Flick", "Drag", "Glide"};
    static final String[] TAGLINES = {
            "Swept off to the left in one smooth stroke.",
            "Flicked at the corner, it spins off and skids away.",
            "Pulled by its top corner, it swings round as it goes.",
            "The HTC Home original, sideways: a short glide that fades."};
    static final int DEFAULT = 0;

    static final int[] FLIPPER = {R.id.top_sweep, R.id.top_flick, R.id.top_drag, R.id.top_glide};
    static final int[][] CARD = {{R.id.top_sweep_a, R.id.top_sweep_b}, {R.id.top_flick_a, R.id.top_flick_b}, {R.id.top_drag_a, R.id.top_drag_b}, {R.id.top_glide_a, R.id.top_glide_b}};
    static final int[][] IMG = {{R.id.top_sweep_a_img, R.id.top_sweep_b_img}, {R.id.top_flick_a_img, R.id.top_flick_b_img}, {R.id.top_drag_a_img, R.id.top_drag_b_img}, {R.id.top_glide_a_img, R.id.top_glide_b_img}};

    /** How long the whole pile moves (ms), forward and back, so a tap waits for it. */
    static final int[] FORWARD_MS = {470, 470, 470, 470};
    static final int[] BACK_MS = {400, 380, 420, 350};

    static int index(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return DEFAULT;
    }
}
