package smp.payfx;

import java.util.*;
import java.util.regex.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

public class PayFx implements ClientModInitializer {
    // Anchored at the start so another player typing this in chat can't fake it.
    static final Pattern GOT = Pattern.compile("^(?:\\[[^\\]]{1,20}\\]\\s*|[^A-Za-z0-9_<\\[]{1,6}|(?:Economy|Eco|Money|Litsl)\\s*[»:|>-]+\\s*)?You(?:'ve| have)? (?:reveived|received|recieved|got) \\$?\\s?([\\d,]+(?:\\.\\d+)?)\\s*([KMB])? from (.+?)[.!]?$", Pattern.CASE_INSENSITIVE);
    static final Pattern PAID = Pattern.compile("^(?:\\[[^\\]]{1,20}\\]\\s*|[^A-Za-z0-9_<\\[]{1,6}|(?:Economy|Eco|Money|Litsl)\\s*[»:|>-]+\\s*)?((?:\\[[^\\]]{1,20}\\]\\s*)?\\.?[A-Za-z0-9_]{1,16}) (?:has )?(?:paid|sent|gave) you \\$?\\s?([\\d,]+(?:\\.\\d+)?)\\s*([KMB])?[.!]?$", Pattern.CASE_INSENSITIVE);
    String lastLine = "";
    long lastAt;
    record Pay(double amount, String name, ItemStack head) {}
    final Deque<Pay> queue = new ArrayDeque<>();
    Pay now;
    long start;
    int stage;
    boolean calm;

