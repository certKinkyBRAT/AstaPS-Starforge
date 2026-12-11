package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.TrounceQuickChallenge;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PlayerEnterDungeonReqOuterClass.PlayerEnterDungeonReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketPlayerEnterDungeonRsp;

@Opcodes(PacketOpcodes.PlayerEnterDungeonReq)
public class HandlerPlayerEnterDungeonReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        // Auto template
        PlayerEnterDungeonReq req = PlayerEnterDungeonReq.parseFrom(payload);

        var player = session.getPlayer();
        boolean atEntrance =
                DomainDungeonHelper.canEnterDungeonFromOpenWorld(
                        player, req.getPointId(), req.getDungeonId());
        boolean quickChallenge =
                !atEntrance
                        && TrounceQuickChallenge.canEnterSelectedTier(
                                player, req.getPointId(), req.getDungeonId());
        // A remote run has no arrival door. Quit returns to the recorded origin.
        var success =
                (atEntrance || quickChallenge)
                        && session.getServer()
                                .getDungeonSystem()
                                .enterDungeon(
                                        player,
                                        atEntrance ? req.getPointId() : 0,
                                        req.getDungeonId(),
                                        true);
        session.getPlayer()
                .sendPacket(
                        new PacketPlayerEnterDungeonRsp(
                                req.getPointId(), req.getDungeonId(), success));
    }
}
