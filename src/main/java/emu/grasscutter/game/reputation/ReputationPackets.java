package emu.grasscutter.game.reputation;

import static emu.grasscutter.game.reputation.ReputationBoard.*;
import static emu.grasscutter.utils.ProtoWire.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.io.ByteArrayOutputStream;
import java.util.*;

/** OSRELWin 7.2 layouts. Several request names are absent from the local protocol export. */
public final class ReputationPackets {
    private ReputationPackets() {}

    private static final int[] NPC = {0, 1663, 2457, 3098, 4070, 5042};

    static int coordinator(int city) {
        return city > 0 && city < NPC.length ? NPC[city] : 0;
    }

    private static ByteArrayOutputStream fields(int... pairs) {
        var out = new ByteArrayOutputStream();
        for (int i = 0; i < pairs.length; i += 2) writeUint32(out, pairs[i], pairs[i + 1]);
        return out;
    }

    private static void send(Player p, int op, byte[] header, ByteArrayOutputStream out) {
        var packet = new BasePacket(op);
        if (header != null && header.length != 0) packet.setHeader(header);
        packet.setData(out.toByteArray());
        p.sendPacket(packet);
    }

    private static int number(Map<Integer, List<Object>> data, int field) {
        var values = data.get(field);
        return values != null
                        && values.size() == 1
                        && values.get(0) instanceof Long n
                        && n > 0
                        && n <= Integer.MAX_VALUE
                ? n.intValue()
                : 0;
    }

    public static void notifyLevels(Player player) {
        var out = fields();
        for (int id = 1; id <= 5; id++)
            writeBytes(out, 1, fields(5, id, 13, player.getReputation().level(id)).toByteArray());
        send(player, PacketOpcodes.CityReputationDataNotify, null, out);
    }

    static void changed(Player player, Board board, int previous) {
        int level = player.getReputation().level(board.id());
        if (level > previous) {
            send(
                    player,
                    PacketOpcodes.CityReputationLevelupNotify,
                    null,
                    fields(3, board.id(), 13, level));
            notifyLevels(player);
            player.getProgressManager().tryUnlockOpenStates();
        }
    }

    public static void map(Player player, byte[] header) {
        var out = fields();
        var rep = player.getReputation();
        var unclaimed = new ArrayList<Integer>();
        for (int id = 1; id <= 5; id++)
            for (int l = 1; l <= rep.level(id); l++)
                if (!rep.claimed(id, l)) {
                    unclaimed.add(id);
                    break;
                }
        if (!unclaimed.isEmpty()) {
            var row = fields(6, 1);
            writePackedUint32(row, 5, unclaimed);
            writeBytes(out, 1, row.toByteArray());
        }
        send(player, PacketOpcodes.GetCityReputationMapInfoRsp, header, out);
    }

    public static void claim(Player player, byte[] header, byte[] payload) {
        var req = parse(payload);
        int id = number(req, 12), level = number(req, 15);
        var out = fields(11, id, 1, level);
        var items =
                id >= 1 && id <= 5 && req.size() == 2
                        ? player.getReputation().claim(id, level)
                        : List.<emu.grasscutter.data.common.ItemParamData>of();
        if (items.isEmpty()) writeUint32(out, 12, 1);
        for (var item : items)
            writeBytes(out, 10, fields(1, item.getId(), 2, item.getCount()).toByteArray());
        send(player, PacketOpcodes.TakeCityReputationLevelRewardRsp, header, out);
    }

    public static void claimQuests(Player player, byte[] header, byte[] payload) {
        var req = parse(payload);
        int id = number(req, 15);
        var ids = asUint32List(req.get(14));
        var city = get(id);
        int points = req.size() == 2 ? player.getReputation().claimQuests(city, ids) : 0;
        int failure = ids.stream().anyMatch(player.getReputation()::questClaimed)
                ? Retcode.RET_CITY_REPUTATION_PARENT_QUEST_TAKEN_VALUE
                : Retcode.RET_CITY_REPUTATION_PARENT_QUEST_UNFINISH_VALUE;
        var out = fields(6, id, 11, points > 0 ? 0 : failure);
        if (points > 0) {
            writePackedUint32(out, 13, ids);
            writeBytes(out, 5, fields(1, city.token(), 2, points).toByteArray());
        }
        send(player, PacketOpcodes.TakeCityReputationParentQuestRsp, header, out);
    }

    public static void talk(Player p, int talkId) {
        var data = GameData.getTalkConfigDataMap().get(talkId);
        if (data == null || data.getNpcId() == null) return;
        for (int city = 1; city <= 5; city++)
            if (data.getNpcId().contains(NPC[city])) {
                p.getReputation().contact(city);
                return;
            }
    }