    @Override
    public void onInitializeClient() {
        Shades.register();
        // Proof in chat that the mod is installed.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            if (client.player != null) client.player.sendSystemMessage(Component.literal("PayFX 2 loaded. Type !pay 5m Steve to test."));
        }));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String line = message.getString().replaceAll("\u00a7.", "").trim();
            // Some servers repeat the line above the hotbar, so skip an immediate copy.
            long at = System.currentTimeMillis();
            if (overlay && line.equals(lastLine) && at - lastAt < 1000) return;
            lastLine = line;
            lastAt = at;
            read(line);
        });
        // Test commands, never sent to the server: "!pay 1B Steve" and "!calm"
        ClientSendMessageEvents.ALLOW_CHAT.register(text -> {
            if (text.equals("!calm")) { calm = !calm; return false; }
            if (!text.startsWith("!pay ")) return true;
            String[] p = text.split(" ");
            if (p.length == 3) read("You received $" + p[1] + " from " + p[2]);
            return false;
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("payfx", "hud"), (g, delta) -> draw(g));
    }

    void read(String line) {
        Matcher m = GOT.matcher(line);
        String number, suffix, from;
        if (m.find()) {
            number = m.group(1); suffix = m.group(2); from = m.group(3);
        } else {
            m = PAID.matcher(line);
            if (!m.find()) return;
            from = m.group(1); number = m.group(2); suffix = m.group(3);
        }
        double amount;
        try { amount = Double.parseDouble(number.replace(",", "")); }
        catch (NumberFormatException e) { return; }
        String unit = suffix == null ? "" : suffix.toUpperCase(Locale.ROOT);
        amount *= unit.equals("K") ? 1e3 : unit.equals("M") ? 1e6 : unit.equals("B") ? 1e9 : 1;
        String[] words = from.trim().split(" ");
        String name = words[words.length - 1].replaceAll("[^A-Za-z0-9_.]", "");
        if (name.isEmpty()) return;
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        if (name.matches("[A-Za-z0-9_]{1,16}")) head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(name));
        queue.add(new Pay(amount, name, head));
    }

    static int tier(double a) { return a >= 1e9 ? 4 : a >= 1e6 ? 3 : a >= 1e5 ? 2 : a >= 1e3 ? 1 : 0; }

    void draw(GuiGraphicsExtractor g) {
        long time = System.currentTimeMillis();
        if (now == null) {
            now = queue.poll();
            if (now == null) return;
            start = time;
            stage = 0;
        }
        int tier = tier(now.amount);
        float t = (time - start) / 1000f;
        float length = new float[]{2, 3, 4, 5, 10}[tier];
        if (t > length) { now = null; return; }
        sounds(tier, t);

        int w = g.guiWidth(), h = g.guiHeight();
        Random r = new Random(7);
        g.pose().pushMatrix();
        if (tier == 4 && !calm && t > 1) g.pose().translate((float) Math.sin(t * 61) * 4, (float) Math.cos(t * 47) * 4);

        if (tier == 4) g.fill(-10, -10, w + 10, h + 10, t < 1 ? 0xFF000000 : 0xB0000000);
        else if (tier == 3) g.fill(0, 0, w, h, 0x80000000);
        else if (tier == 2 && t < 0.6f) g.fill(0, 0, w, h, 0x60FFC83C);

        // falling money
        int bills = new int[]{8, 60, 80, 120, 300}[tier];
        if (tier < 4 || t > 3) for (int i = 0; i < bills; i++) {
            int x = tier == 0 ? w / 2 - 90 + r.nextInt(180) : r.nextInt(w);
            float speed = 60 + r.nextInt(120);
            int y = tier == 0 ? h - 45 - (int) (Math.abs(Math.sin(t * 4 + i)) * 20)
                    : (int) ((r.nextInt(h) + t * speed) % h);
            g.fill(x, y, x + 9, y + 5, tier == 0 ? 0xFFFFC83C : 0xFF2E9E4F);
            g.fill(x + 3, y + 1, x + 6, y + 4, 0xFFC8F5C0);
        }

        // fireworks
        if (tier >= 3 && t > (tier == 4 ? 3 : 0.5f)) for (int f = 0; f < (tier == 4 ? 9 : 4); f++) {
            float age = (t + f * 0.37f) % 1.4f;
            int cx = 20 + r.nextInt(Math.max(1, w - 40)), cy = 20 + r.nextInt(Math.max(1, h / 2));
            int color = rainbow(f / 9f);
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                int x = cx + (int) (Math.cos(a) * age * 55), y = cy + (int) (Math.sin(a) * age * 55 + age * age * 15);
                g.fill(x, y, x + 3, y + 3, color);
            }
        }

        if (tier == 0) {
            head(g, w / 2f, h - 80, 1.5f);
            label(g, now.name + "  +" + money(now.amount), w / 2f, h - 65, 1, 0xFF7CFF7C);
        } else {
            // head slams in; for 1B it waits out the blackout
            float in = Math.clamp((t - (tier == 4 ? 1 : 0)) * 3, 0f, 1f);
            float size = new float[]{0, 2.5f, 4, 5, 7}[tier] * in * (tier == 4 ? 1 + (1 - in) * 3 : 1);
            float hy = tier == 1 ? h * 0.25f : h * 0.42f;
            if (tier == 4 && t > 1.3f) cracks(g, w / 2, (int) hy);
            if (in > 0) {
                head(g, w / 2f, hy, size);
                if (tier >= 3) {
                    float drop = Math.clamp((t - (tier == 4 ? 2 : 0.8f)) * 1.5f, 0f, 1f);
                    glasses(g, w / 2, (int) (-40 + (hy + 40) * drop), (int) (size * 6));
                }
                float below = hy + size * 9 + 4;
                int nameColor = tier == 4 ? rainbow(t) : 0xFFFFFFFF;
                label(g, now.name, w / 2f, below, tier == 4 ? 3 : 2, nameColor);
                double shown = tier >= 2 ? now.amount * Math.clamp((t - (tier == 4 ? 2 : 0)) / (tier == 4 ? 3f : 1.5f), 0f, 1f) : now.amount;
                label(g, "+" + money(shown), w / 2f, below + (tier == 4 ? 30 : 22), tier == 4 ? 3 : 2, 0xFFFFD447);
            }
        }
        g.pose().popMatrix();
    }

    void sounds(int tier, float t) {
        var s = Minecraft.getInstance().getSoundManager();
        if (stage == 0) {
            stage = 1;
            if (tier == 4) s.play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_SONIC_BOOM, 0.6f));
            else if (tier >= 2) s.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1f));
            else s.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f));
        } else if (stage == 1 && tier >= 3 && t > 1) {
            stage = 2;
            s.play(SimpleSoundInstance.forUI(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f));
        } else if (stage == 2 && tier == 4 && t > 3) {
            stage = 3;
            s.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f));
        }
    }

    void head(GuiGraphicsExtractor g, float x, float y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.item(now.head, -8, -8);
        g.pose().popMatrix();
    }

    static void glasses(GuiGraphicsExtractor g, int x, int y, int s) {
        if (s < 4) return;
        g.fill(x - s, y - s / 4, x + s, y - s / 4 + 3, 0xFF000000);
        g.fill(x - s * 9 / 10, y - s / 4, x - s / 8, y + s / 4, 0xF0101018);
        g.fill(x + s / 8, y - s / 4, x + s * 9 / 10, y + s / 4, 0xF0101018);
        g.fill(x - s * 7 / 10, y - s / 8, x - s / 2, y, 0x90FFFFFF);
        g.fill(x + s * 3 / 10, y - s / 8, x + s / 2, y, 0x90FFFFFF);
    }

    static void cracks(GuiGraphicsExtractor g, int x, int y) {
        Random r = new Random(3);
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI / 7, px = x, py = y;
            for (int step = 0; step < 70; step++) {
                if (step % 9 == 0) a += r.nextDouble() - 0.5;
                px += Math.cos(a) * 3;
                py += Math.sin(a) * 3;
                g.fill((int) px, (int) py, (int) px + 2, (int) py + 2, 0xC0FFFFFF);
            }
        }
    }

    static void label(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color) {
        var font = Minecraft.getInstance().font;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, text, -font.width(text) / 2, 0, color, true);
        g.pose().popMatrix();
    }

    static String money(double a) { return "$" + String.format(Locale.US, "%,d", Math.round(a)); }

    static int rainbow(float h) {
        return 0xFF000000 | java.awt.Color.HSBtoRGB(h % 1, 0.8f, 1f);
    }
}
