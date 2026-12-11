package com.extantape.paulbunyan.tools;

import static org.junit.jupiter.api.Assertions.*;

import com.extantape.paulbunyan.fall.Direction;
import com.extantape.paulbunyan.tree.Pos;
import com.extantape.paulbunyan.tree.Species;
import com.extantape.paulbunyan.tree.Tree;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.bukkit.block.BlockFace;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class MoreToolsTest {
    @Test
    @SuppressWarnings("unchecked")
    void wedgeTakenDuringWarningIsStillTrackedForShutdown() throws Exception {
        UUID worldId = UUID.randomUUID();
        World world = (World) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {World.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getUID" -> worldId;
                case "equals" -> proxy == args[0];
                default -> throw new AssertionError(method);
            });
        ItemDisplay display = (ItemDisplay) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {ItemDisplay.class}, (proxy, method, args) -> {
                if (method.getName().equals("remove")) return null;
                throw new AssertionError(method);
            });
        Wedges wedges = new Wedges(null, null);
        Pos base = new Pos(0, 64, 0);
        Wedges.Set wedge = new Wedges.Set(world, base, BlockFace.WEST, Tool.SMALL_WEDGE, UUID.randomUUID(), display, 0);
        var setField = Wedges.class.getDeclaredField("set");
        setField.setAccessible(true);
        ((Map<String, Wedges.Set>) setField.get(wedges)).put(worldId + ":" + base, wedge);
        Tree tree = new Tree(Species.OAK, List.of(base, base.above()), List.of(), List.of(base), base.y(), 0);

        assertEquals(Direction.EAST, wedges.take(world, tree, new ArrayList<>()));
        assertEquals(1, wedges.count(), "shutdown still owes the player this wedge");
    }

    @Test
    void glowstoneLandingDuringDisableDoesNotStartAGlow() {
        Plugin disabled = (Plugin) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {Plugin.class}, (proxy, method, args) -> {
                if (method.getName().equals("isEnabled")) return false;
                throw new AssertionError(method);
            });
        World world = (World) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {World.class}, (proxy, method, args) -> {
                throw new AssertionError("A landing during disable tried to create a glow: " + method.getName());
            });
        new Perks(disabled).glow(world, List.of(new Pos(0, 64, 0)));
    }

    @Test
    void aTreeFallsStraightAwayFromItsWedge() {
        assertEquals(Direction.EAST, Wedges.away(BlockFace.WEST));
        assertEquals(Direction.WEST, Wedges.away(BlockFace.EAST));
        assertEquals(Direction.SOUTH, Wedges.away(BlockFace.NORTH));
        assertEquals(Direction.NORTH, Wedges.away(BlockFace.SOUTH));
        assertNull(Wedges.away(BlockFace.UP), "a wedge goes in the side of a trunk");
    }

    @Test
    void aSmallWedgeFitsOneBlockAndALargeOneATwoByTwo() {
        assertTrue(Wedges.fits(Tool.SMALL_WEDGE, 1));
        assertFalse(Wedges.fits(Tool.SMALL_WEDGE, 4));
        assertTrue(Wedges.fits(Tool.LARGE_WEDGE, 4));
        assertFalse(Wedges.fits(Tool.LARGE_WEDGE, 1));
        assertFalse(Wedges.fits(Tool.LARGE_WEDGE, 2), "an odd-shaped trunk takes neither");
        assertFalse(Wedges.fits(Tool.CROSSCUT_SAW, 1));
    }

    @Test
    void sawStrokesKeepARhythmBetweenTwoSawyers() {
        assertTrue(Saw.inRhythm(true, Saw.RHYTHM_MIN));
        assertTrue(Saw.inRhythm(true, Saw.RHYTHM_MAX));
        assertFalse(Saw.inRhythm(true, Saw.RHYTHM_MIN - 1), "too quick");
        assertFalse(Saw.inRhythm(true, Saw.RHYTHM_MAX + 1), "too slow");
        assertFalse(Saw.inRhythm(false, 10), "the same sawyer twice");
    }

    @Test
    void sawyersMustStandOnOppositeSides() {
        assertTrue(Saw.opposite(0, -2, 0, 2, 0, 0));
        assertTrue(Saw.opposite(-2, 0, 2, 0.5, 0, 0));
        assertFalse(Saw.opposite(1, -2, -1, -2, 0, 0), "both on the north side");
    }

    @Test
    void aLogRollsAcrossItsLengthAwayFromThePusher() {
        assertArrayEquals(new int[] {0, 1}, Peavey.roll('x', 0.5, 0.5, 0.5, -1), "pushed from the north, it rolls south");
        assertArrayEquals(new int[] {0, -1}, Peavey.roll('x', 0.5, 0.5, 0.5, 2));
        assertArrayEquals(new int[] {1, 0}, Peavey.roll('z', 0.5, 0.5, -1, 0.5));
        assertArrayEquals(new int[] {-1, 0}, Peavey.roll('z', 0.5, 0.5, 2, 0.5));
        assertNull(Peavey.roll('y', 0.5, 0.5, 0, 0), "a log on end doesn't roll");
    }

    @Test
    void thePackDrawsEveryTool() throws Exception {
        Set<String> names = new HashSet<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(PackBuilder.build().zip()))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) names.add(e.getName());
        }
        for (Tool t : Tool.values()) {
            assertTrue(names.contains("assets/paulbunyan/items/" + t.id() + ".json"), t.id());
            assertTrue(names.contains("assets/paulbunyan/textures/item/" + t.id() + ".png"), t.id());
            assertEquals(16, Textures.tool(t).getWidth());
        }
    }

    @Test
    void wedgesStackAndTheSawAndPeaveyWear() {
        assertTrue(Tool.SMALL_WEDGE.stack > 1 && Tool.SMALL_WEDGE.uses == 0);
        assertEquals(1, Tool.CROSSCUT_SAW.stack);
        assertTrue(Tool.CROSSCUT_SAW.uses > 0 && Tool.PEAVEY.uses > 0);
        for (Tool t : Tool.values()) assertEquals(t, Tool.byId(t.id()));
    }
}
