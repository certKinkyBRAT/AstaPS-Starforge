package emu.grasscutter.game.inventory;

import emu.grasscutter.data.excels.reliquary.ReliquaryAffixData;
import emu.grasscutter.game.props.FightProperty;

/** Multiplier applied to a substat's data weight while an artifact rolls its stats. */
@FunctionalInterface
public interface ArtifactRollBias {
    ArtifactRollBias NONE = affix -> 1;

    ArtifactRollBias ENHANCEMENT = affix -> switch (affix.getFightProp()) {
        case FIGHT_PROP_CRITICAL, FIGHT_PROP_CRITICAL_HURT -> 1.25;
        default -> 1;
    };

    ArtifactRollBias DOMAIN = affix -> domainStatWeight(affix.getFightProp());

    static double domainStatWeight(FightProperty property) {
        return switch (property) {
            case FIGHT_PROP_CRITICAL, FIGHT_PROP_CRITICAL_HURT -> 1.5;
            case FIGHT_PROP_ATTACK_PERCENT,
                    FIGHT_PROP_ELEMENT_MASTERY,
                    FIGHT_PROP_FIRE_ADD_HURT,
                    FIGHT_PROP_ELEC_ADD_HURT,
                    FIGHT_PROP_WATER_ADD_HURT,
                    FIGHT_PROP_GRASS_ADD_HURT,
                    FIGHT_PROP_WIND_ADD_HURT,
                    FIGHT_PROP_ROCK_ADD_HURT,
                    FIGHT_PROP_ICE_ADD_HURT,
                    FIGHT_PROP_PHYSICAL_ADD_HURT -> 1.25;
            default -> 1;
        };
    }

    double weigh(ReliquaryAffixData affix);
}
