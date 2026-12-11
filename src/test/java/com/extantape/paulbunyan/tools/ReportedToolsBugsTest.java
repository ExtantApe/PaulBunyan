package com.extantape.paulbunyan.tools;

import com.extantape.paulbunyan.Feller;
import com.extantape.paulbunyan.Settings;
import com.extantape.paulbunyan.fall.Direction;
import com.extantape.paulbunyan.hook.Protection;
import com.extantape.paulbunyan.tree.Pos;
import com.extantape.paulbunyan.tree.Species;
import com.extantape.paulbunyan.tree.Tree;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ReportedToolsBugsTest {
    @Test void glowstoneLandingDuringDisableDoesNotStartGlow() {
        Plugin disabled = stub(Plugin.class, (proxy, method, args) -> {
            assertEquals("isEnabled", method.getName());
            return false;
        });
        World world = stub(World.class, (proxy, method, args) -> fail("Glow touched the world after disable"));
        new Perks(disabled).glow(world, List.of(new Pos(1, 64, 0)));
    }

    @Test void wedgeWaitingForFallStillCountsAsOwedAtShutdown() throws Exception {
        UUID worldId = UUID.randomUUID();
        World world = stub(World.class, (proxy, method, args) -> switch (method.getName()) {
            case "getUID" -> worldId;
            case "equals" -> proxy == args[0];
            case "hashCode" -> worldId.hashCode();
            default -> null;
        });
        ItemDisplay display = stub(ItemDisplay.class, (proxy, method, args) -> switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "remove" -> null;
            default -> throw new AssertionError(method.getName());
        });
        Pos base = new Pos(0, 64, 0);
        Tree tree = new Tree(Species.OAK, List.of(base), List.of(), List.of(base), 64, 0);
        Wedges wedges = new Wedges(null, null);
        var field = Wedges.class.getDeclaredField("set");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Wedges.Set> set = (Map<String, Wedges.Set>) field.get(wedges);
        set.put(worldId + ":" + base, new Wedges.Set(world, base, BlockFace.WEST, Tool.SMALL_WEDGE,
            UUID.randomUUID(), display, System.currentTimeMillis()));
        List<Runnable> afterFall = new ArrayList<>();

        assertEquals(Direction.EAST, wedges.take(world, tree, afterFall));
        assertEquals(1, wedges.count(), "The fall task can be cancelled before it returns the wedge");
    }

    @Test void creativeSawRespectsCreativeFellsOff() throws Exception {
        Settings settings = Settings.read(new YamlConfiguration(), Logger.getAnonymousLogger());
        Feller feller = new Feller(null, settings, null, null, null, null, null, null);
        List<Block> broken = new ArrayList<>();
        Player player = stub(Player.class, (proxy, method, args) -> switch (method.getName()) {
            case "getGameMode" -> GameMode.CREATIVE;
            case "getUniqueId" -> UUID.randomUUID();
            case "breakBlock" -> broken.add((Block) args[0]);
            default -> throw new AssertionError(method.getName());
        });
        Block standing = stub(Block.class, (proxy, method, args) -> fail("Saw tried to fell a standing tree in Creative"));
        var fell = Saw.class.getDeclaredMethod("fell", Player.class, Block.class);
        fell.setAccessible(true);
        fell.invoke(new Saw(null, null, feller), player, standing);
        assertEquals(1, broken.size());
        assertSame(standing, broken.getFirst());
    }

    @Test void peaveyChecksClaimAtBottomOfDrop() throws Exception {
        var constructor = Protection.class.getDeclaredConstructor(Plugin.class, Logger.class);
        constructor.setAccessible(true);
        Protection protection = constructor.newInstance(TestClaim.instance, Logger.getAnonymousLogger());
        Player player = stub(Player.class, (proxy, method, args) -> null);
        assertTrue(protection.mayBreak(player, blockAt(65, 1)));
        assertFalse(protection.mayBreak(player, blockAt(64, 1)));
        Feller feller = new Feller(null, null, null, null, protection, null, null, null);
        var roll = new Peavey(null, null, feller).planRoll(player, List.of(blockAt(65, 0)), 0, 1);
        assertEquals("That's in a claim you can't build in.", roll.reason());
    }

    private static Block blockAt(int y, int z) {
        World world = stub(World.class, (proxy, method, args) -> List.of());
        return stub(Block.class, (proxy, method, args) -> switch (method.getName()) {
            case "getX" -> 0;
            case "getY" -> y;
            case "getZ" -> z;
            case "getLocation" -> new Location(null, 0, y, z);
            case "getWorld" -> world;
            case "getRelative" -> blockAt(y + (int) args[1], z + (int) args[2]);
            case "isReplaceable" -> y >= 64;
            case "isLiquid" -> false;
            default -> throw new AssertionError(method.getName());
        });
    }

    public interface TestClaim extends Plugin {
        TestClaim instance = stub(TestClaim.class, (proxy, method, args) -> switch (method.getName()) {
            case "isEnabled" -> true;
            case "allowBreak", "allowBuild" -> ((Location) args[args.length - 1]).getBlockY() == 64 ? "Claimed" : null;
            default -> throw new AssertionError(method.getName());
        });
        ClaimStore dataStore = new ClaimStore();
        String allowBreak(Player player, Block block, Location location);
        String allowBuild(Player player, Location location);
    }

    public static final class ClaimStore {
        public Object getClaimAt(Location location, boolean ignoreHeight, Object cached) {
            return null;
        }
    }

    private static <T> T stub(Class<T> type, InvocationHandler calls) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, calls));
    }
}
