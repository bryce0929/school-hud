package com.example.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SchoolHud implements ClientModInitializer {
    // One on-screen element: whether it is shown and where
    static class Module {
        final String name; boolean on = true; int x = 5, y, width = 60, height = 10;
        Module(String name, int y) { this.name = name; this.y = y; }
    }

    static final List<Module> MODULES = List.of(
        new Module("FPS", 5), new Module("Ping", 17), new Module("Coords", 29),
        new Module("Keys", 41), new Module("Armor", 53), new Module("Potions", 100));
    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("schoolhud.properties");

    @Override
    public void onInitializeClient() {
        load();
        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "Open School HUD", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (open.consumeClick()) mc.setScreen(new Menu());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("schoolhud", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.screen instanceof Menu) return;
            for (Module m : MODULES) if (m.on) draw(g, mc, m);
        });
    }

    static List<String> lines(Minecraft mc, Module m) {
        var p = mc.player;
        List<String> out = new ArrayList<>();
        switch (m.name) {
            case "FPS" -> out.add("FPS: " + mc.getFps());
            case "Ping" -> {
                var info = mc.getConnection().getPlayerInfo(p.getUUID());
                out.add("Ping: " + (info == null ? 0 : info.getLatency()) + " ms");
            }
            case "Coords" -> out.add("XYZ: " + p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ());
            case "Keys" -> {
                var o = mc.options;
                String s = "";
                for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyLeft, o.keyDown, o.keyRight, o.keyJump})
                    s += k.isDown() ? "[" + k.getTranslatedKeyMessage().getString() + "] " : " - ";
                out.add(s);
            }
            case "Armor" -> {
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    ItemStack item = p.getItemBySlot(slot);
                    if (item.isDamageableItem())
                        out.add(item.getHoverName().getString() + ": " + (item.getMaxDamage() - item.getDamageValue()));
                }
            }
            case "Potions" -> {
                for (MobEffectInstance e : p.getActiveEffects())
                    out.add(e.getEffect().value().getDisplayName().getString() + " "
                        + (e.isInfiniteDuration() ? "∞" : e.getDuration() / 20 + "s"));
            }
        }
        return out;
    }

    static void draw(GuiGraphics g, Minecraft mc, Module m) {
        int y = m.y;
        m.width = 60;
        for (String line : lines(mc, m)) {
            g.drawString(mc.font, line, m.x, y, 0xFFFFFFFF, true);
            m.width = Math.max(m.width, mc.font.width(line));
            y += 10;
        }
        m.height = Math.max(10, y - m.y);
    }

    static class Menu extends Screen {
        private Module dragged;
        private int offsetX, offsetY;

        Menu() { super(Component.literal("School HUD")); }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            g.drawCenteredString(font, "Drag to move. Right-click to toggle.", width / 2, height - 20, 0xFFFFFFFF);
            for (Module m : MODULES) {
                g.fill(m.x - 2, m.y - 2, m.x + m.width + 2, m.y + m.height, m.on ? 0x8000AA55 : 0x80AA0000);
                draw(g, minecraft, m);
                if (lines(minecraft, m).isEmpty()) g.drawString(font, m.name, m.x, m.y, 0xFFAAAAAA, true);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
            for (Module m : MODULES) {
                if (e.x() >= m.x - 2 && e.x() <= m.x + m.width + 2 && e.y() >= m.y - 2 && e.y() <= m.y + m.height) {
                    if (e.button() == 1) m.on = !m.on;
                    else { dragged = m; offsetX = (int) e.x() - m.x; offsetY = (int) e.y() - m.y; }
                    return true;
                }
            }
            return super.mouseClicked(e, doubled);
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
            if (dragged == null) return false;
            dragged.x = (int) e.x() - offsetX;
            dragged.y = (int) e.y() - offsetY;
            return true;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent e) { dragged = null; return true; }

        @Override
        public void removed() { save(); }

        @Override
        public boolean isPauseScreen() { return false; }
    }

    static void save() {
        Properties props = new Properties();
        for (Module m : MODULES) props.setProperty(m.name, m.on + "," + m.x + "," + m.y);
        try (Writer w = Files.newBufferedWriter(FILE)) { props.store(w, "School HUD"); }
        catch (IOException ex) { System.err.println("Could not save HUD: " + ex); }
    }

    static void load() {
        if (!Files.exists(FILE)) return;
        Properties props = new Properties();
        try (Reader r = Files.newBufferedReader(FILE)) {
            props.load(r);
            for (Module m : MODULES) {
                String[] v = props.getProperty(m.name, m.on + "," + m.x + "," + m.y).split(",");
                m.on = Boolean.parseBoolean(v[0]);
                m.x = Integer.parseInt(v[1]);
                m.y = Integer.parseInt(v[2]);
            }
        } catch (Exception ex) { System.err.println("Could not load HUD: " + ex); }
    }
}
