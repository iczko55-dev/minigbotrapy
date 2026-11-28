package pl.automining;

import com.mojang.brigadier.Command;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class ModClient implements ClientModInitializer {
    private static boolean openGui;

    @Override
    public void onInitializeClient() {
        BotController.refreshSelection();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (openGui) {
                openGui = false;
                mc.setScreen(new BotScreen());
            }
            BotController.tick(mc);
            AutoPay.tick(mc);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            BotController.stop("rozłączono");
            AutoPay.stop();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("pos1").executes(ctx -> setPos(1)));
            dispatcher.register(ClientCommandManager.literal("pos2").executes(ctx -> setPos(2)));
            dispatcher.register(ClientCommandManager.literal("bot")
                    .executes(ctx -> { openGui = true; return Command.SINGLE_SUCCESS; })
                    .then(ClientCommandManager.literal("gui").executes(ctx -> { openGui = true; return Command.SINGLE_SUCCESS; }))
                    .then(ClientCommandManager.literal("start").executes(ctx -> {
                        BotController.start(Minecraft.getInstance());
                        return Command.SINGLE_SUCCESS;
                    }))
                    .then(ClientCommandManager.literal("stop").executes(ctx -> {
                        BotController.stop("komenda /bot stop");
                        return Command.SINGLE_SUCCESS;
                    }))
                    .then(ClientCommandManager.literal("pos1").executes(ctx -> setPos(1)))
                    .then(ClientCommandManager.literal("pos2").executes(ctx -> setPos(2)))
                    .then(ClientCommandManager.literal("status").executes(ctx -> {
                        msg("Bot: " + BotController.status() + " | AutoPay: " + (AutoPay.isActive() ? "aktywny" : "wyłączony"));
                        return Command.SINGLE_SUCCESS;
                    })));
        });
    }

    public static int setPos(int n) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        var bp = mc.player.blockPosition();
        int[] v = {bp.getX(), bp.getY(), bp.getZ()};
        if (n == 1) Config.I.pos1 = v; else Config.I.pos2 = v;
        Config.I.save();
        msg("pos" + n + " = " + v[0] + " " + v[1] + " " + v[2]
                + (Config.I.hasBox() ? "  (box gotowy)" : "  (ustaw jeszcze drugą pozycję)"));
        return Command.SINGLE_SUCCESS;
    }

    public static void msg(String s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal("\u00a7b[Bot] \u00a7f" + s), false);
        }
    }
}
