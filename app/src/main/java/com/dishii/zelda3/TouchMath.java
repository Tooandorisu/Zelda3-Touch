package com.dishii.zelda3;

/** Joypad bits and stick maths for the touch controls. No Android classes in
 *  here, so it can be tested on any JVM. */
final class TouchMath {
    private TouchMath() {}

    // Bit order of the joypad word ZeldaRunFrame takes.
    static final int B = 1, Y = 1 << 1, SELECT = 1 << 2, START = 1 << 3;
    static final int UP = 1 << 4, DOWN = 1 << 5, LEFT = 1 << 6, RIGHT = 1 << 7;
    static final int A = 1 << 8, X = 1 << 9, L = 1 << 10, R = 1 << 11;

    private static final int[] SECTOR = {
        RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT, LEFT, LEFT | UP, UP, UP | RIGHT,
    };

    /**
     * Eight-way direction for a thumb offset (y grows downwards).
     * @param radius stick radius; offsets inside a quarter of it are neutral
     * @param prev direction reported last time. It keeps hold of its sector a
     *             few degrees past the border, so a thumb resting between two
     *             directions doesn't flicker.
     */
    static int direction(float dx, float dy, float radius, int prev) {
        float dist = (float) Math.hypot(dx, dy);
        if (dist < radius * (prev != 0 ? 0.20f : 0.25f)) return 0;
        double deg = Math.toDegrees(Math.atan2(dy, dx));
        for (int i = 0; i < 8; i++) {
            if (SECTOR[i] == prev) {
                double off = Math.abs(((deg - i * 45) % 360 + 540) % 360 - 180);
                if (off <= 22.5 + 6) return prev;
            }
        }
        return SECTOR[(int) Math.round(deg / 45) & 7];
    }
}
