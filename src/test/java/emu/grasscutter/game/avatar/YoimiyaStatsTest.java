package emu.grasscutter.game.avatar;

import static emu.grasscutter.game.props.FightProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.junit.jupiter.api.Test;

class YoimiyaStatsTest {
    @Test
    void bonusesFollowAscensionIncludingExistingPromotionsAndKeepSpeedAtRankZero() {
        var avatar = new Avatar() {
            @Override public int getAvatarId() { return 10000049; }
        };
        for (int rank = 0; rank <= 6; rank++) {
            avatar.setPromoteLevel(rank);
            avatar.getFightProperties().clear();
            avatar.addFightProperty(FIGHT_PROP_CRITICAL, 0.25f + (rank == 6 ? 0.192f : 0f));
            avatar.addFightProperty(FIGHT_PROP_BASE_ATTACK, 500f);
            avatar.applyYoimiyaBonuses();
            assertEquals(rank * 75f, avatar.getFightProperty(FIGHT_PROP_ELEMENT_MASTERY));
            assertEquals(rank * 0.4f, avatar.getFightProperty(FIGHT_PROP_CRITICAL_HURT));
            assertEquals(rank == 6 ? 0.742f : 0.25f + rank * 0.05f,
                    avatar.getFightProperty(FIGHT_PROP_CRITICAL), 0.00001f);
            assertEquals(rank * 100f, avatar.getFightProperty(FIGHT_PROP_ATTACK));
            assertEquals(500f, avatar.getFightProperty(FIGHT_PROP_BASE_ATTACK));
            assertEquals(rank * 0.3f, avatar.getFightProperty(FIGHT_PROP_FIRE_ADD_HURT));
            assertEquals(Set.of("ActivityAbility_Challenge_AtkSpeed",
                    "LevelEntity_EffigyChallenge_AtkSpeed"), avatar.getExtraAbilityEmbryos());
        }
    }

    @Test
    void otherCharactersAreUnaffected() {
        var avatar = new Avatar();
        avatar.setPromoteLevel(6);
        avatar.applyYoimiyaBonuses();
        assertTrue(avatar.getFightProperties().isEmpty());
        assertTrue(avatar.getExtraAbilityEmbryos().isEmpty());
    }
}
