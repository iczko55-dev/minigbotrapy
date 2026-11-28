package pl.automining;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Logika bota: szuka najbliższego zaznaczonego bloku w boxie, idzie do niego (tuneluje) i kopie. */
public final class BotController {
    private static final double REACH = 4.3;

    private static boolean running;
    private static String status = "Zatrzymany";
    private static Set<Block> selected = new HashSet<>();

    private static BlockPos goal;
    private static boolean goalIsOre;
    private static int stuck;
    private static BlockPos lastMined;
    private static Vec3 lastPos;
    private static long ticks;
    private static long scanAt;
    private static long collectUntil;
    private static final Map<Long, Long> blacklist = new HashMap<>();
    private static final Random RND = new Random();

    private BotController() {}

    public static boolean isRunning() { return running; }
    public static String status() { return status; }

    public static String keyOf(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).toString();
    }

    public static void refreshSelection() {
        Set<Block> s = new HashSet<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (Config.I.blocks.contains(keyOf(b))) s.add(b);
        }
        selected = s;
    }

    public static boolean start(Minecraft mc) {
        Config c = Config.I;
        if (mc.player == null) return false;
        if (!c.hasBox()) {
            ModClient.msg("Ustaw najpierw box: /pos1 i /pos2 (albo zakładka BOX w GUI).");
            return false;
        }
        refreshSelection();
        if (selected.isEmpty()) {
            ModClient.msg("Zaznacz w GUI (zakładka KOPANIE) bloki/rudy do kopania.");
            return false;
        }
        goal = null;
        goalIsOre = false;
        stuck = 0;
        lastMined = null;
        lastPos = null;
        scanAt = 0;
        collectUntil = 0;
        blacklist.clear();
        running = true;
        status = "Start";
        ModClient.msg("Bot START (" + selected.size() + " typów bloków).");
        return true;
    }

    public static void stop(String reason) {
        boolean was = running;
        running = false;
        status = "Zatrzymany";
        goal = null;
        Minecraft mc = Minecraft.getInstance();
        release(mc);
        if (was) ModClient.msg("Bot STOP: " + reason);
    }

    private static void release(Minecraft mc) {
        if (mc.options == null) return;
        mc.options.keyUp.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private static void setWalk(Minecraft mc, LocalPlayer p, boolean on) {
        mc.options.keyUp.setDown(on);
        mc.options.keySprint.setDown(on);
        mc.options.keyJump.setDown(on && ((p.horizontalCollision && p.onGround()) || p.isInWater()));
    }

    public static void tick(Minecraft mc) {
        ticks++;
        if (ticks % 15 == 0) drawBox(mc);
        if (!running) return;

        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) { stop("brak świata"); return; }
        if (!p.isAlive()) { stop("zginąłeś"); return; }
        if (mc.screen != null) { release(mc); status = "Pauza (otwarte menu)"; return; }

        Config c = Config.I;
        if (!c.hasBox()) { stop("brak boxa"); return; }
        if (p.getHealth() <= c.stopHealth) { stop("niskie HP"); return; }
        if (p.isInLava()) { stop("w lawie!"); return; }

        if (ticks % 600 == 0) blacklist.values().removeIf(t -> t < ticks);

        // 1. zbieranie dropów po wykopaniu
        if (ticks < collectUntil) {
            ItemEntity best = null;
            double bd = Double.MAX_VALUE;
            for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(8.0))) {
                if (!c.inBox(it.blockPosition())) continue;
                double d = it.distanceToSqr(p);
                if (d < bd) { bd = d; best = it; }
            }
            if (best != null && bd > 1.0) {
                face(p, best.position(), true);
                setWalk(mc, p, true);
                status = "Zbieram itemy";
                return;
            }
        }

        // 2. wybór celu
        BlockPos pp = p.blockPosition();
        if (!c.inBox(pp)) {
            if (goal == null || goalIsOre || !c.inBox(goal)) {
                goal = c.center();
                goalIsOre = false;
                stuck = 0;
            }
            status = "Wracam do boxa";
        } else {
            if (goal != null && goalIsOre && !selected.contains(level.getBlockState(goal).getBlock())) {
                goal = null;
                collectUntil = ticks + 40;
                stuck = 0;
            }
            if (goal != null && !goalIsOre) {
                double dx = goal.getX() + 0.5 - p.getX();
                double dz = goal.getZ() + 0.5 - p.getZ();
                if (dx * dx + dz * dz < 4.0 && Math.abs(goal.getY() - p.getY()) < 3.0) goal = null;
            }
            if ((goal == null || !goalIsOre) && ticks >= scanAt) {
                scanAt = ticks + 20;
                BlockPos ore = scan(level, p, c);
                if (ore != null) {
                    goal = ore;
                    goalIsOre = true;
                    stuck = 0;
                }
            }
            if (goal == null) {
                goal = randomPoint(c, p);
                goalIsOre = false;
                stuck = 0;
            }
            status = goalIsOre
                    ? "Kopię: " + level.getBlockState(goal).getBlock().getName().getString()
                    : "Szukam rud w boxie";
        }

        // 3. ruch / kopanie
        Vec3 eye = p.getEyePosition();
        Vec3 tgt = Vec3.atCenterOf(goal);
        face(p, tgt, false);
        BlockHitResult hit = level.clip(new ClipContext(eye, tgt, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        boolean walk = true;
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos hp = hit.getBlockPos();
            double hd = eye.distanceTo(Vec3.atCenterOf(hp));
            boolean isGoalOre = goalIsOre && hp.equals(goal);
            boolean allowed = isGoalOre || c.digObstacles;
            if (hd <= REACH && allowed && canBreak(level, hp, c)) {
                mine(mc, p, hp, hit.getDirection());
                walk = false;
            }
        }
        setWalk(mc, p, walk);

        // 4. wykrywanie zablokowania
        Vec3 now = p.position();
        if (lastPos == null || now.distanceToSqr(lastPos) > 0.0004) stuck = 0;
        else stuck++;
        lastPos = now;
        if (stuck > 300) {
            if (goalIsOre && goal != null) blacklist.put(goal.asLong(), ticks + 6000);
            goal = null;
            stuck = 0;
            lastMined = null;
        }
    }

    private static void mine(Minecraft mc, LocalPlayer p, BlockPos pos, Direction dir) {
        if (!pos.equals(lastMined)) {
            lastMined = pos;
            stuck = 0;
        }
        if (mc.gameMode.continueDestroyBlock(pos, dir)) p.swing(InteractionHand.MAIN_HAND);
    }

    private static boolean canBreak(ClientLevel level, BlockPos pos, Config c) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir()) return false;
        if (!c.inBox(pos)) return false;
        if (s.getDestroySpeed(level, pos) < 0) return false;
        if (!s.getFluidState().isEmpty()) return false;
        return !nearLava(level, pos);
    }

    private static boolean nearLava(ClientLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (level.getFluidState(pos.relative(d)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    private static BlockPos scan(ClientLevel level, LocalPlayer p, Config c) {
        BlockPos pp = p.blockPosition();
        int r = c.scanRadius;
        int x0 = Math.max(c.minX(), pp.getX() - r), x1 = Math.min(c.maxX(), pp.getX() + r);
        int y0 = Math.max(c.minY(), pp.getY() - r), y1 = Math.min(c.maxY(), pp.getY() + r);
        int z0 = Math.max(c.minZ(), pp.getZ() - r), z1 = Math.min(c.maxZ(), pp.getZ() + r);
        Vec3 eye = p.getEyePosition();
        double best = Double.MAX_VALUE;
        BlockPos bestPos = null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    m.set(x, y, z);
                    if (!selected.contains(level.getBlockState(m).getBlock())) continue;
                    double d = eye.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
                    if (d >= best) continue;
                    Long until = blacklist.get(m.asLong());
                    if (until != null && until > ticks) continue;
                    if (nearLava(level, m)) continue;
                    best = d;
                    bestPos = m.immutable();
                }
            }
        }
        return bestPos;
    }

    private static BlockPos randomPoint(Config c, LocalPlayer p) {
        BlockPos res = c.center();
        for (int i = 0; i < 8; i++) {
            int x = c.minX() + RND.nextInt(c.maxX() - c.minX() + 1);
            int y = c.minY() + RND.nextInt(c.maxY() - c.minY() + 1);
            int z = c.minZ() + RND.nextInt(c.maxZ() - c.minZ() + 1);
            res = new BlockPos(x, y, z);
            double dx = x - p.getX(), dz = z - p.getZ();
            if (dx * dx + dz * dz >= 36.0) break;
        }
        return res;
    }

    private static void face(LocalPlayer p, Vec3 t, boolean yawOnly) {
        Vec3 e = p.getEyePosition();
        double dx = t.x - e.x, dy = t.y - e.y, dz = t.z - e.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = yawOnly ? 0f : (float) (-Math.toDegrees(Math.atan2(dy, h)));
        p.setYRot(yaw);
        p.setXRot(Mth.clamp(pitch, -90f, 90f));
    }

    // ---------- Box 3D (cząsteczki) ----------

    public static void drawBox(Minecraft mc) {
        Config c = Config.I;
        if (mc.level == null || mc.player == null) return;
        int[] a = c.pos1, b = c.pos2;
        if (a == null && b == null) return;
        if (a == null) a = b;
        if (b == null) b = a;
        double x0 = Math.min(a[0], b[0]), y0 = Math.min(a[1], b[1]), z0 = Math.min(a[2], b[2]);
        double x1 = Math.max(a[0], b[0]) + 1, y1 = Math.max(a[1], b[1]) + 1, z1 = Math.max(a[2], b[2]) + 1;
        Vec3 pl = mc.player.position();
        double cx = Mth.clamp(pl.x, x0, x1), cy = Mth.clamp(pl.y, y0, y1), cz = Mth.clamp(pl.z, z0, z1);
        if (pl.distanceToSqr(cx, cy, cz) > 64.0 * 64.0) return;
        double[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
        for (double xv : xs) for (double yv : ys) line(mc, pl, xv, yv, z0, xv, yv, z1);
        for (double xv : xs) for (double zv : zs) line(mc, pl, xv, y0, zv, xv, y1, zv);
        for (double yv : ys) for (double zv : zs) line(mc, pl, x0, yv, zv, x1, yv, zv);
    }

    private static void line(Minecraft mc, Vec3 pl, double ax, double ay, double az, double bx, double by, double bz) {
        double len = Math.max(Math.abs(bx - ax), Math.max(Math.abs(by - ay), Math.abs(bz - az)));
        double spacing = 1.0 + len / 20.0;
        int steps = Math.max(1, (int) Math.ceil(len / spacing));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = ax + (bx - ax) * t, y = ay + (by - ay) * t, z = az + (bz - az) * t;
            if (pl.distanceToSqr(x, y, z) > 48.0 * 48.0) continue;
            mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0, 0);
        }
    }
}
