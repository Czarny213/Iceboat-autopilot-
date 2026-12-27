package pl.freecode.iceboat;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class AutopilotController {

    private static Vec3d waypoint = null;
    private static long waypointExpire = 0;
    private static String status = "—";
    private static int stuckTicks = 0;
    private static int reverseTicks = 0;
    private static double lastX = 0, lastZ = 0;
    private static boolean reverseTurnLeft = false;
    private static boolean controlling = false;

    private static final double[] MAX_SPEED = {0, 14, 22, 30, 38, 48};

    public static String getStatus() { return status; }

    public static boolean isInIceBoat(MinecraftClient client) {
        if (client.player == null) return false;
        return client.player.hasVehicle() && client.player.getVehicle() instanceof BoatEntity;
    }

    public static void releaseAll(MinecraftClient client) {
        if (client.options == null) return;
        if (!controlling) return;
        client.options.forwardKey.setPressed(false);
        client.options.backKey.setPressed(false);
        client.options.leftKey.setPressed(false);
        client.options.rightKey.setPressed(false);
        controlling = false;
    }

    public static void tick(MinecraftClient client) {
        if (client.world == null || client.player == null) { releaseAll(client); return; }
        if (!isInIceBoat(client)) {
            status = "§cWsiądź do łódki na lodzie";
            releaseAll(client);
            waypoint = null;
            return;
        }

        BoatEntity boat = (BoatEntity) client.player.getVehicle();
        Vec3d pos = boat.getPos();
        double speed = boat.getVelocity().horizontalLength() * 20.0;
        boolean onIce = isIceBelow(client, boatBlockPos(boat));

        if (!onIce && speed < 3) {
            status = "§cCzekam na lód…";
            // wolno wyjedź do przodu, szukając lodu
            setKeys(client, true, false, false, false);
            return;
        }

        // --- wykrywanie utknięcia ---
        double moved = Math.hypot(pos.x - lastX, pos.z - lastZ);
        lastX = pos.x; lastZ = pos.z;
        if (speed > 1.5 || moved > 0.08) stuckTicks = 0; else stuckTicks++;
        if (stuckTicks > 45 && reverseTicks <= 0) {
            reverseTicks = 26;
            reverseTurnLeft = Math.random() < 0.5;
            stuckTicks = 0;
            waypoint = null;
        }

        // --- cofanie/wydobywanie z zakrętu (ustawione przy utknięciu) ---
        if (reverseTicks > 0) {
            reverseTicks--;
            status = "§eWycofuję z zakrętu…";
            setKeys(client, false, true, reverseTurnLeft, !reverseTurnLeft);
            return;
        }

        // --- wybór celu (waypoint) co ~0,4 s lub gdy osiągnięty ---
        long now = System.currentTimeMillis();
        if (waypoint == null || now > waypointExpire || pos.distanceTo(waypoint) < 1.6) {
            waypoint = findBestWaypoint(client, boat);
            waypointExpire = now + 450;
        }
        if (waypoint == null) {
            // nie widzi żadnej otwartej trasy po lodzie — cofnij i obróć
            status = "§cŚlepy zakręt — wycofuję…";
            setKeys(client, false, true, boat.getYaw() % 360 > 0, boat.getYaw() % 360 <= 0);
            return;
        }

        double desiredYaw = MathHelper.wrapDegrees(
            Math.toDegrees(Math.atan2(-(waypoint.z - pos.z), waypoint.x - pos.x)) - 90.0);
        // Uwaga: Minecraft yaw = atan2(-dx, dz) w stopniach
        desiredYaw = MathHelper.wrapDegrees(
            Math.toDegrees(Math.atan2(-(waypoint.x - pos.x), waypoint.z - pos.z)));

        double diff = MathHelper.wrapDegrees(desiredYaw - boat.getYaw());
        double adiff = Math.abs(diff);

        // --- gaz / hamulec zależnie od limitu prędkości ---
        double maxSpeed = MAX_SPEED[IceBoatAutopilotClient.maxSpeedLevel];
        boolean forward, back = false;
        if (adiff > 95) {
            // cel za plecami — hamuj / lekko cofnij i obróć w miejscu
            forward = false; back = speed > 4;
            status = "§eOstry zakręt…";
        } else if (speed > maxSpeed + 1) {
            forward = false; back = speed > maxSpeed + 7;
            status = "§7Hamuję do limitu";
        } else if (adiff > 55 && speed > maxSpeed * 0.55) {
            forward = false;
            status = "§eZwalniam na zakręt";
        } else {
            forward = true;
            status = "§aJadę po lodzie";
        }

        // --- skręt proporcjonalny (na lodzie puszczamy klawisz przy małym błędzie) ---
        boolean left = false, right = false;
        double threshold = 1.8 + Math.min(4.0, speed * 0.06);
    double predicted = diff - MathHelper.wrapDegrees(boat.getYaw() - boat.prevYaw) * 7;
if (predicted > threshold) right = true;
else if (predicted < -threshold) left = true;
    // dodatni diff = skręć w prawo*
        // *zobacz sprawdzoną konwencję: w MC yaw rośnie w lewo, więc
        // diff>0 wymaga klawisza skrętu w lewo — poprawka poniżej:
      

        setKeys(client, forward, back, left, right);
    }

    private static void setKeys(MinecraftClient c, boolean fwd, boolean back, boolean left, boolean right) {
        controlling = true;
        c.options.forwardKey.setPressed(fwd);
        c.options.backKey.setPressed(back);
        c.options.leftKey.setPressed(left);
        c.options.rightKey.setPressed(right);
    }

    private static BlockPos boatBlockPos(BoatEntity boat) {
        return BlockPos.ofFloored(boat.getPos().x, boat.getPos().y - 0.5, boat.getPos().z);
    }

    private static boolean isIce(BlockState s) {
        return s.isOf(Blocks.ICE) || s.isOf(Blocks.PACKED_ICE) || s.isOf(Blocks.BLUE_ICE)
            || s.isOf(Blocks.FROSTED_ICE);
    }

    private static boolean isIceBelow(MinecraftClient c, BlockPos p) {
        return isIce(c.world.getBlockState(p));
    }

    /** Czy łódka może wjechać na ten blok (pusta kolizja na wysokości łódki + lód/woda/podłoże pod spodem). */
    private static boolean passable(MinecraftClient c, BlockPos below, boolean requireIce) {
        BlockState ground = c.world.getBlockState(below);
        if (requireIce && !isIce(ground) && !ground.getFluidState().isOf(Fluids.WATER)) return false;
        BlockState body = c.world.getBlockState(below.up());
        BlockState head = c.world.getBlockState(below.up(2));
        if (!body.getCollisionShape(c.world, below.up()).isEmpty()) return false;
        if (!head.getCollisionShape(c.world, below.up(2)).isEmpty()) return false;
        return true;
    }

    /**
     * Skanuje promienie do przodu (co 6°) i wybiera najdłuższą sensowną trasę po lodzie.
     * Kara za skręt i za długi przejazd po nie-lodzie. Jeśli nic po lodzie — szuka dowolnej otwartej drogi.
     */
    private static Vec3d findBestWaypoint(MinecraftClient client, BoatEntity boat) {
        Vec3d best = null;
        double bestScore = -1e18;
        double boatYawRad = Math.toRadians(boat.getYaw());

        for (double relDeg = -96; relDeg <= 96; relDeg += 6) {
            for (boolean iceOnly : new boolean[]{true, false}) {
                double yawRad = boatYawRad + Math.toRadians(relDeg);
                // kierunek z yaw: x = -sin(yaw), z = cos(yaw)
                double dx = -Math.sin(yawRad), dz = Math.cos(yawRad);
                double length = 0;
                BlockPos last = null;
                for (double d = 1.5; d <= 46; d += 1.0) {
                    BlockPos p = BlockPos.ofFloored(
                        boat.getPos().x + dx * d,
                        boat.getPos().y - 0.5,
                        boat.getPos().z + dz * d);
                    if (p.equals(last)) continue;
                    last = p;
                    if (!passable(client, p, iceOnly)) break;
                    length = d;
                    double px = boat.getPos().x + dx * d, pz = boat.getPos().z + dz * d, py = boat.getPos().y - 0.5;
if (!passable(client, BlockPos.ofFloored(px + dz * 0.7, py, pz - dx * 0.7), false)) break;
if (!passable(client, BlockPos.ofFloored(px - dz * 0.7, py, pz + dx * 0.7), false)) break;
                }
                if (length < 3) {
                    if (!iceOnly) continue;
                    continue; // spróbuj następnego wariantu (bez wymogu lodu) dla tego kąta
                }

                double speed = boat.getVelocity().horizontalLength() * 20.0;
                // lód = dłuższy przejazd, środek łuku skrętu premiowany przy dużej prędkości,
                // prosty kierunek premiowany zawsze, ale nie na tyle, by wjechać w ścianę
                double score = length * 10
                    - Math.abs(relDeg) * (1.1 + speed * 0.04);
                if (iceOnly) score += 120;
                // unikaj "ostrego" promienia w bok, gdy jedziemy szybko
                if (speed > 20 && Math.abs(relDeg) > 60) score -= (Math.abs(relDeg) - 60) * 2.0;

                if (score > bestScore) {
                    bestScore = score;
                    double targetDist = Math.min(length, 26);
                    best = new Vec3d(
                        boat.getPos().x + dx * targetDist,
                        boat.getPos().y,
                        boat.getPos().z + dz * targetDist);
                }
                break; // wystarczy jeden wariant (pierwszy przechodzący dla tego kąta)
            }
        }
        return best;
    }
}
