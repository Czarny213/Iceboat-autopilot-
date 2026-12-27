package pl.freecode.iceboat;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class IceBoatAutopilotClient implements ClientModInitializer {

    public static KeyBinding toggleKey;
    public static KeyBinding throttleDownKey;
    public static KeyBinding throttleUpKey;
    public static boolean enabled = false;
    public static int maxSpeedLevel = 3; // 1 = wolno, 5 = maks
    public static final String[] SPEED_NAMES = {"", "WOLNO", "ŚREDNIO", "MOCNO", "DAWANIACZ", "NASPEEDOWANA"};

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.iceboat_autopilot.toggle",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_SHIFT,
            "category.iceboat_autopilot"
        ));
        throttleUpKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.iceboat_autopilot.speed_up",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_ADD,
            "category.iceboat_autopilot"
        ));
        throttleDownKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.iceboat_autopilot.speed_down",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_SUBTRACT,
            "category.iceboat_autopilot"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.wasPressed()) {
                enabled = !enabled;
                if (enabled && !AutopilotController.isInIceBoat(client)) {
                    client.player.sendMessage(Text.of("§e[IceBoat] Autopilot ON — wsiądź do łódki na lodzie"), false);
                } else if (enabled) {
                    client.player.sendMessage(Text.of("§a[IceBoat] Autopilot ON"), false);
                } else {
                    client.player.sendMessage(Text.of("§c[IceBoat] Autopilot OFF — oddaję klawisze"), false);
                    AutopilotController.releaseAll(client);
                }
            }
            while (throttleUpKey.wasPressed() && maxSpeedLevel < 5) {
                maxSpeedLevel++;
                if (client.player != null)
                    client.player.sendMessage(Text.of("§e[IceBoat] Prędkość: " + SPEED_NAMES[maxSpeedLevel]), false);
            }
            while (throttleDownKey.wasPressed() && maxSpeedLevel > 1) {
                maxSpeedLevel--;
                if (client.player != null)
                    client.player.sendMessage(Text.of("§e[IceBoat] Prędkość: " + SPEED_NAMES[maxSpeedLevel]), false);
            }

            if (enabled) {
                AutopilotController.tick(client);
            }
        });

        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> {
            if (!enabled || MinecraftClient.getInstance().player == null) return;
            double speed = 0;
            if (MinecraftClient.getInstance().player.hasVehicle()) {
                var v = MinecraftClient.getInstance().player.getVehicle();
                if (v != null) speed = v.getVelocity().horizontalLength() * 20.0;
            }
            String txt = "§b[IceBoat Autopilot] §aON §7| prędkość: " + String.format("%.0f", speed) + " b/s | "
                + (AutopilotController.isInIceBoat(MinecraftClient.getInstance()) ? AutopilotController.getStatus()
                : "§cWsiądź do łódki na lodzie");
            int w = MinecraftClient.getInstance().textRenderer.getWidth(txt.replaceAll("§.", "")) + 8;
            drawContext.fill(6, 6, 6 + w, 22, 0xAA000000);
            drawContext.drawText(MinecraftClient.getInstance().textRenderer, Text.of(txt), 10, 10, 0xFFFFFF, false);
        });
    }
}
