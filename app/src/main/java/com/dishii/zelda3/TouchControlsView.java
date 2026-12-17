package com.dishii.zelda3;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * On-screen joypad drawn over the game: a stick on the left, the four face
 * buttons on the right, L/R, Select/Start and a menu button. Everything is
 * multi-touch, and every control can be dragged somewhere else in edit mode.
 */
public class TouchControlsView extends View {

    private static final int STICK = 0, FACE = 1, BTN_L = 2, BTN_R = 3,
            BTN_SELECT = 4, BTN_START = 5, BTN_MENU = 6, CONTROL_COUNT = 7;
    private static final String[] NAMES = {"stick", "face", "l", "r", "select", "start", "menu"};
    private static final int[] BITS = {
        0, 0, TouchMath.L, TouchMath.R, TouchMath.SELECT, TouchMath.START, 0,
    };

    // Face buttons, laid out around the centre of the FACE control.
    private static final int[] FACE_BITS = {TouchMath.A, TouchMath.B, TouchMath.X, TouchMath.Y};
    private static final String[] FACE_TEXT = {"A", "B", "X", "Y"};
    private static final int[] FACE_DX = {1, 0, 0, -1}, FACE_DY = {0, 1, -1, 0};
    private static final int[] FACE_COLOR = {0xFFE06A62, 0xFFE5C04F, 0xFF6C9BE8, 0xFF6BBF7A};

    private static final int FINGER_COUNT = 10;
    // What a finger is doing.
    private static final int NONE = -1, MENU_PRESS = -2;

    private final float density;
    private final SharedPreferences prefs;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF doneBox = new RectF();

    private final float[] cx = new float[CONTROL_COUNT], cy = new float[CONTROL_COUNT];
    private final int[] fingerControl = new int[FINGER_COUNT];
    private final int[] fingerBits = new int[FINGER_COUNT];

    // Where the stick sits right now; moves under the thumb when floating.
    private float stickX, stickY, knobX, knobY;

    private boolean visible = true;
    private boolean editing;
    private float dragDx, dragDy;
    private int sentMask;
    private Runnable menuListener;

    // user options
    private float scale;      // 0.7 .. 1.4
    private int opacity;      // percent
    private boolean floating, haptics;

