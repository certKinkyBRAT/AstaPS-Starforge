package emu.grasscutter.command.commands;

import emu.grasscutter.command.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.reputation.ReputationBoard;
import emu.grasscutter.game.world.Position;
import picocli.CommandLine;

@Command(
        label = "reputation",
        aliases = {"rep"},
        targetRequirement = Command.TargetRequirement.PLAYER)
public final class ReputationCommand implements CommandHandler {
    @Override
    public CommandLine createCommandLine(Player sender, Player target) {
        // In-game commands always act on their sender. A console request needs an online target.
        return new CommandLine(new Args(sender == null && target != null && target.isOnline()
                ? target : sender));
    }

    @CommandLine.Command(name = "reputation")
    private static class Args implements Runnable {
        private final Player player;

        Args(Player player) {
            this.player = player;
        }

        @CommandLine.Parameters(index = "0", arity = "0..1", defaultValue = "help")
        String action;

        @CommandLine.Parameters(index = "1", arity = "0..1", defaultValue = "0")
        int region;

        @CommandLine.Parameters(index = "2", arity = "0..1", defaultValue = "1")
        int slot;

        private void say(String text) {
            CommandHandler.sendMessage(player, text);
        }

        @Override
        public void run() {
            if (player == null) return;
            var rep = player.getReputation();
            rep.refresh();
            var board = ReputationBoard.get(region);
            boolean success;
            switch (action) {
                case "list" -> {
                    var lines = new java.util.ArrayList<String>();
                    for (var b : ReputationBoard.all()) {
                        lines.add(b.id() + "  " + rep.status(b));
                        if (lines.size() == 4) {
                            say(String.join("\n", lines));
                            lines.clear();
                        }
                    }
                    lines.add("6  Natlan • claim one bonus per maxed tribe");
                    say(String.join("\n", lines));
                    return;
                }
                case "request" -> success = rep.startRequest(board, slot);
                case "bounty" -> success = rep.startBounty(board, slot);
                case "deliver" -> success = region == 0 ? rep.deliver() : rep.deliver(board, slot);
                case "collect" -> success = rep.collect();
                case "cancel" -> success = region == 0 ? rep.cancel(false) : rep.cancelRequest(board, slot);
                case "abandon" -> success = rep.cancel(true);
                case "quests" -> {
                    int points = rep.claimAvailableQuests(board);
                    say(points > 0 ? "+" + points + "  " + rep.status(board)
                            : "No unclaimed quest EXP for this city.");
                    return;
                }
                case "claim" -> {
                    var items = rep.claim(region, slot);
                    say(
                            items.isEmpty()
                                    ? "Rank locked, already claimed or inventory full."
                                    : "Claimed rank " + slot + " for region " + region + ".");
                    return;
                }
                case "travel" -> {
                    var active = rep.bountyBoard();
                    if (active == null
                            || player.getWorld().getHost() != player
                            || player.getSceneId() != 3)
                        say("Accept a bounty and enter your own overworld first.");
                    else {
                        var pos = new Position(active.site());
                        pos.setY(pos.getY() + 2);
                        player.getWorld().transferPlayerToScene(player, 3, pos);
                    }
                    return;
                }
                default -> {
                    say(
                            "/rep list shows region IDs. Use /rep request ID SLOT then /rep deliver ID SLOT, or /rep bounty ID 1-3 then /rep travel. /rep claim ID RANK collects rewards. /rep quests ID claims all completed city quests.");
                    say(
                            "/rep cancel ID SLOT ends one request. /rep abandon ends a bounty. /rep collect retries a bounty payout.");
                    say(rep.instructions());
                    return;
                }
            }
            if (!success)
                say(
                        "Check your active job, materials, slot (1–3) and weekly limit. Each slot pays once per week.");
            say(rep.instructions());
        }
    }
}
