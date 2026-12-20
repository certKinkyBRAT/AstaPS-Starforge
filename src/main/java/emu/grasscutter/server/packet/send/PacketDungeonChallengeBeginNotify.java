package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.TurningPointDefense;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DungeonChallengeBeginNotifyOuterClass.DungeonChallengeBeginNotify;

public class PacketDungeonChallengeBeginNotify extends BasePacket {

    public PacketDungeonChallengeBeginNotify(WorldChallenge challenge) {
        super(PacketOpcodes.DungeonChallengeBeginNotify, true);

        DungeonChallengeBeginNotify proto =
                DungeonChallengeBeginNotify.newBuilder()
                        .setChallengeId(challenge.getChallengeId())
                        .setChallengeIndex(challenge.getChallengeIndex())
                        .setFatherIndex(TurningPointDefense.isBallistaChallenge(challenge)
                                ? TurningPointDefense.INDEX : 0)
                        .setGroupId(challenge.getGroup().id)
                        .addAllParamList(challenge.getParamList())
                        .build();

        this.setData(proto);
    }
}
