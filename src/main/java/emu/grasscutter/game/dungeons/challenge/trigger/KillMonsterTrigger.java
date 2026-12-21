package emu.grasscutter.game.dungeons.challenge.trigger;

import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.entity.EntityMonster;
import lombok.AllArgsConstructor;

@AllArgsConstructor
public class KillMonsterTrigger extends ChallengeTrigger {
    private int monsterCfgId;
    @Override
    public void onMonsterDeath(WorldChallenge challenge, EntityMonster monster) {
        if (monster.getConfigId() == monsterCfgId) {
            challenge.done();
        }
    }
}
