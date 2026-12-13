package emu.grasscutter.command.commands;

import emu.grasscutter.command.Command;
import emu.grasscutter.command.CommandHandler;
import emu.grasscutter.command.CommandOutput;
import emu.grasscutter.game.battlepass.BattlePassMobile;
import emu.grasscutter.game.player.Player;
import picocli.CommandLine;

@Command(label = "gnostic", targetRequirement = Command.TargetRequirement.NONE, inlineTarget = false)
public final class GnosticCommand implements CommandHandler {
    @Override
    public CommandLine createCommandLine(Player sender, Player targetPlayer) {
        return new CommandLine(new Pair(sender));
    }

    @CommandLine.Command(name = "gnostic", description = "Link this login to the Battle Pass page.")
    private record Pair(Player sender) implements Runnable {
        @Override public void run() {
            if (sender == null || !sender.isOnline()) {
                CommandOutput.sendMessage(sender, "Use /gnostic in your own game chat.");
                return;
            }
            String code = BattlePassMobile.INSTANCE.issue(sender);
            sender.dropMessage("Battle Pass code  " + code.substring(0, 5) + " " + code.substring(5)
                    + "\nValid for 3 minutes. Keep this private. It allows Primogem purchases.");
        }
    }
}