    public TouchControlsView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        prefs = context.getSharedPreferences("touch", 0);
        scale = prefs.getInt("size", 100) / 100f;
        opacity = prefs.getInt("opacity", 45);
        floating = prefs.getBoolean("floating", true);
        haptics = prefs.getBoolean("haptics", true);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        line.setStyle(Paint.Style.STROKE);
        java.util.Arrays.fill(fingerControl, NONE);
    }

    void setMenuListener(Runnable r) { menuListener = r; }

    // ---- options ----

    int getSizePercent() { return Math.round(scale * 100); }
    void setSizePercent(int v) {
        scale = v / 100f;
        prefs.edit().putInt("size", v).apply();
        placeControls();
    }
    int getOpacity() { return opacity; }
    void setOpacity(int v) {
        opacity = v;
        prefs.edit().putInt("opacity", v).apply();
        invalidate();
    }
    boolean isFloating() { return floating; }
    void setFloating(boolean on) {
        floating = on;
        prefs.edit().putBoolean("floating", on).apply();
    }
    boolean isHaptics() { return haptics; }
    void setHaptics(boolean on) {
        haptics = on;
        prefs.edit().putBoolean("haptics", on).apply();
    }
    void resetLayout() {
        SharedPreferences.Editor e = prefs.edit();
        for (String n : NAMES) e.remove(n + "X").remove(n + "Y");
        e.apply();
        placeControls();
    }

    /** Hidden while a controller is in use; the next touch brings them back. */
    void setControlsVisible(boolean on) {
        if (visible == on) return;
        visible = on;
        if (!on) releaseAll();
        invalidate();
    }

    boolean isEditing() { return editing; }
    void setEditing(boolean on) {
        releaseAll();
        editing = on;
        visible = true;
        // the game keeps still while buttons are being moved around
        GameState.setTouchPaused(on);
        invalidate();
    }

    void releaseAll() {
        for (int i = 0; i < FINGER_COUNT; i++) {
            fingerControl[i] = NONE;
            fingerBits[i] = 0;
        }
        restStick();
        send();
        invalidate();
    }

    // ---- layout ----

    private float u(float dp) { return dp * density * scale; }
    private float stickRadius() { return u(62); }
    private float faceRadius() { return u(29); }
    private float faceSpread() { return u(47); }
    private float halfW(int c) {
        switch (c) {
            case STICK: return stickRadius();
            case FACE: return faceSpread() + faceRadius();
            case BTN_L: case BTN_R: return u(38);
            case BTN_MENU: return u(20);
            default: return u(34);
        }
    }
    private float halfH(int c) {
        switch (c) {
            case STICK: return stickRadius();
            case FACE: return faceSpread() + faceRadius();
            case BTN_L: case BTN_R: return u(22);
            case BTN_MENU: return u(20);
            default: return u(15);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        placeControls();
    }

    private void placeControls() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float m = 22 * density;
        // The top fifth is kept clear: that's where the game draws the item
        // box, the counters and the hearts.
        for (int c = 0; c < CONTROL_COUNT; c++) {
            float hw = halfW(c), hh = halfH(c), x, y;
            switch (c) {
                case STICK:      x = m + hw;                 y = h - m - hh; break;
                case FACE:       x = w - m - hw;             y = h - m - hh; break;
                case BTN_L:      x = m + hw;                 y = h * 0.22f + hh; break;
                case BTN_R:      x = w - m - hw;             y = h * 0.22f + hh; break;
                case BTN_SELECT: x = w / 2f - hw - u(8);     y = h - m / 2 - hh; break;
                case BTN_START:  x = w / 2f + hw + u(8);     y = h - m / 2 - hh; break;
                default:         x = w / 2f + u(92) + hw;    y = h - m / 2 - halfH(BTN_START); break;
            }
            x = prefs.getFloat(NAMES[c] + "X", x / w) * w;
            y = prefs.getFloat(NAMES[c] + "Y", y / h) * h;
            cx[c] = clamp(x, hw, w - hw);
            cy[c] = clamp(y, hh, h - hh);
        }
        restStick();
        float bw = 70 * density, bh = 24 * density;
        doneBox.set(w / 2f - bw, h / 2f - bh, w / 2f + bw, h / 2f + bh);
        guardEdges();
        invalidate();
    }

    /** Keep Android's back swipe from stealing thumbs on the outer controls. */
    private void guardEdges() {
        if (Build.VERSION.SDK_INT < 29) return;
        List<Rect> rects = new ArrayList<>();
        for (int c : new int[] {STICK, FACE}) {
            rects.add(new Rect(Math.round(cx[c] - halfW(c)), Math.round(cy[c] - halfH(c)),
                    Math.round(cx[c] + halfW(c)), Math.round(cy[c] + halfH(c))));
        }
        setSystemGestureExclusionRects(rects);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        // a dialog or the notification shade swallows the finger-up events
        if (!focused) releaseAll();
    }

    private static float clamp(float v, float lo, float hi) {
        return hi < lo ? (lo + hi) / 2 : Math.max(lo, Math.min(hi, v));
    }

    private void restStick() {
        stickX = knobX = cx[STICK];
        stickY = knobY = cy[STICK];
    }

    // ---- touch ----

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (editing) return editTouch(ev);
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                releaseAll();
                if (!visible) {
                    // this touch only wakes the controls up
                    visible = true;
                    invalidate();
                    return true;
                }
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = ev.getActionIndex();
                fingerDown(ev.getPointerId(i), ev.getX(i), ev.getY(i));
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < ev.getPointerCount(); i++)
                    fingerMove(ev.getPointerId(i), ev.getX(i), ev.getY(i));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int i = ev.getActionIndex();
                fingerUp(ev.getPointerId(i), ev.getX(i), ev.getY(i));
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseAll();
                return true;
            default:
                return true;
        }
        send();
        invalidate();
        return true;
    }

    private void fingerDown(int id, float x, float y) {
        if (id >= FINGER_COUNT) return;
        if (hits(BTN_MENU, x, y)) {
            fingerControl[id] = MENU_PRESS;
            return;
        }
        for (int c = BTN_L; c <= BTN_START; c++) {
            if (hits(c, x, y)) {
                fingerControl[id] = c;
                press(id, BITS[c]);
                return;
            }
        }
        int face = faceAt(x, y, 1.45f);
        if (face != 0) {
            fingerControl[id] = FACE;
            press(id, face);
            return;
        }
        for (int c : fingerControl) if (c == STICK) return;
        float dx = x - cx[STICK], dy = y - cy[STICK];
        boolean near = Math.hypot(dx, dy) < stickRadius() * 1.35f;
        boolean stickSide = cx[STICK] < getWidth() / 2f == x < getWidth() / 2f;
        if (near || (floating && stickSide)) {
            fingerControl[id] = STICK;
            if (floating) {
                stickX = x;
                stickY = y;
            }
            moveStick(id, x, y);
        }
    }

    private void fingerMove(int id, float x, float y) {
        if (id >= FINGER_COUNT) return;
        if (fingerControl[id] == STICK) {
            moveStick(id, x, y);
        } else if (fingerControl[id] == FACE) {
            // slide from one face button to the next without lifting
            int face = faceAt(x, y, 1.1f);
            if (face != 0 && face != fingerBits[id]) press(id, face);
        }
    }

    private void fingerUp(int id, float x, float y) {
        if (id >= FINGER_COUNT) return;
        int c = fingerControl[id];
        fingerControl[id] = NONE;
        fingerBits[id] = 0;
        if (c == STICK) restStick();
        if (c == MENU_PRESS && hits(BTN_MENU, x, y) && menuListener != null) {
            releaseAll();
            menuListener.run();
        }
    }

    private void press(int id, int bits) {
        fingerBits[id] = bits;
        if (haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void moveStick(int id, float x, float y) {
        float r = stickRadius();
        float dx = x - stickX, dy = y - stickY;
        float dist = (float) Math.hypot(dx, dy);
        if (dist > r) {
            if (floating) {
                // drag the base along, so turning back reacts at once
                stickX = x - dx * r / dist;
                stickY = y - dy * r / dist;
            }
            dx *= r / dist;
            dy *= r / dist;
        }
        knobX = stickX + dx;
        knobY = stickY + dy;
        fingerBits[id] = TouchMath.direction(dx, dy, r, fingerBits[id]);
    }

    private boolean hits(int c, float x, float y) {
        float slop = 8 * density;
        return Math.abs(x - cx[c]) <= halfW(c) + slop && Math.abs(y - cy[c]) <= halfH(c) + slop;
    }

    /** The bit of the closest face button within reach, or 0. */
    private int faceAt(float x, float y, float reach) {
        double best = faceRadius() * reach;
        int bit = 0;
        for (int i = 0; i < 4; i++) {
            double d = Math.hypot(x - cx[FACE] - FACE_DX[i] * faceSpread(),
                    y - cy[FACE] - FACE_DY[i] * faceSpread());
            if (d < best) {
                best = d;
                bit = FACE_BITS[i];
            }
        }
        return bit;
    }

    private int mask() {
        int m = 0;
        for (int b : fingerBits) m |= b;
        return m;
    }

    private void send() {
        int m = mask();
        if (m != sentMask) {
            sentMask = m;
            GameState.setTouchButtons(m);
        }
    }

    // ---- moving the controls around ----

    private boolean editTouch(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                fingerControl[0] = NONE;
                // controls first: one may have been dropped on top of DONE
                for (int c = 0; c < CONTROL_COUNT; c++) {
                    if (hits(c, x, y)) {
                        fingerControl[0] = c;
                        dragDx = cx[c] - x;
                        dragDy = cy[c] - y;
                        return true;
                    }
                }
                if (doneBox.contains(x, y)) setEditing(false);
                break;
            case MotionEvent.ACTION_MOVE: {
                int c = fingerControl[0];
                if (c < 0) break;
                cx[c] = clamp(x + dragDx, halfW(c), getWidth() - halfW(c));
                cy[c] = clamp(y + dragDy, halfH(c), getHeight() - halfH(c));
                if (c == STICK) restStick();
                invalidate();
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                int c = fingerControl[0];
                fingerControl[0] = NONE;
                if (c < 0) break;
                prefs.edit().putFloat(NAMES[c] + "X", cx[c] / getWidth())
                        .putFloat(NAMES[c] + "Y", cy[c] / getHeight()).apply();
                guardEdges();
                invalidate();
                break;
            }
        }
        return true;
    }

    // ---- drawing ----

    private int alpha(int color, float strength) {
        float pct = editing ? 85 : opacity;
        int a = Math.round(255 * Math.min(1, pct / 100f * strength));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (editing) c.drawColor(0x99000000);
        if (!visible) return;
        int held = mask();

        // stick
        float r = stickRadius();
        boolean active = (held & 0xF0) != 0;
        fill.setColor(alpha(Color.BLACK, 0.55f));
        c.drawCircle(stickX, stickY, r, fill);
        line.setStrokeWidth(u(2));
        line.setColor(alpha(Color.WHITE, 0.8f));
        c.drawCircle(stickX, stickY, r, line);
        fill.setColor(alpha(Color.WHITE, active ? 1.5f : 0.75f));
        c.drawCircle(stickX + (knobX - stickX) * 0.6f, stickY + (knobY - stickY) * 0.6f, r * 0.42f, fill);

        // face buttons
        for (int i = 0; i < 4; i++) {
            float x = cx[FACE] + FACE_DX[i] * faceSpread(), y = cy[FACE] + FACE_DY[i] * faceSpread();
            boolean down = (held & FACE_BITS[i]) != 0;
            fill.setColor(down ? alpha(FACE_COLOR[i], 1.8f) : alpha(Color.BLACK, 0.75f));
            c.drawCircle(x, y, faceRadius(), fill);
            line.setColor(alpha(FACE_COLOR[i], 1.5f));
            line.setStrokeWidth(u(2.5f));
            c.drawCircle(x, y, faceRadius(), line);
            label(c, FACE_TEXT[i], x, y, u(21));
        }

        pill(c, BTN_L, "L", held, u(19));
        pill(c, BTN_R, "R", held, u(19));
        pill(c, BTN_SELECT, "SELECT", held, u(12));
        pill(c, BTN_START, "START", held, u(12));

        // menu
        pill(c, BTN_MENU, null, 0, 0);
        line.setColor(alpha(Color.WHITE, 1.9f));
        line.setStrokeWidth(u(2.5f));
        for (int i = -1; i <= 1; i++)
            c.drawLine(cx[BTN_MENU] - u(8), cy[BTN_MENU] + i * u(6),
                    cx[BTN_MENU] + u(8), cy[BTN_MENU] + i * u(6), line);

        if (editing) {
            fill.setColor(0xFF2E7D4F);
            c.drawRoundRect(doneBox, doneBox.height() / 2, doneBox.height() / 2, fill);
            text.setColor(Color.WHITE);
            text.setTextSize(18 * density);
            c.drawText("Done", doneBox.centerX(), doneBox.centerY() + 6 * density, text);
            text.setTextSize(15 * density);
            c.drawText("Drag the buttons where you want them",
                    doneBox.centerX(), doneBox.top - 16 * density, text);
        }
    }

    private void pill(Canvas c, int id, String s, int held, float size) {
        float hw = halfW(id), hh = halfH(id);
        boolean down = (held & BITS[id]) != 0;
        box.set(cx[id] - hw, cy[id] - hh, cx[id] + hw, cy[id] + hh);
        fill.setColor(down ? alpha(Color.WHITE, 1.3f) : alpha(Color.BLACK, 0.75f));
        c.drawRoundRect(box, hh, hh, fill);
        line.setStrokeWidth(u(2));
        line.setColor(alpha(Color.WHITE, 0.9f));
        c.drawRoundRect(box, hh, hh, line);
        if (s != null) label(c, s, cx[id], cy[id], size);
    }

    private void label(Canvas c, String s, float x, float y, float size) {
        text.setTextSize(size);
        text.setColor(alpha(Color.WHITE, 2f));
        c.drawText(s, x, y + size * 0.36f, text);
    }
}
