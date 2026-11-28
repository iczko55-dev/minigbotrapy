package pl.automining;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

public class BotScreen extends Screen {
    private record Entry(Block block, String key, String name, String search) {}

    private static List<Entry> ALL;

    private static final int TAB_MINING = 0, TAB_BOX = 1, TAB_PAY = 2, TAB_SETTINGS = 3;

    private int tab = TAB_MINING;
    private String query = "";
    private int scroll = 0;
    private List<Entry> filtered = new ArrayList<>();
    private final List<Button> rowButtons = new ArrayList<>();
    private int px, py, pw, ph, rowTop, rowsVisible;

    private long payConfirmUntil, testConfirmUntil;
    private String feedback = "";
    private boolean feedbackError;

    public BotScreen() {
        super(Component.literal("Auto Mining Bot"));
    }

    private static void ensureAll() {
        if (ALL != null) return;
        List<Entry> list = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b == Blocks.AIR) continue;
            String key = BotController.keyOf(b);
            if (key.endsWith("_air")) continue;
            String name = b.getName().getString();
            list.add(new Entry(b, key, name, (name + " " + key).toLowerCase()));
        }
        list.sort(Comparator.comparing(e -> e.name().toLowerCase()));
        ALL = list;
    }

    private static boolean isOre(String key) {
        return key.endsWith("_ore") || key.equals("minecraft:ancient_debris");
    }

    private void applyFilter() {
        ensureAll();
        String q = query.trim().toLowerCase();
        List<Entry> out = new ArrayList<>();
        for (Entry e : ALL) {
            if (q.isEmpty() || e.search().contains(q)) out.add(e);
        }
        filtered = out;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, filtered.size() - Math.max(1, rowsVisible))));
    }

    private Button addBtn(Component label, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, w, h).build());
    }

    private EditBox addBox(int x, int y, int w, String value, int max, Consumer<String> onChange) {
        EditBox e = new EditBox(this.font, x, y, w, 18, Component.empty());
        e.setMaxLength(max);
        e.setValue(value);
        e.setResponder(onChange);
        addRenderableWidget(e);
        return e;
    }

    @Override
    protected void init() {
        pw = Math.min(this.width - 16, 460);
        ph = this.height - 16;
        px = (this.width - pw) / 2;
        py = 8;
        rowButtons.clear();

        // zakładki
        String[] names = {"KOPANIE", "BOX", "AUTOPAY", "USTAWIENIA"};
        int tw = pw / 4;
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Component label = Component.literal(names[i]);
            if (i == tab) label = Component.literal("\u00bb " + names[i]).withStyle(ChatFormatting.GREEN);
            addBtn(label, px + i * tw + 1, py + 2, tw - 2, 20, () -> { tab = idx; rebuildWidgets(); });
        }

        // START / STOP bota (poza zakładką AutoPay)
        if (tab != TAB_PAY) {
            int bw = (pw - 18) / 2;
            addBtn(Component.literal("START BOT").withStyle(ChatFormatting.GREEN), px + 6, py + ph - 24, bw, 20,
                    () -> { BotController.start(Minecraft.getInstance()); });
            addBtn(Component.literal("STOP BOT").withStyle(ChatFormatting.RED), px + 12 + bw, py + ph - 24, bw, 20,
                    () -> BotController.stop("przycisk STOP"));
        }

        switch (tab) {
            case TAB_MINING -> initMining();
            case TAB_BOX -> initBox();
            case TAB_PAY -> initPay();
            default -> initSettings();
        }
    }

    // ---------------- KOPANIE ----------------
    private void initMining() {
        ensureAll();
        int y = py + 28;
        EditBox sb = addBox(px + 6, y, pw - 12, query, 40, s -> {
            query = s;
            scroll = 0;
            applyFilter();
            updateRows();
        });
        sb.setHint(Component.literal("Szukaj bloku / rudy..."));
        y += 22;
        int bw = (pw - 12 - 8) / 3;
        addBtn(Component.literal("Wszystkie rudy"), px + 6, y, bw, 18, () -> {
            for (Entry e : ALL) if (isOre(e.key())) Config.I.blocks.add(e.key());
            selectionChanged();
        });
        addBtn(Component.literal("Zaznacz widoczne"), px + 10 + bw, y, bw, 18, () -> {
            for (Entry e : filtered) Config.I.blocks.add(e.key());
            selectionChanged();
        });
        addBtn(Component.literal("Wyczy\u015b\u0107 wszystko"), px + 14 + 2 * bw, y, bw, 18, () -> {
            Config.I.blocks.clear();
            selectionChanged();
        });
        rowTop = y + 24;
        rowsVisible = Math.max(1, (py + ph - 52 - rowTop) / 20);
        for (int i = 0; i < rowsVisible; i++) {
            final int idx = i;
            rowButtons.add(addBtn(Component.empty(), px + 28, rowTop + i * 20, pw - 36, 18, () -> toggleRow(idx)));
        }
        applyFilter();
        updateRows();
    }

    private void selectionChanged() {
        Config.I.save();
        BotController.refreshSelection();
        updateRows();
    }

    private void toggleRow(int i) {
        int idx = scroll + i;
        if (idx < 0 || idx >= filtered.size()) return;
        String key = filtered.get(idx).key();
        if (!Config.I.blocks.remove(key)) Config.I.blocks.add(key);
        selectionChanged();
    }

    private void updateRows() {
        for (int i = 0; i < rowButtons.size(); i++) {
            Button b = rowButtons.get(i);
            int idx = scroll + i;
            if (idx < filtered.size()) {
                Entry e = filtered.get(idx);
                boolean sel = Config.I.blocks.contains(e.key());
                b.setMessage(Component.literal((sel ? "[X] " : "[  ] ") + e.name())
                        .withStyle(sel ? ChatFormatting.GREEN : ChatFormatting.WHITE));
                b.visible = true;
            } else {
                b.visible = false;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == TAB_MINING) {
            int max = Math.max(0, filtered.size() - rowsVisible);
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY) * 3));
            updateRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------------- BOX ----------------
    private void initBox() {
        int y = py + 34;
        addBtn(Component.literal("Ustaw pos1 (moja pozycja)"), px + 6, y, pw - 12, 20, () -> ModClient.setPos(1));
        y += 26;
        addBtn(Component.literal("Ustaw pos2 (moja pozycja)"), px + 6, y, pw - 12, 20, () -> ModClient.setPos(2));
        y += 26;
        addBtn(Component.literal("Wyczy\u015b\u0107 box"), px + 6, y, pw - 12, 20, () -> {
            Config.I.pos1 = null;
            Config.I.pos2 = null;
            Config.I.save();
        });
    }

    // ---------------- AUTOPAY ----------------
    private void initPay() {
        Config c = Config.I;
        int y = py + 44;
        addBox(px + 6, y, pw - 12, c.payNick, 32, s -> { c.payNick = s; c.save(); payConfirmUntil = 0; });
        y += 32;
        addBox(px + 6, y, pw - 12, c.payAmount, 20, s -> { c.payAmount = s; c.save(); payConfirmUntil = 0; });
        y += 32;
        addBox(px + 6, y, pw - 12, c.payCommand, 32, s -> { c.payCommand = s; c.save(); payConfirmUntil = 0; });
        y += 32;
        addBox(px + 6, y, pw - 12, String.valueOf(c.payIntervalSec), 6, s -> {
            try {
                int v = Integer.parseInt(s.trim());
                c.payIntervalSec = Math.max(5, Math.min(86400, v));
                c.save();
            } catch (NumberFormatException ignored) { }
            payConfirmUntil = 0;
        });
        y += 28;
        int bw = (pw - 12 - 8) / 3;
        addBtn(Component.literal("START").withStyle(ChatFormatting.GREEN), px + 6, y, bw, 20, this::payStart);
        addBtn(Component.literal("STOP").withStyle(ChatFormatting.RED), px + 10 + bw, y, bw, 20, () -> {
            AutoPay.stop();
            payConfirmUntil = 0;
            setFeedback("AutoPay zatrzymany.", false);
        });
        addBtn(Component.literal("TEST (1x)"), px + 14 + 2 * bw, y, bw, 20, this::payTest);
    }

    private void payStart() {
        long now = System.currentTimeMillis();
        if (now < payConfirmUntil) {
            payConfirmUntil = 0;
            String err = AutoPay.start();
            if (err != null) setFeedback(err, true);
            else setFeedback("AutoPay uruchomiony.", false);
            return;
        }
        String err = AutoPay.validate();
        if (err != null) { setFeedback(err, true); return; }
        payConfirmUntil = now + 6000;
        setFeedback("", false);
    }

    private void payTest() {
        long now = System.currentTimeMillis();
        if (now < testConfirmUntil) {
            testConfirmUntil = 0;
            String err = AutoPay.test(Minecraft.getInstance());
            if (err != null) setFeedback(err, true);
            else setFeedback("Wys\u0142ano test: /" + AutoPay.commandText(), false);
            return;
        }
        String err = AutoPay.validate();
        if (err != null) { setFeedback(err, true); return; }
        testConfirmUntil = now + 6000;
        setFeedback("", false);
    }

    private void setFeedback(String s, boolean err) {
        feedback = s;
        feedbackError = err;
    }

    // ---------------- USTAWIENIA ----------------
    private void initSettings() {
        Config c = Config.I;
        int y = py + 34;
        addBtn(Component.literal("Kopanie przeszk\u00f3d (tunelowanie): " + (c.digObstacles ? "TAK" : "NIE")),
                px + 6, y, pw - 12, 20, () -> { c.digObstacles = !c.digObstacles; c.save(); rebuildWidgets(); });
        y += 40;
        addBtn(Component.literal("-"), px + 6, y, 24, 20, () -> { c.scanRadius = Math.max(4, c.scanRadius - 4); c.save(); });
        addBtn(Component.literal("+"), px + pw - 30, y, 24, 20, () -> { c.scanRadius = Math.min(32, c.scanRadius + 4); c.save(); });
        y += 40;
        addBtn(Component.literal("-"), px + 6, y, 24, 20, () -> { c.stopHealth = Math.max(0, c.stopHealth - 1); c.save(); });
        addBtn(Component.literal("+"), px + pw - 30, y, 24, 20, () -> { c.stopHealth = Math.min(19, c.stopHealth + 1); c.save(); });
    }

    // ---------------- RENDER ----------------
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // pusto – własne tło rysujemy w render()
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xFF0E1013);
        g.fill(px, py, px + pw, py + ph, 0xFF181B21);
        g.fill(px, py + 24, px + pw, py + 25, 0xFF2A2F38);

        super.render(g, mouseX, mouseY, partialTick);

        Config c = Config.I;
        int white = 0xFFFFFFFF, grey = 0xFF9AA0A6, green = 0xFF55FF55, red = 0xFFFF5555;

        if (tab == TAB_MINING) {
            for (int i = 0; i < rowButtons.size(); i++) {
                int idx = scroll + i;
                if (idx >= filtered.size()) break;
                g.renderItem(new ItemStack(filtered.get(idx).block().asItem()), px + 8, rowTop + i * 20 + 1);
            }
            g.drawString(this.font, "Zaznaczone: " + c.blocks.size() + "   Widoczne: " + filtered.size()
                    + "   (k\u00f3\u0142ko myszy = przewijanie)", px + 8, py + ph - 48, grey);
        }

        if (tab == TAB_BOX) {
            int y = py + 34 + 26 * 3 + 8;
            g.drawString(this.font, "pos1: " + fmt(c.pos1), px + 8, y, white);
            g.drawString(this.font, "pos2: " + fmt(c.pos2), px + 8, y + 14, white);
            if (c.hasBox()) {
                int sx = c.maxX() - c.minX() + 1, sy = c.maxY() - c.minY() + 1, sz = c.maxZ() - c.minZ() + 1;
                g.drawString(this.font, "Rozmiar: " + sx + " x " + sy + " x " + sz + "  (" + ((long) sx * sy * sz) + " blok\u00f3w)",
                        px + 8, y + 28, green);
            } else {
                g.drawString(this.font, "Ustaw obie pozycje, aby utworzy\u0107 box.", px + 8, y + 28, red);
            }
            g.drawString(this.font, "Komendy: /pos1  /pos2  /bot start|stop|gui|status", px + 8, y + 48, grey);
            g.drawString(this.font, "Granice boxa pokazuj\u0105 cz\u0105steczki (w\u0142\u0105cz cz\u0105steczki w ustawieniach gry).", px + 8, y + 62, grey);
        }

        if (tab == TAB_PAY) {
            g.drawString(this.font, "Nick odbiorcy:", px + 8, py + 34, grey);
            g.drawString(this.font, "Kwota:", px + 8, py + 66, grey);
            g.drawString(this.font, "Komenda (domy\u015blnie /pay):", px + 8, py + 98, grey);
            g.drawString(this.font, "Interwa\u0142 w sekundach (domy\u015blnie 300 = 5 min):", px + 8, py + 130, grey);
            int y = py + 44 + 32 * 3 + 28 + 26;
            String prev = AutoPay.validate() == null ? "/" + AutoPay.commandText() : "(uzupe\u0142nij pola)";
            g.drawString(this.font, "Podgl\u0105d: " + prev, px + 8, y, white);
            if (AutoPay.isActive()) {
                long s = AutoPay.secondsLeft();
                g.drawString(this.font, "AutoPay: AKTYWNY  |  nast\u0119pne za " + (s / 60) + ":" + String.format("%02d", s % 60)
                        + "  |  wys\u0142ano: " + AutoPay.sentCount(), px + 8, y + 14, green);
            } else {
                g.drawString(this.font, "AutoPay: wy\u0142\u0105czony", px + 8, y + 14, grey);
            }
            long now = System.currentTimeMillis();
            if (now < payConfirmUntil) {
                g.drawString(this.font, "POTWIERD\u0179: kliknij START jeszcze raz (6 s) - b\u0119dzie wysy\u0142a\u0107 co " + c.payIntervalSec + " s", px + 8, y + 28, red);
            } else if (now < testConfirmUntil) {
                g.drawString(this.font, "POTWIERD\u0179: kliknij TEST jeszcze raz - wy\u015ble teraz /" + AutoPay.commandText(), px + 8, y + 28, red);
            } else if (!feedback.isEmpty()) {
                g.drawString(this.font, feedback, px + 8, y + 28, feedbackError ? red : green);
            }
        }

        if (tab == TAB_SETTINGS) {
            g.drawString(this.font, "Promie\u0144 skanowania rud: " + c.scanRadius + " blok\u00f3w", px + 38, py + 34 + 40 + 6, white);
            g.drawString(this.font, "Stop bota przy HP <= " + c.stopHealth + "  (20 = pe\u0142ne serce x10)", px + 38, py + 34 + 80 + 6, white);
        }

        if (tab != TAB_PAY) {
            g.drawString(this.font, "Bot: " + BotController.status() + (BotController.isRunning() ? "  [DZIA\u0141A]" : ""),
                    px + 8, py + ph - 36, BotController.isRunning() ? green : grey);
        }
    }

    private static String fmt(int[] p) {
        return p == null ? "-" : p[0] + " " + p[1] + " " + p[2];
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