    static byte[] info(Reputation rep, Board b) {
        var rank = rep.rank(b);
        var info =
                fields(12, rank.level(), 6, rank.exp(), 2, rep.acceptedCount(), 4, rep.nextReset());
        var taken = new ArrayList<Integer>();
        for (int l = 1; l <= rank.level(); l++) if (rep.claimed(b.id(), l)) taken.add(l);
        writePackedUint32(info, 5, taken);
        // The menu reads all four nested sections on initial render, even at rank 1.
        var completed = rep.completedQuests(b);
        var quests = fields(2, 1);
        writePackedUint32(quests, 6, completed);
        writePackedUint32(quests, 8, completed.stream().filter(rep::questClaimed).toList());
        writeBytes(info, 10, quests.toByteArray());
        // No city exploration counter is persisted yet. Don't invent progress or rewards.
        writeBytes(info, 8, fields(10, 1).toByteArray());
        var requests = fields(9, 1);
        for (int i = 0; i < 3; i++) {
            var job = b.requests().get(i);
            boolean done = rep.done(b, i + 1);
            var row =
                    fields(
                            11,
                            job.id(),
                            12,
                            done || rep.accepted(b, i + 1) ? job.quest() : 0,
                            5,
                            done ? 1 : 0);
            writeBytes(requests, 3, row.toByteArray());
        }
        writeBytes(info, 7, requests.toByteArray());
        writeBytes(info, 13, fields(15, 1, 7, rep.bountyCount()).toByteArray());
        return info.toByteArray();
    }

    private static byte[] pair(Hunt job) {
        return fields(3, job.config(), 4, job.refresh()).toByteArray();
    }

    // OSRELWin 7.2 HuntingOngoingNotify carries the active pair even before the
    // timed search begins. The five city boards go directly to the final encounter.
    static void track(Player player, Board board, Hunt hunt, int deadline) {
        boolean started = deadline != 0;
        var out = fields(7, started ? 1 : 0, 9, started ? 1 : 0, 3, deadline);
        writeBytes(out, 14, pair(hunt));
        writeBytes(out, 6, (started ? board.site() : board.area().center()).toProto().toByteArray());
        send(player, PacketOpcodes.HuntingOngoingNotify, null, out);
    }

    static void startHunt(Player player, Board board, Hunt hunt, int deadline) {
        var out = fields(1, deadline, 5, 1);
        writeBytes(out, 4, pair(hunt));
        writeBytes(out, 7, board.site().toProto().toByteArray());
        send(player, PacketOpcodes.HuntingStartNotify, null, out);
    }

    static void finishHunt(Player player, Hunt hunt, boolean success) {
        var out = fields();
        writeBytes(out, success ? 4 : 7, pair(hunt));
        send(player, success ? PacketOpcodes.HuntingSuccessNotify : PacketOpcodes.HuntingFailNotify, null, out);
    }

    static void stopHunt(Player player, Hunt hunt, byte[] header) {
        var out = fields();
        writeBytes(out, 7, pair(hunt));
        send(player, PacketOpcodes.HuntingGiveUpRsp, header, out);
    }

    // The client sends both reads on menu entry. They can arrive in either order.
    public static void list(Player player, byte[] header, byte[] payload, boolean hunts) {
        var b = get(number(parse(payload), hunts ? 10 : 4));
        if (b == null || !b.city()) {
            int op = hunts ? PacketOpcodes.GetCityHuntingOfferRsp : PacketOpcodes.GetCityReputationInfoRsp;
            send(player, op, header, fields(hunts ? 3 : 5, 1));
            return;
        }
        var rep = player.getReputation();
        rep.refresh();
        if (!hunts) {
            var out = fields(8, b.id());
            writeBytes(out, 12, info(rep, b));
            send(player, PacketOpcodes.GetCityReputationInfoRsp, header, out);
            return;
        }
        synchronized (rep) {
            offers(player, header, b, rep);
            rep.syncBounty();
        }
    }

    static void offers(Player player, byte[] header, Board b, Reputation rep) {
        b = rep.offersFor(b);
        var out = fields(4, b.id(), 11, rep.bountyCount(), 14, rep.nextReset());
        for (int i = 0; i < 3; i++) {
            var job = b.hunts().get(i);
            boolean selected = b.equals(rep.bountyBoard()) && job.equals(rep.hunt());
            boolean active = selected && rep.value("jobDefeated") == 0;
            var row = fields(14, b.id(), 12, active ? 1 : selected ? 3 : 2);
            writeBytes(row, 1, pair(job));
            writeBytes(out, 9, row.toByteArray());
            if (active) writeBytes(out, 2, pair(job));
        }
        send(player, PacketOpcodes.GetCityHuntingOfferRsp, header, out);
    }

    private static boolean matches(List<Object> value, Hunt job) {
        if (job == null
                || value == null
                || value.size() != 1
                || !(value.getFirst() instanceof byte[] bytes)) return false;
        var pair = parse(bytes);
        return pair.size() == 2
                && number(pair, 3) == job.config()
                && number(pair, 4) == job.refresh();
    }

