package pl.automining;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/** Konfiguracja zapisywana w config/autominingbot.json */
public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("autominingbot.json");
    public static final Config I = load();

    public Set<String> blocks = new LinkedHashSet<>();
    public int[] pos1;
    public int[] pos2;

    public String payNick = "";
    public String payAmount = "1000";
    public String payCommand = "/pay";
    public int payIntervalSec = 300;

    public boolean digObstacles = true;
    public int scanRadius = 16;
    public int stopHealth = 6;

    private static Config load() {
        try {
            if (Files.exists(FILE)) {
                Config c = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Config.class);
                if (c != null) {
                    c.fix();
                    return c;
                }
            }
        } catch (Exception e) {
            System.err.println("[AutoMiningBot] Nie udało się wczytać configu: " + e);
        }
        return new Config();
    }

    private void fix() {
        if (blocks == null) blocks = new LinkedHashSet<>();
        if (payNick == null) payNick = "";
        if (payAmount == null) payAmount = "1000";
        if (payCommand == null) payCommand = "/pay";
        if (pos1 != null && pos1.length != 3) pos1 = null;
        if (pos2 != null && pos2.length != 3) pos2 = null;
        payIntervalSec = Math.max(5, Math.min(86400, payIntervalSec));
        scanRadius = Math.max(4, Math.min(32, scanRadius));
        stopHealth = Math.max(0, Math.min(19, stopHealth));
    }

    public synchronized void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[AutoMiningBot] Nie udało się zapisać configu: " + e);
        }
    }

    public boolean hasBox() {
        return pos1 != null && pos2 != null;
    }

    public int minX() { return Math.min(pos1[0], pos2[0]); }
    public int minY() { return Math.min(pos1[1], pos2[1]); }
    public int minZ() { return Math.min(pos1[2], pos2[2]); }
    public int maxX() { return Math.max(pos1[0], pos2[0]); }
    public int maxY() { return Math.max(pos1[1], pos2[1]); }
    public int maxZ() { return Math.max(pos1[2], pos2[2]); }

    public boolean inBox(BlockPos p) {
        return hasBox()
                && p.getX() >= minX() && p.getX() <= maxX()
                && p.getY() >= minY() && p.getY() <= maxY()
                && p.getZ() >= minZ() && p.getZ() <= maxZ();
    }

    public BlockPos center() {
        return new BlockPos((minX() + maxX()) / 2, (minY() + maxY()) / 2, (minZ() + maxZ()) / 2);
    }
}
