package com.winlator;

import android.hardware.input.InputManager;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.MotionEvent;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;
import java.util.HashSet;

/** Visual novel controls. All input and frame callbacks run on the activity thread. */
final class GalGamepad implements Choreographer.FrameCallback, InputManager.InputDeviceListener {
    private final XServer server;
    private final HashSet<Integer> held = new HashSet<>();
    private int device = -1;
    private float vx, vy, remainderX, remainderY;
    private long lastFrame;
    private boolean scheduled;

    GalGamepad(XServer server) { this.server = server; }

    private static XKeycode key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_X: return XKeycode.KEY_SPACE;
            case KeyEvent.KEYCODE_BUTTON_Y: return XKeycode.KEY_ESC;
            case KeyEvent.KEYCODE_BUTTON_R1: return XKeycode.KEY_CTRL_L;
            case KeyEvent.KEYCODE_BUTTON_START: return XKeycode.KEY_ENTER;
            case KeyEvent.KEYCODE_DPAD_LEFT: return XKeycode.KEY_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return XKeycode.KEY_RIGHT;
            case KeyEvent.KEYCODE_DPAD_UP: return XKeycode.KEY_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return XKeycode.KEY_DOWN;
            default: return null;
        }
    }

    private static Pointer.Button button(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return Pointer.Button.BUTTON_LEFT;
            case KeyEvent.KEYCODE_BUTTON_B: return Pointer.Button.BUTTON_RIGHT;
            case KeyEvent.KEYCODE_BUTTON_L1: return Pointer.Button.BUTTON_SCROLL_UP;
            default: return null;
        }
    }

    private void select(int id) {
        if (device != id) { reset(); device = id; }
    }

    boolean handle(KeyEvent event) {
        int code = event.getKeyCode();
        if (key(code) == null && button(code) == null) return false;
        select(event.getDeviceId());
        press(code, event.getAction() == KeyEvent.ACTION_DOWN);
        return true;
    }

    private void press(int code, boolean down) {
        if (!(down ? held.add(code) : held.remove(code))) return;
        Pointer.Button b = button(code);
        if (b != null) {
            if (down) server.injectPointerButtonPress(b);
            else server.injectPointerButtonRelease(b);
        } else if (down) server.injectKeyPress(key(code));
        else server.injectKeyRelease(key(code));
    }

    static float velocity(float axis) {
        float value = Math.min(1f, Math.max(0f, (Math.abs(axis) - 0.18f) / 0.82f));
        return Math.copySign(value * value * 1050f, axis);
    }

    boolean move(MotionEvent event) {
        if (!event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) ||
                event.getAction() != MotionEvent.ACTION_MOVE) return false;
        select(event.getDeviceId());
        vx = velocity(event.getAxisValue(MotionEvent.AXIS_X));
        vy = velocity(event.getAxisValue(MotionEvent.AXIS_Y));
        float x = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float y = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (event.getDevice() != null && event.getDevice().getMotionRange(MotionEvent.AXIS_HAT_X) != null) {
            press(KeyEvent.KEYCODE_DPAD_LEFT, x < -0.5f);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, x > 0.5f);
            press(KeyEvent.KEYCODE_DPAD_UP, y < -0.5f);
            press(KeyEvent.KEYCODE_DPAD_DOWN, y > 0.5f);
        }
        if (!scheduled && (vx != 0 || vy != 0)) {
            lastFrame = 0;
            scheduled = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
        return true;
    }

    @Override public void doFrame(long now) {
        if (vx == 0 && vy == 0) { scheduled = false; return; }
        float dt = lastFrame == 0 ? 1f / 60 : Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        remainderX += vx * dt;
        remainderY += vy * dt;
        int dx = (int) remainderX, dy = (int) remainderY;
        remainderX -= dx;
        remainderY -= dy;
        if (dx != 0 || dy != 0) server.injectPointerMoveDelta(dx, dy);
        Choreographer.getInstance().postFrameCallback(this);
    }

    void reset() {
        if (scheduled) Choreographer.getInstance().removeFrameCallback(this);
        scheduled = false;
        vx = vy = remainderX = remainderY = 0f;
        for (int code : new HashSet<>(held)) press(code, false);
        device = -1;
    }
    @Override public void onInputDeviceRemoved(int id) { if (id == device) reset(); }
    @Override public void onInputDeviceAdded(int id) {}
    @Override public void onInputDeviceChanged(int id) { if (id == device) reset(); }
}
