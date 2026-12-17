package emu.grasscutter.game.reputation;

import static emu.grasscutter.game.reputation.ReputationBoard.*;
import static emu.grasscutter.utils.ProtoWire.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.io.ByteArrayOutputStream;
import java.util.*;

/** 7.3 city and hunting fields. Unbound request handlers stay local until their command IDs are known. */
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
            writeBytes(out, 3, fields(11, id, 1, player.getReputation().level(id)).toByteArray());
        send(player, PacketOpcodes.CityReputationDataNotify, null, out);
    }

    static void changed(Player player, Board board, int previous) {
        int level = player.getReputation().level(board.id());
        if (level > previous) {
            send(
                    player,
                    PacketOpcodes.CityReputationLevelupNotify,
                    null,
                    fields(14, board.id(), 13, level));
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
            var row = fields(10, 1);
            writePackedUint32(row, 4, unclaimed);
            writeBytes(out, 4, row.toByteArray());
        }
        send(player, PacketOpcodes.GetCityReputationMapInfoRsp, header, out);
    }

    public static void claim(Player player, byte[] header, byte[] payload) {
        var req = parse(payload);
        int id = number(req, 3), level = number(req, 7);
        var out = fields(12, id, 14, level);
        var items =
                id >= 1 && id <= 5 && req.size() == 2
                        ? player.getReputation().claim(id, level)
                        : List.<emu.grasscutter.data.common.ItemParamData>of();
        if (items.isEmpty()) writeUint32(out, 4, 1);
        for (var item : items)
            writeBytes(out, 13, fields(1, item.getId(), 2, item.getCount()).toByteArray());
        send(player, PacketOpcodes.TakeCityReputationLevelRewardRsp, header, out);
    }

    public static void claimQuests(Player player, byte[] header, byte[] payload) {
        var req = parse(payload);
        int id = number(req, 4);
        var ids = asUint32List(req.get(5));
        var city = get(id);
        int points = req.size() == 2 ? player.getReputation().claimQuests(city, ids) : 0;
        int failure = ids.stream().anyMatch(player.getReputation()::questClaimed)
                ? Retcode.RET_CITY_REPUTATION_PARENT_QUEST_TAKEN_VALUE
                : Retcode.RET_CITY_REPUTATION_PARENT_QUEST_UNFINISH_VALUE;
        var out = fields(11, id, 4, points > 0 ? 0 : failure);
        if (points > 0) {
            writePackedUint32(out, 1, ids);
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
                fields(8, rank.level(), 10, rank.exp(), 5, rep.acceptedCount(), 4, rep.nextReset());
        var taken = new ArrayList<Integer>();
        for (int l = 1; l <= rank.level(); l++) if (rep.claimed(b.id(), l)) taken.add(l);
        writePackedUint32(info, 14, taken);
        // The menu reads all four nested sections on initial render, even at rank 1.
        var completed = rep.completedQuests(b);
        var quests = fields(8, 1);
        writePackedUint32(quests, 2, completed);
        writePackedUint32(quests, 12, completed.stream().filter(rep::questClaimed).toList());
        writeBytes(info, 6, quests.toByteArray());
        // No city exploration counter is persisted yet. Don't invent progress or rewards.
        writeBytes(info, 13, fields(11, 1).toByteArray());
        var requests = fields(14, 1);
        for (int i = 0; i < 3; i++) {
            var job = b.requests().get(i);
            boolean done = rep.done(b, i + 1);
            var row =
                    fields(
                            7,
                            job.id(),
                            2,
                            done || rep.accepted(b, i + 1) ? job.quest() : 0,
                            10,
                            done ? 1 : 0);
            writeBytes(requests, 13, row.toByteArray());
        }
        writeBytes(info, 11, requests.toByteArray());
        writeBytes(info, 3, fields(6, 1, 1, rep.bountyCount()).toByteArray());
        return info.toByteArray();
    }

    private static byte[] pair(Hunt job) {
        return fields(12, job.config(), 4, job.refresh()).toByteArray();
    }

    // HuntingOngoingNotify carries the active pair even before the
    // timed search begins. The five city boards go directly to the final encounter.
    static void track(Player player, Board board, Hunt hunt, int deadline) {
        boolean started = deadline != 0;
        var out = fields(3, started ? 1 : 0, 4, started ? 1 : 0, 1, deadline);
        writeBytes(out, 11, pair(hunt));
        writeBytes(out, 5, (started ? board.site() : board.area().center()).toProto().toByteArray());
        send(player, PacketOpcodes.HuntingOngoingNotify, null, out);
    }

    static void startHunt(Player player, Board board, Hunt hunt, int deadline) {
        var out = fields(8, deadline, 13, 1);
        writeBytes(out, 9, pair(hunt));
        writeBytes(out, 7, board.site().toProto().toByteArray());
        send(player, PacketOpcodes.HuntingStartNotify, null, out);
    }

    static void finishHunt(Player player, Hunt hunt, boolean success) {
        var out = fields();
        writeBytes(out, success ? 8 : 3, pair(hunt));
        send(player, success ? PacketOpcodes.HuntingSuccessNotify : PacketOpcodes.HuntingFailNotify, null, out);
    }

    static void stopHunt(Player player, Hunt hunt, byte[] header) {
        var out = fields();
        writeBytes(out, 15, pair(hunt));
        send(player, PacketOpcodes.HuntingGiveUpRsp, header, out);
    }

    // The client sends both reads on menu entry. They can arrive in either order.
    public static void list(Player player, byte[] header, byte[] payload, boolean hunts) {
        var b = get(number(parse(payload), 10));
        if (b == null || !b.city()) {
            int op = hunts ? PacketOpcodes.GetCityHuntingOfferRsp : PacketOpcodes.GetCityReputationInfoRsp;
            send(player, op, header, fields(hunts ? 4 : 11, 1));
            return;
        }
        var rep = player.getReputation();
        rep.refresh();
        if (!hunts) {
            var out = fields(5, b.id());
            writeBytes(out, 4, info(rep, b));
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
        var out = fields(14, b.id(), 13, rep.bountyCount(), 8, rep.nextReset());
        for (int i = 0; i < 3; i++) {
            var job = b.hunts().get(i);
            boolean selected = b.equals(rep.bountyBoard()) && job.equals(rep.hunt());
            boolean active = selected && rep.value("jobDefeated") == 0;
            var row = fields(7, b.id(), 14, active ? 1 : selected ? 3 : 2);
            writeBytes(row, 9, pair(job));
            writeBytes(out, 5, row.toByteArray());
            if (active) writeBytes(out, 11, pair(job));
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
                && number(pair, 12) == job.config()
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
                if (!matches(req.get(13), job)) return false;
                if (rep.abandonBounty(job, header)) return true;
                send(player, PacketOpcodes.HuntingGiveUpRsp, header,
                        fields(12, Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE));
                return true;
            }
            if (req.size() != 2) return false;
            synchronized (rep) {
                int city = number(req, claim ? 3 : 12);
                if (city < 1 || city > 5) return false;
                rep.refresh();
                var b = rep.offersFor(get(city));
                for (int i = 0; i < 3; i++) {
                    var job = b.hunts().get(i);
                    if (!matches(req.get(claim ? 1 : 15), job)) continue;
                    if (claim) {
                        int code = Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE;
                        if (b.equals(rep.bountyBoard()) && job.equals(rep.hunt())
                                && rep.value("jobDefeated") != 0) {
                            code = rep.collect() ? 0 : Retcode.RET_ITEM_EXCEED_LIMIT_VALUE;
                        }
                        var out = fields(5, city, 8, code);
                        writeBytes(out, 4, pair(job));
                        send(player, PacketOpcodes.GetHuntingOfferRewardRsp, header, out);
                        offers(player, null, b, rep);
                    } else {
                        boolean ok = rep.acceptBounty(b, i + 1);
                        int error = rep.bountyCount() >= 3
                                ? Retcode.RET_HUNTING_ALREADY_FINISH_OFFER_LIMIT_VALUE
                                : Retcode.RET_HUNTING_HAS_UNFINISHED_OFFER_VALUE;
                        var out = fields(9, city, 5, ok ? 0 : error);
                        writeBytes(out, 8, pair(job));
                        send(player, PacketOpcodes.TakeHuntingOfferRsp, header, out);
                        if (ok) rep.syncBounty();
                    }
                    return true;
                }
                // A delayed button press can refer to the board before a successful claim.
                // Acknowledge it without applying it to the new offer at the same difficulty.
                var stale = req.get(claim ? 1 : 15);
                var previous = java.util.stream.IntStream.range(0, 3)
                        .mapToObj(round -> rotation(city, round))
                        .flatMap(board -> board.hunts().stream())
                        .filter(job -> matches(stale, job))
                        .findFirst();
                if (previous.isEmpty()) return false;
                var out = fields(claim ? 5 : 9, city, claim ? 8 : 5,
                        Retcode.RET_HUNTING_NOT_TAKE_OFFER_VALUE);
                writeBytes(out, claim ? 4 : 8, pair(previous.get()));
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
