package com.limelight.binding.input;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Packet ownership for F3. All calls are serialized on the Android UI thread. */
public final class ShortcutInput {
    public interface Sink {
        void key(int vk, boolean down, byte modifiers, byte flags);
        void mouse(int button, boolean down);
        void modesChanged();
    }

    private static final int[] BAR_MODIFIERS = {0xA2, 0xA0, 0xA4};
    private final Sink sink;
    private final Map<Integer, Set<String>> keys = new HashMap<>();
    private final Map<Integer, Set<String>> buttons = new HashMap<>();
    private final Map<Integer, Integer> modes = new HashMap<>();
    private final Map<Integer, Byte> keyFlags = new HashMap<>();
    private boolean enabled = true;
    private boolean nativePenDown;

    public ShortcutInput(Sink sink) { this.sink = sink; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int mode(int vk) { return modes.getOrDefault(vk, 0); }

    private static int mask(int vk) {
        switch (vk) {
            case 0x10: case 0xA0: case 0xA1: return 1;
            case 0x11: case 0xA2: case 0xA3: return 2;
            case 0x12: case 0xA4: case 0xA5: return 4;
            case 0x5B: case 0x5C: return 8;
            default: return 0;
        }
    }

    public byte modifiers() {
        int value = 0;
        for (Map.Entry<Integer, Set<String>> entry : keys.entrySet()) {
            if (!entry.getValue().isEmpty()) value |= mask(entry.getKey());
        }
        return (byte)value;
    }

    private void key(String owner, int vk, boolean down, byte extra, byte flags) {
        if (!enabled) return;
        Set<String> owners = keys.computeIfAbsent(vk, k -> new HashSet<>());
        boolean wasDown = !owners.isEmpty();
        if (down) owners.add(owner); else owners.remove(owner);
        if (wasDown != !owners.isEmpty()) {
            if (down) keyFlags.put(vk, flags);
            sink.key(vk, down, (byte)(modifiers() | extra), down ? flags : keyFlags.getOrDefault(vk, flags));
        }
    }

    /** Physical ownership includes device ID and exact left/right translated VK. */
    public void physical(String device, int vk, boolean down, byte modifiers, byte flags) {
        boolean owned = keys.containsKey(vk) && keys.get(vk).contains("physical:" + device);
        key("physical:" + device, vk, down, modifiers, flags);
        if (!down && owned && mask(vk) == 0) complete();
    }

    public void cycle(int vk) {
        if (!enabled) return;
        int mode = (mode(vk) + 1) % 3;
        if (mode == 0) modes.remove(vk);
        else modes.put(vk, mode);
        key("sticky", vk, mode != 0, (byte)0, (byte)0);
        sink.modesChanged();
    }

    public void tap(int vk) {
        if (!enabled) return;
        key("tap", vk, true, (byte)0, (byte)0);
        key("tap", vk, false, (byte)0, (byte)0);
        complete();
    }

    public void chord(int modifier, int vk) {
        if (!enabled) return;
        key("chord", modifier, true, (byte)0, (byte)0);
        tap(vk);
        key("chord", modifier, false, (byte)0, (byte)0);
    }

    /** Sunshine checks actual modifier transitions. The modifier byte alone is insufficient. */
    public void selectDisplay(int display) {
        if (!enabled || (display != 1 && display != 2)) return;
        final int function = display == 1 ? 0x70 : 0x71;
        if (keys.containsKey(function) && !keys.get(function).isEmpty()) return;
        key("display", 0xA2, true, (byte)0, (byte)0);
        key("display", 0xA4, true, (byte)0, (byte)0);
        key("display", 0xA0, true, (byte)0, (byte)0);
        tap(function);
        key("display", 0xA0, false, (byte)0, (byte)0);
        key("display", 0xA4, false, (byte)0, (byte)0);
        key("display", 0xA2, false, (byte)0, (byte)0);
    }

    public void altTab() {
        if (!enabled) return;
        key("switcher", 0xA4, true, (byte)0, (byte)0);
        tap(0x09);
    }
    public void endAltTab() { key("switcher", 0xA4, false, (byte)0, (byte)0); }

    /** Completion is attached to the actual remote Up, never Android ACTION_UP. */
    public void mouse(String owner, int button, boolean down, boolean completes) {
        if (!enabled) return;
        Set<String> owners = buttons.computeIfAbsent(button, k -> new HashSet<>());
        boolean wasDown = !owners.isEmpty();
        if (down) owners.add(owner); else owners.remove(owner);
        if (wasDown != !owners.isEmpty()) sink.mouse(button, down);
        if (!down && wasDown && owners.isEmpty() && completes) complete();
    }

    public void complete() {
        if (nativePenDown || modes.isEmpty()) return;
        // A second input must not release Shift halfway through a drag.
        for (Set<String> owners : buttons.values()) if (!owners.isEmpty()) return;
        boolean changed = false;
        for (int vk : BAR_MODIFIERS) {
            if (mode(vk) == 1) {
                modes.remove(vk);
                key("sticky", vk, false, (byte)0, (byte)0);
                changed = true;
            }
        }
        if (changed) sink.modesChanged();
    }

    /** Only releases synthetic owners. Never lifts a physically held key or pen button. */
    public void releaseAll() {
        for (Map.Entry<Integer, Set<String>> entry : buttons.entrySet()) {
            boolean wasDown = !entry.getValue().isEmpty();
            entry.getValue().remove("bar");
            if (enabled && wasDown && entry.getValue().isEmpty()) sink.mouse(entry.getKey(), false);
        }
        if (!modes.isEmpty()) {
            modes.clear();
            sink.modesChanged();
        }
        for (int vk : new HashSet<>(keys.keySet())) {
            for (String owner : new HashSet<>(keys.get(vk))) {
                if (!owner.startsWith("physical:")) key(owner, vk, false, (byte)0, (byte)0);
            }
        }
        if (!enabled) {
            for (Set<String> owners : keys.values()) owners.removeIf(owner -> !owner.startsWith("physical:"));
        }
    }

    /** Focus/capture boundary: Android can lose physical Up events while another window owns focus. */
    public void releaseForFocusLoss() {
        releaseAll();
        for (Map.Entry<Integer, Set<String>> entry : buttons.entrySet()) {
            if (enabled && !entry.getValue().isEmpty()) sink.mouse(entry.getKey(), false);
        }
        buttons.clear();
        for (int vk : new HashSet<>(keys.keySet())) {
            boolean down = !keys.get(vk).isEmpty();
            keys.get(vk).clear();
            if (enabled && down) sink.key(vk, false, modifiers(), keyFlags.getOrDefault(vk, (byte)0));
        }
        keys.clear(); keyFlags.clear(); nativePenDown = false;
    }
    public void nativePen(boolean down) {
        nativePenDown = down;
        if (!down) complete();
    }
}