    public static void request(Player player, byte[] header, byte[] payload, boolean cancel) {
        var req = parse(payload);
        int city = number(req, cancel ? 15 : 4);
        int id = number(req, cancel ? 11 : 15);
        var board = get(city);
        var rep = player.getReputation();
        int code = Retcode.RET_NOT_FOUND_CONFIG_VALUE;
        if (board != null && board.city()) {
            for (int slot = 1; slot <= board.requests().size(); slot++) {
                if (board.requests().get(slot - 1).id() != id) continue;
                synchronized (rep) {
                    rep.refresh();
                    if (rep.done(board, slot))
                        code = Retcode.RET_CITY_REPUTATION_TAKEN_REQUEST_REWARD_VALUE;
                    else if (cancel)
                        code = rep.cancelRequest(board, slot)
                                ? 0 : Retcode.RET_CITY_REPUTATION_NOT_ACCEPT_REQUEST_VALUE;
                    else if (rep.accepted(board, slot))
                        code = Retcode.RET_CITY_REPUTATION_ACCEPT_REQUEST_VALUE;
                    else if (!rep.atBoard(city))
                        code = Retcode.RET_CITY_REPUTATION_ENTRANCE_NOT_OPEN_VALUE;
                    else
                        code = rep.startRequest(board, slot)
                                ? 0 : Retcode.RET_CITY_REPUTATION_ACCEPT_REQUEST_LIMIT_VALUE;
                }
                break;
            }
        }
        if (cancel)
            send(player, PacketOpcodes.CancelCityReputationRequestRsp, header,
                    fields(6, id, 2, city, 11, code));
        else
            send(player, PacketOpcodes.AcceptCityReputationRequestRsp, header,
                    fields(7, id, 5, city, 11, code));
    }

    public static boolean handle(Player player, int op, byte[] header, byte[] payload) {
        boolean claim = op == PacketOpcodes.GetHuntingOfferRewardReq;
        if (op != PacketOpcodes.TakeHuntingOfferReq
                && !claim
                && op != PacketOpcodes.HuntingGiveUpReq) return false;
        if (payload == null || payload.length > 48) return false;
        try {
            var req = parse(payload);
            var rep = player.getReputation();
            if (op == PacketOpcodes.HuntingGiveUpReq) {
                var job = rep.hunt();
                if (!matches(req.get(3), job)) return false;
                if (rep.abandonBounty(job, header)) return true;
                send(player, PacketOpcodes.HuntingGiveUpRsp, header,
                        fields(11, Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE));
                return true;
            }
            if (req.size() != 2) return false;
            synchronized (rep) {
                int city = number(req, claim ? 7 : 1);
                if (city < 1 || city > 5) return false;
                rep.refresh();
                var b = rep.offersFor(get(city));
                for (int i = 0; i < 3; i++) {
                    var job = b.hunts().get(i);
                    if (!matches(req.get(claim ? 6 : 4), job)) continue;
                    if (claim) {
                        int code = Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE;
                        if (b.equals(rep.bountyBoard()) && job.equals(rep.hunt())
                                && rep.value("jobDefeated") != 0) {
                            code = rep.collect() ? 0 : Retcode.RET_ITEM_EXCEED_LIMIT_VALUE;
                        }
                        var out = fields(5, city, 2, code);
                        writeBytes(out, 4, pair(job));
                        send(player, PacketOpcodes.GetHuntingOfferRewardRsp, header, out);
                        offers(player, null, b, rep);
                    } else {
                        boolean ok = rep.acceptBounty(b, i + 1);
                        int error = rep.bountyCount() >= 3
                                ? Retcode.RET_HUNTING_ALREADY_FINISH_OFFER_LIMIT_VALUE
                                : Retcode.RET_HUNTING_HAS_UNFINISHED_OFFER_VALUE;
                        var out = fields(8, city, 3, ok ? 0 : error);
                        writeBytes(out, 9, pair(job));
                        send(player, PacketOpcodes.TakeHuntingOfferRsp, header, out);
                        if (ok) rep.syncBounty();
                    }
                    return true;
                }
                // A delayed button press can refer to the board before a successful claim.
                // Acknowledge it without applying it to the new offer at the same difficulty.
                var stale = req.get(claim ? 6 : 4);
                var previous = java.util.stream.IntStream.range(0, 3)
                        .mapToObj(round -> rotation(city, round))
                        .flatMap(board -> board.hunts().stream())
                        .filter(job -> matches(stale, job))
                        .findFirst();
                if (previous.isEmpty()) return false;
                var out = fields(claim ? 5 : 8, city, claim ? 2 : 3,
                        Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE);
                writeBytes(out, claim ? 4 : 9, pair(previous.get()));
                send(player, claim ? PacketOpcodes.GetHuntingOfferRewardRsp
                        : PacketOpcodes.TakeHuntingOfferRsp, header, out);
                offers(player, null, b, rep);
                return true;
            }
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
