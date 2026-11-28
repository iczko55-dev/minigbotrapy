package pl.automining;

import net.minecraft.client.Minecraft;

/** Cykliczne wysyłanie komendy /pay <nick> <kwota>. */
public final class AutoPay {
    private static boolean active;
    private static long nextSendMs;
    private static long lastSendMs;
    private static int sentCount;
    private static String lastCommand = "";

    private AutoPay() {}

    public static boolean isActive() { return active; }
    public static int sentCount() { return sentCount; }
    public static String lastCommand() { return lastCommand; }

    public static String commandText() {
        Config c = Config.I;
        String cmd = c.payCommand.trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        return cmd.trim() + " " + c.payNick.trim() + " " + c.payAmount.trim();
    }

    /** @return null gdy OK, w przeciwnym razie opis błędu */
    public static String validate() {
        Config c = Config.I;
        if (!c.payNick.trim().matches("[A-Za-z0-9_.]{1,32}")) return "Nieprawidłowy nick (litery, cyfry, _ lub .)";
        if (!c.payAmount.trim().matches("[0-9]{1,15}([.][0-9]{1,4})?[kKmMbB]?")) return "Nieprawidłowa kwota (np. 1000, 2.5k, 1m)";
        String cmd = c.payCommand.trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (!cmd.matches("[A-Za-z0-9_:\\- ]{1,32}")) return "Nieprawidłowa komenda (np. /pay)";
        if (c.payIntervalSec < 5) return "Interwał minimum 5 s";
        return null;
    }

    public static String start() {
        String err = validate();
        if (err != null) return err;
        active = true;
        nextSendMs = System.currentTimeMillis() + Config.I.payIntervalSec * 1000L;
        return null;
    }

    public static void stop() {
        active = false;
    }

    public static long secondsLeft() {
        if (!active) return 0;
        return Math.max(0, (nextSendMs - System.currentTimeMillis() + 999) / 1000);
    }

    /** Jednorazowy test – wysyła komendę od razu (ochrona: min. 3 s przerwy). */
    public static String test(Minecraft mc) {
        String err = validate();
        if (err != null) return err;
        if (!send(mc)) return "Nie można wysłać (brak połączenia lub zbyt szybko)";
        return null;
    }

    public static void tick(Minecraft mc) {
        if (!active) return;
        if (mc.player == null || mc.player.connection == null) return;
        long now = System.currentTimeMillis();
        if (now < nextSendMs) return;
        nextSendMs = now + Config.I.payIntervalSec * 1000L; // najpierw przesuwamy termin = brak podwójnych wysyłek
        if (validate() != null) { active = false; return; }
        send(mc);
    }

    private static boolean send(Minecraft mc) {
        if (mc.player == null || mc.player.connection == null) return false;
        long now = System.currentTimeMillis();
        if (now - lastSendMs < 3000) return false;
        lastSendMs = now;
        String cmd = commandText();
        mc.player.connection.sendCommand(cmd);
        lastCommand = "/" + cmd;
        sentCount++;
        ModClient.msg("AutoPay wysłał: /" + cmd);
        return true;
    }
}
