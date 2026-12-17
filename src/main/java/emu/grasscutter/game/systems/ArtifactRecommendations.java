package emu.grasscutter.game.systems;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.EquipType;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.GameplayRecommendationReliquaryEntryOuterClass.GameplayRecommendationReliquaryEntry;
import emu.grasscutter.net.proto.OJKKNONHONDOuterClass.OJKKNONHOND;
import emu.grasscutter.net.proto.GameplayRecommendationElementReliquaryResponseOuterClass.GameplayRecommendationElementReliquaryResponse;
import emu.grasscutter.net.proto.GameplayRecommendationElementReliquarySetResponse._GameplayRecommendationElementReliquarySetResponse;
import emu.grasscutter.net.proto.GameplayRecommendationReliquaryMainPropDataOuterClass.GameplayRecommendationReliquaryMainPropData;
import emu.grasscutter.net.proto.GameplayRecommendationReliquaryResponseOuterClass.GameplayRecommendationReliquaryResponse;
import emu.grasscutter.net.proto.GameplayRecommendationReliquarySetResponse._GameplayRecommendationReliquarySetResponse;
import emu.grasscutter.net.proto.GetGameplayRecommendationReqOuterClass.GetGameplayRecommendationReq;
import emu.grasscutter.net.proto.GetGameplayRecommendationRspOuterClass.GetGameplayRecommendationRsp;
import emu.grasscutter.net.proto.FNPNKNGFGFNOuterClass.FNPNKNGFGFN;
import emu.grasscutter.net.proto.GetReliquaryRecommendationRspOuterClass.GetReliquaryRecommendationRsp;
import emu.grasscutter.net.proto.GetReliquaryRecommendationReqOuterClass.GetReliquaryRecommendationReq;
import emu.grasscutter.utils.JsonUtils;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class ArtifactRecommendations {
    private static final String PROFILE_RESOURCE = "/ArtifactRecommendationProfiles.json";

    private ArtifactRecommendations() {}

    private static final class Profiles {
        private static final Map<Key, Profile> BY_AVATAR = load();

        private static Map<Key, Profile> load() {
            var profiles = new HashMap<Key, Profile>();
            try {
                for (var row : ReliquaryConfig.rows("AvatarRecommendDataExcelConfigData")) {
                    var profile = JsonUtils.decode(row, Profile.class);
                    profiles.put(profile.key(), profile);
                }
            } catch (RuntimeException e) {
                Grasscutter.getLogger().warn("Unable to load resource-pack artifact recommendations", e);
            }
            // Bundled profiles can replace an older recommendation in the installed resources.
            try (var input = ArtifactRecommendations.class.getResourceAsStream(PROFILE_RESOURCE)) {
                if (input != null) {
                    var reader = new InputStreamReader(input, StandardCharsets.UTF_8);
                    for (var profile : JsonUtils.loadToList(reader, Profile.class)) {
                        profiles.put(profile.key(), profile);
                    }
                }
            } catch (IOException | RuntimeException e) {
                Grasscutter.getLogger().warn("Unable to load bundled artifact recommendations", e);
            }
            return Map.copyOf(profiles);
        }
    }

    private static Profile find(int avatarId, int elementType) {
        var profile = Profiles.BY_AVATAR.get(new Key(avatarId, elementType));
        return profile != null ? profile : Profiles.BY_AVATAR.get(new Key(avatarId, 0));
    }

    static GetReliquaryRecommendationRsp batch(GetReliquaryRecommendationReq req, int avatarElement) {
        int element = req.getElementType();
        var response = GetReliquaryRecommendationRsp.newBuilder().setAvatarId(req.getAvatarId()).setElementType(element);
        var profile = find(req.getAvatarId(), element == 0 ? avatarElement : element);
        if (profile == null) return response.build();

        var sets = profile.setData();
        if (element == 0) {
            response.setReliquarySet(
                    _GameplayRecommendationReliquarySetResponse.newBuilder()
                            .addAllReliquaryDataList(sets));
        } else {
            response.setElementReliquarySet(
                    _GameplayRecommendationElementReliquarySetResponse.newBuilder()
                            .setElementType(element)
                            .addAllReliquaryDataList(sets));
        }
        for (int slot = EquipType.EQUIP_BRACER.getValue();
                slot <= EquipType.EQUIP_DRESS.getValue();
                slot++) {
            if (element == 0) {
                response.addReliquaryList(slotData(profile, slot));
            } else {
                response.addElementReliquaryList(elementSlotData(profile, slot, element));
            }
        }
        return response.build();
    }

    /** Returns null for requests outside artifact recommendations. */
    static GetGameplayRecommendationRsp gameplay(GetGameplayRecommendationReq req, int avatarElement) {
        int avatarId = req.getAvatarId();
        var response = GetGameplayRecommendationRsp.newBuilder().setAvatarId(avatarId).setType(req.getType());
        switch (req.getDetailCase()) {
            case RELIQUARYREQUEST -> {
                int slot = req.getReliquaryRequest().getEquipType();
                var profile = find(avatarId, avatarElement);
                response.setReliquaryResponse(slotData(profile, slot));
            }
            case ELEMENTRELIQUARYREQUEST -> {
                var detail = req.getElementReliquaryRequest();
                int slot = detail.getEquipType();
                int element = detail.getElementType();
                var profile = find(avatarId, element);
                response.setElementReliquaryResponse(elementSlotData(profile, slot, element));
            }
            case RELIQUARYSETREQUEST -> {
                var profile = find(avatarId, avatarElement);
                response.setReliquarySetResponse(_GameplayRecommendationReliquarySetResponse.newBuilder()
                        .addAllReliquaryDataList(profile == null ? List.of() : profile.setData()));
            }
            case ELEMENTRELIQUARYSETREQUEST -> {
                int element = req.getElementReliquarySetRequest().getElementType();
                var profile = find(avatarId, element);
                response.setElementReliquarySetResponse(_GameplayRecommendationElementReliquarySetResponse.newBuilder()
                        .setElementType(element)
                        .addAllReliquaryDataList(profile == null ? List.of() : profile.setData()));
            }
            default -> {
                return null;
            }
        }
        return response.build();
    }

    private static GameplayRecommendationReliquaryResponse.Builder slotData(Profile profile, int slot) {
        var data = GameplayRecommendationReliquaryResponse.newBuilder().setEquipType(slot);
        if (profile != null) {
            data.addAllMainPropDataList(profile.mainProps(slot))
                    .addAllILGHFHIGLGO(profile.minorProps());
        }
        return data;
    }

    private static GameplayRecommendationElementReliquaryResponse.Builder elementSlotData(
            Profile profile, int slot, int element) {
        var data = GameplayRecommendationElementReliquaryResponse.newBuilder()
                .setEquipType(slot)
                .setElementType(element);
        if (profile != null) {
            data.addAllMainPropDataList(profile.mainProps(slot))
                    .addAllILGHFHIGLGO(profile.minorProps());
        }
        return data;
    }

    private record Key(int avatarId, int elementType) {}

    private record Profile(
            int avatarId,
            ElementType elementType,
            @SerializedName(value = "sets", alternate = "FKNCPGFLIGE") List<List<Integer>> sets,
            @SerializedName(value = "sands", alternate = "MMNEKPNJALP") List<Integer> sands,
            @SerializedName(value = "goblet", alternate = "LGPELOLNALF") List<Integer> goblet,
            @SerializedName(value = "circlet", alternate = "CNBODFEGNHI") List<Integer> circlet,
            @SerializedName(value = "minor", alternate = "KKJJGEEEHMB") List<Integer> minor) {
        Key key() {
            return new Key(avatarId, elementType == null ? 0 : elementType.getValue());
        }

        private List<Integer> mainStatTypes(EquipType slot) {
            return switch (slot) {
                case EQUIP_BRACER -> List.of(FightProperty.FIGHT_PROP_HP.getId());
                case EQUIP_NECKLACE -> List.of(FightProperty.FIGHT_PROP_ATTACK.getId());
                case EQUIP_SHOES -> sands;
                case EQUIP_RING -> goblet;
                case EQUIP_DRESS -> circlet;
                default -> List.of();
            };
        }

        List<GameplayRecommendationReliquaryMainPropData> mainProps(int slot) {
            var props = mainStatTypes(EquipType.getTypeByValue(slot));
            if (props == null || props.isEmpty()) return List.of();
            int depot = switch (EquipType.getTypeByValue(slot)) {
                case EQUIP_BRACER -> 4000;
                case EQUIP_NECKLACE -> 2000;
                case EQUIP_SHOES -> 1000;
                case EQUIP_RING -> 5000;
                case EQUIP_DRESS -> 3000;
                default -> 0;
            };
            var available = GameData.getReliquaryMainPropDataMap().values().stream()
                    .filter(stat -> stat.getPropDepotId() == depot && stat.getWeight() > 0)
                    .toList();
            var ids = props.stream().filter(Objects::nonNull)
                    .map(id -> available.stream()
                            .filter(stat -> stat.getFightProp() != null && stat.getFightProp().getId() == id)
                            .mapToInt(stat -> stat.getId())
                            .min().orElse(0))
                    .filter(id -> id != 0)
                    .distinct().toList();
            var result = new ArrayList<GameplayRecommendationReliquaryMainPropData>();
            for (int index = 0; index < ids.size(); index++) {
                result.add(GameplayRecommendationReliquaryMainPropData.newBuilder()
                        .setMainPropId(ids.get(index))
                        .setPermillage(share(ids.size(), index))
                        .build());
            }
            return result;
        }

        private static List<Integer> statTypes(List<Integer> props) {
            if (props == null) return List.of();
            return props.stream().filter(id -> id != null && id > 0).distinct().toList();
        }

        List<FNPNKNGFGFN> minorProps() {
            var ids = statTypes(minor);
            var result = new ArrayList<FNPNKNGFGFN>();
            for (int index = 0; index < ids.size(); index++) {
                result.add(FNPNKNGFGFN.newBuilder()
                        // 7.3 minor entries use tag 8 for weight and tag 12 for FightProperty.
                        // Main entries instead identify a slot-specific reliquary affix.
                        .setPGLKBCEHBBA(share(ids.size(), index))
                        .setPLODDNPCDBK(ids.get(index))
                        .build());
            }
            return result;
        }

        private GameplayRecommendationReliquaryEntry.Builder quickConfiguration() {
            // The 7.3 set response shares CLHDKJDOKKO and PHMHEEDPKEP with
            // ReliquaryWearCustomData (main and append FightProperty types).
            // The separate slot recommendation packets use main affix IDs instead.
            var data = GameplayRecommendationReliquaryEntry.newBuilder().addAllPHMHEEDPKEP(statTypes(minor));
            var main = new LinkedHashSet<Integer>();
            for (var slot : List.of(EquipType.EQUIP_SHOES, EquipType.EQUIP_RING, EquipType.EQUIP_DRESS)) {
                var types = statTypes(mainStatTypes(slot));
                if (types.isEmpty()) continue;
                main.addAll(types);
                var weights = OJKKNONHOND.newBuilder();
                for (int i = 0; i < types.size(); i++) {
                    weights.putMKMMKOKBLMM(types.get(i), share(types.size(), i));
                }
                data.putDOLAENLOPFM(slot.getValue(), weights.build());
            }
            return data.addAllCLHDKJDOKKO(main);
        }

        List<GameplayRecommendationReliquaryEntry> setData() {
            if (sets == null) return List.of();
            var groups = sets.stream()
                    .filter(Objects::nonNull)
                    .map(group -> group.stream().filter(Objects::nonNull).distinct().toList())
                    .filter(group -> group.size() >= 1 && group.size() <= 2)
                    .filter(group -> group.stream().allMatch(GameData.getReliquarySetDataMap()::containsKey))
                    .distinct()
                    .toList();
            var result = new ArrayList<GameplayRecommendationReliquaryEntry>();
            for (int index = 0; index < groups.size(); index++) {
                var group = groups.get(index);
                var data = quickConfiguration().setPermillage(share(groups.size(), index));
                int pieces = 4 / group.size();
                for (int id : group) {
                    data.putEMDMGGHCPPH(id, pieces);
                }
                result.add(data.build());
            }
            return result;
        }

        // Give the first choice the most weight, even in unordered Fast Equip maps.
        // Difference of cumulative shares keeps the total exactly 1000 after rounding.
        private static int share(int total, int index) {
            int rank = total - index;
            int denominator = total * (total + 1);
            return 1000 * rank * (rank + 1) / denominator
                    - 1000 * rank * (rank - 1) / denominator;
        }
    }
}
