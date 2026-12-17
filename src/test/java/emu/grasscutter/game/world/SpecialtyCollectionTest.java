package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.server.packet.recv.HandlerTrackGatherMaterialReq;
import emu.grasscutter.net.proto.TrackGatherGroupRefreshNotify._TrackGatherGroupRefreshNotify;
import emu.grasscutter.net.proto.CraftingAuxInitReqOuterClass.CraftingAuxInitReq;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpecialtyCollectionTest {
    @Test
    void parsesThe73GoCollectRequest() throws Exception {
        var request = CraftingAuxInitReq.parseFrom(
                HexFormat.of().parseHex("30f196066a0e436865636b466f7263654261636b"));
        assertEquals(21761, HandlerTrackGatherMaterialReq.class.getAnnotation(Opcodes.class).value());
        assertEquals(101233, request.getItemId());
        assertEquals("CheckForceBack", request.getClientParams());
    }

    @Test
    void encodesTheNativeCollectionCircleInMapCoordinates() throws Exception {
        var response = _TrackGatherGroupRefreshNotify.newBuilder()
                .setItemId(101233)
                .setClientParams("CheckForceBack")
                .addGatherGroupAreaList(SpecialtyMaterialTrackHelper.collectionCircle(
                        new SpecialtyMaterialTrackHelper.CollectionPoint(3, 1, 1,
                                new Position(2353.217f, 485.499f, 4687.916f))))
                .build();
        var fields = UnknownFieldSet.parseFrom(response.toByteArray());
        assertEquals(23761, PacketOpcodes._TrackGatherGroupRefreshNotify);
        assertEquals(101233L, fields.getField(5).getVarintList().getFirst());
        assertEquals("CheckForceBack", fields.getField(8).getLengthDelimitedList().getFirst().toStringUtf8());
        var circle = UnknownFieldSet.parseFrom(fields.getField(2).getLengthDelimitedList().getFirst());
        assertEquals(3L, circle.getField(6).getVarintList().getFirst());
        assertEquals(1L, circle.getField(5).getVarintList().getFirst());
        assertEquals(35f, Float.intBitsToFloat(circle.getField(14).getFixed32List().getFirst()));
        var center = UnknownFieldSet.parseFrom(circle.getField(9).getLengthDelimitedList().getFirst());
        assertEquals(2353.217f, Float.intBitsToFloat(center.getField(1).getFixed32List().getFirst()));
        assertEquals(4687.916f, Float.intBitsToFloat(center.getField(2).getFixed32List().getFirst()));
    }

    @Test
    void gatheringDropsOnlyTheConsumedCircleAndKeepsOtherLocations() {
        var first = new SpecialtyMaterialTrackHelper.CollectionPoint(3, 133403599, 599002,
                new Position(2363, 456, 4559));
        var second = new SpecialtyMaterialTrackHelper.CollectionPoint(3, 133403599, 599004,
                new Position(2370, 460, 4559));
        var points = List.of(first, second);
        var before = SpecialtyMaterialTrackHelper.collectionResponse(101233, "CheckForceBack", points, p -> true);
        var after = SpecialtyMaterialTrackHelper.collectionResponse(
                101233, "CheckForceBack", points, point -> point.configId() != first.configId());
        var depleted = SpecialtyMaterialTrackHelper.collectionResponse(
                101233, "CheckForceBack", points, p -> false);

        assertEquals(2, before.getGatherGroupAreaListCount());
        assertEquals(List.of(before.getGatherGroupAreaList(1)), after.getGatherGroupAreaListList());
        assertEquals(0, depleted.getGatherGroupAreaListCount());
        assertEquals(before.getItemId(), depleted.getItemId());
        assertEquals(before.getClientParams(), depleted.getClientParams());
    }

    @Test
    void onlyRomaritimeUsesAuthoredLocationsInPlaceOfTheSupplementalOverlay() {
        assertFalse(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101233));
        assertTrue(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101232));
        assertTrue(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101239));
    }

    @Test
    void loadsTheSpecialtyTableWithTheServerGsonVersion(@TempDir Path directory) throws Exception {
        var table = Files.writeString(directory.resolve("MaterialSourceData.json"), """
                [
                  {"id":101233,"jumpTargets":["JUMP_TRACKING_GATHER_CIRCLE"]},
                  {"id":100001,"jumpTargets":["JUMP_TRACKING_MONSTER"]},
                  {"id":100002}
                ]
                """);
        assertEquals(Set.of(101233), OpenWorldSpawnHelper.loadSpecialtyItemIds(table));
    }

    @Test
    void indexesAuthoredPlantsWithAndWithoutPointTypes() {
        String romaritime = """
                { config_id = 598006, gadget_id = 70540055, pos = { x = 2353.217, y = 485.499, z = 4687.916 }, rot = { x = 0, y = 299.261, z = 0 }, level = 1, route_id = 0, state = 0 },
                """;
        var point = SpecialtyMaterialTrackHelper.parseAuthoredPoint(romaritime);
        assertNotNull(point);
        assertEquals(598006, point.configId());
        assertEquals(70540055, point.entityId());
        assertEquals(0, point.pointType());
        assertFalse(point.monster());
        assertTrue(SpecialtyMaterialTrackHelper.parseAuthoredPoint(
                romaritime.replace("gadget_id = 70540055", "monster_id = 28050401")).monster());
        assertEquals(2353.217f, point.position().getX());
        assertEquals(2063, SpecialtyMaterialTrackHelper.parseAuthoredPoint(
                romaritime.replace("state = 0", "point_type = 2063")).pointType());
    }

    @Test
    void southernSpecialtiesUseDistinctSpawnIdsAndTheRightMapFloors() throws Exception {
        var path = Path.of("data/specialty_materials_points.json");
        assertEquals(-1L, Files.mismatch(path, Path.of("src/main/resources/defaults").resolve(path)));
        var ids = new java.util.HashSet<Integer>();
        var counts = new java.util.HashMap<Integer, Integer>();
        var layers = new java.util.HashMap<Integer, Integer>();
        for (var entry : com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonArray()) {
            var row = entry.getAsJsonObject();
            int id = row.get("id").getAsInt();
            assertTrue(ids.add(id));
            int item = row.get("itemId").getAsInt();
            if (item != 101273 && item != 101274) continue;
            int layer = row.get("groundLayer").getAsInt();
            counts.merge(item, 1, Integer::sum);
            layers.merge(layer, 1, Integer::sum);
            var pos = new Position(row.get("x").getAsFloat(), row.get("y").getAsFloat(), row.get("z").getAsFloat());
            var ep = new NodKraiExploreSpawnHelper.ExplorePoint(id, row.get("kind").getAsString(),
                    row.get("gadgetId").getAsInt(), row.get("pointType").getAsInt(), item, null, pos, layer);
            assertEquals(item == 101273 ? 73154141 : 73154140, ep.gadgetId);
            assertEquals(item == 101273 ? 2129 : 2128, ep.pointType);
            assertTrue(NodKraiExploreSpawnHelper.inSouthernSpecialtyArea(pos));
            assertTrue(NodKraiExploreSpawnHelper.nearGroundSite(ep, pos));
            assertFalse(NodKraiExploreSpawnHelper.nearGroundSite(ep, pos.clone().setY(layer == 0 ? -335 : 175)));
            assertFalse(NodKraiExploreSpawnHelper.nearGroundSite(ep, pos.clone().setX(pos.getX() + 10)));
            var point = new SpecialtyMaterialTrackHelper.CollectionPoint(
                    3, NodKraiExploreSpawnHelper.specialtyGroupId(id), id, pos, layer);
            assertEquals(layer, SpecialtyMaterialTrackHelper.collectionCircle(point).getMapLayerId());
            assertEquals(8f, SpecialtyMaterialTrackHelper.collectionCircle(point).getRadius());
            assertTrue(NodKraiExploreSpawnHelper.nearGroundSite(ep, pos.clone().setX(pos.getX() + 8)));
            assertFalse(NodKraiExploreSpawnHelper.nearGroundSite(ep, pos.clone().setX(pos.getX() + 8.1f)));
        }
        assertEquals(java.util.Map.of(101273, 79, 101274, 75), counts);
        assertEquals(java.util.Map.of(0, 60, 2901, 61, 3302, 19, 3303, 14), layers);
    }

    @Test
    void aCloserGroundSampleCorrectsWormwoodOnTheSlopeWithoutFollowingThePlayer() {
        var site = new Position(10182.25f, 175f, 3959.125f);
        var approach = new Position(10177.7f, 169.7f, 3963.2f);
        var closer = new Position(10184.7f, 171.4f, 3961.1f);
        double first = NodKraiExploreSpawnHelper.groundDistance(site, approach);
        double next = NodKraiExploreSpawnHelper.groundDistance(site, closer);
        assertTrue(NodKraiExploreSpawnHelper.improveGroundHeight(first, next, -1.7f));
        assertFalse(NodKraiExploreSpawnHelper.improveGroundHeight(next, first, 1.7f));
        assertFalse(NodKraiExploreSpawnHelper.improveGroundHeight(next, next, 2f));
        assertFalse(NodKraiExploreSpawnHelper.improveGroundHeight(next, 1, 0.1f));
        assertTrue(NodKraiExploreSpawnHelper.improveGroundHeight(next, 1, 0.5f));
    }

    @Test
    void southernSitesOnlySampleGroundedMotion() {
        assertTrue(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_DASH_BEFORE_SHAKE));
        assertTrue(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_RUN));
        assertTrue(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_STANDBY));
        assertFalse(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_FLY));
        assertFalse(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_DROP));
        assertFalse(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_CLIMB));
        assertFalse(NodKraiExploreSpawnHelper.grounded(MotionState.MotionState_MOTION_JUMP));
    }

}
