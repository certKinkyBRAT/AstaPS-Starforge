package emu.grasscutter.command.commands;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.command.Command;
import emu.grasscutter.command.CommandHandler;
import emu.grasscutter.command.CommandOutput;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.tower.TowerSystem;
import emu.grasscutter.server.http.handlers.HighlightsPage;
import picocli.CommandLine;

@Command(label = "abyss", targetRequirement = Command.TargetRequirement.NONE)
public final class AbyssCommand implements CommandHandler {
    @Override
    public CommandLine createCommandLine(Player sender, Player targetPlayer) {
        return new CommandLine(new Args(sender));
    }

    @CommandLine.Command(name = "abyss", description = "Show the time until the Spiral Abyss resets.")
    private record Args(Player sender) implements Runnable {
        @Override
        public void run() {
            if (TowerSystem.ordered() && sender != null) {
                var manager = sender.getTowerManager();
                long now = System.currentTimeMillis();
                manager.refreshScheduleBrief(now);
                var rotation = manager.getRotation();
                if (rotation == null) {
                    CommandOutput.sendMessage(sender, "Abyss rotation data is still loading.");
                    return;
                }
                long remaining = Math.max(0, (rotation.endsAt() - now + 999) / 1000);
                String code = HighlightsPage.link(sender);
                CommandOutput.sendMessage(sender,
                        "Spiral Abyss • Schedule %d • %d:%02d:%02d remaining\n"
                                .formatted(rotation.scheduleId(), remaining / 3600, remaining / 60 % 60, remaining % 60)
                                + "Full stars on Floors 11 and 12 advance the rotation.\n"
                                + "Version Highlights • " + HighlightsPage.url("http://127.0.0.1:8088")
                                + "\nMy rotation code • " + code);
                return;
            }
            if (!TowerSystem.hasResetDeadline()) {
                CommandOutput.sendMessage(sender, "Spiral Abyss resets after you earn 36 stars on Floors 9–12.");
                return;
            }
            var tower = Grasscutter.getGameServer().getTowerSystem();
            long remaining = Math.max(0, tower.getNextScheduleChangeTime().getTime() - System.currentTimeMillis());
            long seconds = (remaining + 999) / 1000;
            String countdown = "Spiral Abyss resets in %d:%02d:%02d."
                    .formatted(seconds / 3600, (seconds / 60) % 60, seconds % 60);
            if (TowerSystem.isCompletionResetEnabled()) {
                countdown += " You can also reset your own rotation by earning 36 stars on Floors 9–12.";
            }
            CommandOutput.sendMessage(sender, countdown);
        }
    }
}
