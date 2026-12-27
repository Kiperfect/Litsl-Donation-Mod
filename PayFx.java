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
            if (client.player != null) client.player.sendSystemMessage(Component.literal("PayFX 3 loaded. Type !pay 5m Steve to test."));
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

    record Show(double min, String title, int color, float length, float headSize) {}
    static final Show[] SHOWS = {
        new Show(0, "", 0xFF7CFF7C, 2, 1.5f), new Show(1e3, "", 0xFFFFD447, 3, 2.5f),
        new Show(1e5, "GOLD RAIN", 0xFFFFC83C, 4, 4), new Show(2e5, "DIAMOND FOUNTAIN", 0xFF55FFFF, 4.5f, 4.3f),
        new Show(3e5, "EMERALD TORNADO", 0xFF40FF70, 5, 4.6f), new Show(4e5, "IN ORBIT", 0xFFB070FF, 5, 4.9f),
        new Show(5e5, "HALF A MILLI", 0xFFFF70C0, 5.5f, 5.2f), new Show(9e5, "ON FIRE", 0xFFFF7020, 6, 5.5f),
        new Show(1e6, "MILLIONAIRE", 0xFFFFD447, 6.5f, 6), new Show(2e6, "DOUBLE TROUBLE", 0xFF60A0FF, 7, 6.2f),
        new Show(3e7, "SHADES STORM", 0xFFE0E0FF, 7.5f, 6.5f), new Show(9e7, "THUNDER MONEY", 0xFFFFFF60, 8, 6.8f),
        new Show(1e8, "SPOTLIGHT", 0xFFFFFFFF, 8.5f, 7), new Show(2e8, "SHOCKWAVE", 0xFF40E0FF, 9, 7.4f),
        new Show(1e9, "BILLIONAIRE", 0xFFFF3030, 10, 8), new Show(2e9, "HEAD ARMY", 0xFFFF40FF, 11, 8.5f),
        new Show(1e10, "GOD OF MONEY", 0xFFFFD447, 14, 10)};

    static int tier(double a) {
        int i = SHOWS.length - 1;
        while (i > 0 && a < SHOWS[i].min()) i--;
        return i;
    }

    void draw(GuiGraphicsExtractor g) {
        long time = System.currentTimeMillis();
        if (now == null) {
            now = queue.poll();
            if (now == null) return;
            start = time;
            stage = 0;
        }
        int n = tier(now.amount);
        Show show = SHOWS[n];
        float t = (time - start) / 1000f;
        if (t > show.length()) { now = null; return; }
        sounds(n, t);

        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = (int) (h * 0.45f);
        Random r = new Random(7);
        g.pose().pushMatrix();
        if (n >= 14 && !calm && t > 1) g.pose().translate((float) Math.sin(t * 61) * (n - 12), (float) Math.cos(t * 47) * (n - 12));

        if (n >= 14) g.fill(-10, -10, w + 10, h + 10, t < 1 ? 0xFF000000 : 0xC0000000);
        else if (n >= 8) g.fill(0, 0, w, h, 0x80000000);
        if (n == 16 && t > 1) g.fill(0, 0, w, h, rainbow(t / 6) & 0x40FFFFFF);

        switch (n) {
            case 0, 1 -> rain(g, Items.GOLD_NUGGET, n == 0 ? 8 : 40, t, w, h, 1);
            case 2 -> rain(g, Items.GOLD_INGOT, 60, t, w, h, 1.3f);
            case 3 -> {
                for (int i = 0; i < 60; i++) {
                    float age = (t + i * 0.05f) % 2;
                    icon(g, Items.DIAMOND, cx + (r.nextFloat() - 0.5f) * w * age / 2, h - age * h * 1.1f + age * age * h * 0.5f, 1.4f);
                }
            }
            case 4 -> {
                for (int i = 0; i < 80; i++) {
                    float up = (t * 0.5f + i / 80f) % 1, turn = t * 5 + i * 0.5f;
                    icon(g, Items.EMERALD, cx + (float) Math.cos(turn) * (20 + up * w * 0.4f), h - up * h + (float) Math.sin(turn) * 10, 1.3f);
                }
            }
            case 5 -> {
                for (int i = 0; i < 36; i++) {
                    double turn = t * 2 + i * Math.PI / 12;
                    float ring = 70 + (i / 12) * 30;
                    icon(g, Items.AMETHYST_SHARD, cx + (float) Math.cos(turn) * ring * 1.5f, cy + (float) Math.sin(turn) * ring * 0.7f, 1.5f);
                }
            }
            case 6 -> {
                for (int i = 0; i < 90; i++) {
                    float age = (t + i * 0.03f) % 1.5f, x = age * w * (0.3f + r.nextFloat() * 0.3f);
                    icon(g, Items.EMERALD_BLOCK, i % 2 == 0 ? x : w - x, h - age * h * (0.5f + r.nextFloat()) + age * age * h * 0.4f, 1.2f);
                }
            }
            case 7 -> {
                for (int i = 0; i < 200; i++) {
                    float up = (t * (0.4f + r.nextFloat()) + r.nextFloat()) % 1;
                    int x = r.nextInt(w), y = (int) (h - up * h * 0.7f), size = (int) (10 * (1 - up)) + 2;
                    g.fill(x, y, x + size, y + size, up < 0.3f ? 0xFFFFE040 : up < 0.6f ? 0xFFFF7020 : 0xA0C02010);
                }
            }
            case 8 -> { rain(g, Items.GOLD_BLOCK, 60, t, w, h, 1.5f); fireworks(g, 5, t, w, h); }
            case 9 -> { rain(g, Items.DIAMOND_BLOCK, 70, t, w, h, 1.5f); fireworks(g, 7, t, w, h); }
            case 10 -> {
                for (int i = 0; i < 45; i++) glasses(g, r.nextInt(w), (int) ((r.nextInt(h) + t * (80 + r.nextInt(140))) % (h + 40)) - 20, 8 + r.nextInt(30));
            }
            case 11 -> {
                rain(g, Items.GOLD_INGOT, 100, t, w, h, 1.5f);
                Random bolt = new Random((long) (t * 4));
                for (int i = 0; i < 4; i++) {
                    int x = bolt.nextInt(w);
                    for (int y = 0; y < h; y += 6) {
                        x += bolt.nextInt(17) - 8;
                        g.fill(x, y, x + 4, y + 7, 0xFFFFFF90);
                    }
                }
            }
            case 12 -> {
                for (int i = 0; i < 6; i++) {
                    g.pose().pushMatrix();
                    g.pose().translate(w * i / 5f, h + 10);
                    g.pose().rotate((float) Math.sin(t * 1.5f + i) * 0.7f);
                    g.fill(-14, -h * 2, 14, 0, rainbow(i / 6f) & 0x60FFFFFF);
                    g.pose().popMatrix();
                }
                rain(g, Items.NETHER_STAR, 70, t, w, h, 1.5f);
            }
            case 13 -> {
                for (int ring = 0; ring < 6; ring++) {
                    float size = ((t * 0.8f + ring / 6f) % 1) * w * 0.7f;
                    for (int i = 0; i < 90; i++) {
                        int x = cx + (int) (Math.cos(i * Math.PI / 45) * size), y = cy + (int) (Math.sin(i * Math.PI / 45) * size);
                        g.fill(x, y, x + 5, y + 5, 0xD040E0FF);
                    }
                }
                fireworks(g, 8, t, w, h);
            }
            default -> {
                if (t > 3) {
                    rain(g, Items.GOLD_BLOCK, n == 16 ? 200 : 100, t, w, h, 1.8f);
                    fireworks(g, n == 16 ? 16 : 9, t, w, h);
                }
                if (n >= 15) for (int i = 0; i < 30; i++) {
                    float y = h - 20 - Math.abs((float) Math.sin(t * 3 + i)) * h * 0.4f;
                    head(g, (i % 15 + 0.5f) * w / 15f, i < 15 ? y : h - y, 2);
                }
                if (n == 16) for (int i = 0; i < 30; i++) glasses(g, r.nextInt(w), (int) ((r.nextInt(h) + t * 120) % h), 20 + r.nextInt(30));
            }
        }

        if (n == 0) {
            head(g, cx, h - 80, 1.5f);
            label(g, now.name + "  +" + money(now.amount), cx, h - 65, 1, show.color());
        } else {
            float wait = n >= 14 ? 1 : 0;
            float in = Math.clamp((t - wait) * 3, 0f, 1f);
            float size = Math.min(show.headSize(), h / 40f) * in * (n >= 14 ? 1 + (1 - in) * 3 : 1);
            float hy = n == 1 ? h * 0.25f : cy;
            if (n >= 14 && t > 1.3f) cracks(g, cx, cy);
            if (in > 0) {
                head(g, cx, hy, size);
                if (n >= 8) {
                    float drop = Math.clamp((t - wait - 0.8f) * 1.5f, 0f, 1f);
                    glasses(g, cx, (int) (-40 + (hy + 40) * drop), (int) (size * 6));
                }
                if (n == 9) {
                    head(g, w * 0.18f, hy, size * 0.6f);
                    head(g, w * 0.82f, hy, size * 0.6f);
                }
                float big = n >= 14 ? 3 : 2;
                float below = hy + size * 9 + 4;
                if (n >= 2) label(g, show.title(), cx, Math.max(6, hy - size * 9 - big * 12), big + 0.5f, n == 16 ? rainbow(t / 3) : show.color());
                label(g, now.name, cx, below, big, n >= 14 ? rainbow(t / 3) : 0xFFFFFFFF);
                double shown = n >= 2 ? now.amount * Math.clamp((t - wait) / (n >= 14 ? 4f : 1.5f), 0f, 1f) : now.amount;
                label(g, "+" + money(shown), cx, below + big * 11, big, show.color());
            }
        }
        g.pose().popMatrix();
    }

    static void icon(GuiGraphicsExtractor g, net.minecraft.world.item.Item item, float x, float y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.item(new ItemStack(item), -8, -8);
        g.pose().popMatrix();
    }

    static void rain(GuiGraphicsExtractor g, net.minecraft.world.item.Item item, int count, float t, int w, int h, float scale) {
        Random r = new Random(11);
        for (int i = 0; i < count; i++) icon(g, item, r.nextInt(w), (r.nextInt(h) + t * (60 + r.nextInt(120))) % h, scale);
    }

    static void fireworks(GuiGraphicsExtractor g, int count, float t, int w, int h) {
        Random r = new Random(5);
        for (int f = 0; f < count; f++) {
            float age = (t + f * 0.37f) % 1.4f;
            int cx = 20 + r.nextInt(Math.max(1, w - 40)), cy = 20 + r.nextInt(Math.max(1, h / 2));
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                int x = cx + (int) (Math.cos(a) * age * 55), y = cy + (int) (Math.sin(a) * age * 55 + age * age * 15);
                g.fill(x, y, x + 3, y + 3, rainbow(f / 9f));
            }
        }
    }

    void sounds(int n, float t) {
        var s = Minecraft.getInstance().getSoundManager();
        float pitch = 1.4f - n * 0.05f;
        if (stage == 0) {
            stage = 1;
            if (n >= 14) s.play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_SONIC_BOOM, 0.6f));
            else if (n >= 2) s.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, pitch));
            else s.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f));
        } else if (stage == 1 && n >= 8 && t > 1) {
            stage = 2;
            s.play(SimpleSoundInstance.forUI(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f));
        } else if (stage == 2 && n >= 14 && t > 3) {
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
