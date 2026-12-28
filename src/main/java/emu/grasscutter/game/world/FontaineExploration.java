package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;

import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import java.util.*;

/** Scene 3 single-suite exports with positions but no group actions. */
public final class FontaineExploration {
    private final Map<EntityGadget, Integer> expires = new WeakHashMap<>();
    private final Map<Player, Seeds> hydro = new WeakHashMap<>();
    private final Map<EntityGadget, Integer> beams = new WeakHashMap<>();
    private int nextCheck;

    static boolean region(int group) {
        return group >= 133401000 && group < 133414000;
    }

    static boolean combatCamp(int group) {
        return switch (group) {
            case 133402585, 133403200, 133404018, 133412161 -> true;
            default -> false;
        };
    }

    public static void prepare(int scene, SceneGroup group) {
        if (scene != 3 || !region(group.id) || group.timeTrial
                || group.suites.size() != 1 || !group.triggers.isEmpty()) return;
        FontaineTravel.prepareAircraft(group);
        for (var g : group.gadgets.values()) {
            if (g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null
                    || g.chestType != null || (g.drop_tag != null && !g.drop_tag.isBlank())) continue;
            switch (g.gadget_id) {
                case 70217026, 70217027 -> {
                    g.chestType = "mora";
                    g.chest_drop_id = 8100400;
                    g.isOneoff = true;
                }
                case 70210101 -> g.drop_tag = "搜刮点解谜通用枫丹";
                case 70210105, 70211203 -> {
                    g.drop_tag = "水上搜刮点枫丹";
                    g.isOneoff = true;
                }
                default -> { continue; }
            }
            g.rewardRegion = "fontaine";
            g.level = Math.max(1, g.level);
            g.drop_count = Math.max(1, g.drop_count);
        }
    }

    enum Puzzle {
        HYDRO, GRASS, LASER, ARKHE, TRANSFER;

        boolean input(int id) {
            return switch (this) {
                case HYDRO -> id == 70330563 || id == 70330564;
                case GRASS -> id == 70330493 || id == 70330572 || id == 70330692;
                case LASER -> id == 70900580;
                case ARKHE -> id == 70330516;
                case TRANSFER -> id == 70320091;
            };
        }

        boolean output(SceneGadget g) {
            return switch (g.gadget_id) {
                case 70211112, 70211196, 70211195, 70211198, 70211012, 70217026, 70217027, 70211121 ->
                        g.state == ChestLocked;
                case 70330623 -> this == HYDRO || this == TRANSFER;
                case 70330622, 70320100, 70291559 -> this == TRANSFER;
                default -> false;
            };
        }

        int finished() {
            return switch (this) {
                case HYDRO -> Action01;
                case LASER -> GearStop;
                case ARKHE -> Default;
                default -> GearStart;
            };
        }
    }

    // Only groups with both an identifiable objective and a matching output.
    public static boolean puzzleGroup(int group) {
        return puzzle(group) != null;
    }

    static Puzzle puzzle(int group) {
        return switch (group) {
            case 133401322, 133401762, 133401765, 133402110, 133402119 -> Puzzle.HYDRO;
            case 133401485, 133401532, 133402672, 133403435, 133404397, 133408362 -> Puzzle.GRASS;
            case 133404011, 133404169, 133404248, 133404569 -> Puzzle.LASER;
            case 133404224, 133404746 -> Puzzle.ARKHE;
            case 133408409, 133409021, 133409203 -> Puzzle.TRANSFER;
            default -> null;
        };
    }

    private static boolean weed(int id) {
        return switch (id) {
            case 70330535, 70330566, 70330567, 70330569, 70330570, 70330571, 70330573, 70330617 -> true;
            default -> false;
        };
    }

    static boolean active(EntityGadget g) {
        if (g == null || !region(g.getGroupId()) || g.getScene().getId() != 3
                || g.getScene().getEntities().get(g.getId()) != g || g.getMetaGadget() == null) return false;
        var group = g.getMetaGadget().group;
        return group != null && group.id == g.getGroupId() && !group.timeTrial
                && group.suites.size() == 1 && group.triggers.isEmpty()
                && group.gadgets.get(g.getConfigId()) == g.getMetaGadget();
    }

    private static final String SOLVED = "fontaineSolved";

    public static int spawnState(SceneGroupInstance instance, SceneGadget g, int state) {
        if (instance == null) return state;
        var p = puzzle(instance.getGroupId());
        if (p == null || state == ChestOpened) return state;
        if (p == Puzzle.TRANSFER && (g.gadget_id == 70320089
                || (g.gadget_id == 70320088 && state == Action01))) return GearStart;
        if (instance.getCachedVariables().getOrDefault(SOLVED, 0) != 1) {
            // Partial timed objectives have no live timer after an unload.
            if ((p == Puzzle.HYDRO || p == Puzzle.GRASS || p == Puzzle.LASER)
                    && p.input(g.gadget_id)) return g.state;
            return state;
        }
        if (p.output(g)) return g.state == ChestLocked ? Default : GearStart;
        if (p == Puzzle.TRANSFER && g.gadget_id == 70320091) return g.state == Default ? GearStart : Default;
        if (p.input(g.gadget_id)) return p.finished();
        return state;
    }

    static boolean ready(Puzzle puzzle, Collection<SceneGadget> members, Map<Integer, Integer> states) {
        int inputs = 0, sources = 0;
        for (var g : members) {
            if (!puzzle.input(g.gadget_id)) continue;
            inputs++;
            if (g.state != Default) sources++;
            int expected = switch (puzzle) {
                case ARKHE -> Default;
                case TRANSFER -> g.state == Default ? GearStart : Default;
                default -> GearStart;
            };
            if (states.getOrDefault(g.config_id, -1) != expected) return false;
        }
        return puzzle == Puzzle.TRANSFER ? inputs == 2 && sources == 1 : inputs > 0;
    }

    private void finish(EntityGadget source, Puzzle puzzle) {
        var scene = source.getScene();
        var group = source.getMetaGadget().group;
        var instance = scene.getScriptManager().getGroupInstanceById(group.id);
        if (instance == null || instance.getLuaGroup() != group
                || instance.getCachedVariables().containsKey(SOLVED)) return;
        var states = new HashMap<Integer, Integer>();
        var live = new ArrayList<EntityGadget>();
        for (var g : group.gadgets.values()) {
            if (scene.getEntityByConfigId(g.config_id, group.id) instanceof EntityGadget entity
                    && entity.getMetaGadget() == g) {
                live.add(entity);
                states.put(g.config_id, entity.getState());
            }
        }
        if (!ready(puzzle, group.gadgets.values(), states)) return;
        instance.getCachedVariables().put(SOLVED, 1);
        for (var g : live) {
            var meta = g.getMetaGadget();
            if (puzzle.input(g.getGadgetId())) expires.remove(g);
            if (puzzle == Puzzle.GRASS && (weed(g.getGadgetId()) || puzzle.input(g.getGadgetId()))) {
                instance.markScriptGadgetDestroyed(g.getConfigId());
                scene.removeEntity(g);
            } else if (puzzle.input(g.getGadgetId()) || puzzle.output(meta)) {
                if (meta.state != ChestLocked || g.getState() == ChestLocked)
                    g.updateState(spawnState(instance, meta, g.getState()));
            }
        }
        instance.save();
    }

    synchronized void signal(EntityGadget g, Puzzle kind, boolean on) {
        if (!active(g) || kind != puzzle(g.getGroupId()) || !kind.input(g.getGadgetId())) return;
        var instance = g.getScene().getScriptManager().getGroupInstanceById(g.getGroupId());
        if (instance == null || instance.getCachedVariables().containsKey(SOLVED)) return;
        int now = g.getScene().getSceneTime();
        expire(now);
        if (!on) {
            expires.remove(g);
            if (g.getState() == GearStart) g.updateState(Default);
            return;
        }
        if (kind == Puzzle.GRASS && g.getState() == GearStart) return;
        if (kind == Puzzle.HYDRO || kind == Puzzle.GRASS) expires.put(g, now + 5000);
        g.updateState(kind == Puzzle.ARKHE ? Default : GearStart);
        finish(g, kind);
    }

    private void expire(int now) {
        var due = new ArrayList<EntityGadget>();
        expires.entrySet().removeIf(e -> {
            if (now - e.getValue() < 0) return false;
            due.add(e.getKey());
            return true;
        });
        for (var g : due) {
            if (!active(g)) continue;
            if (g.getGadgetId() == 70330540) global(g, "SGV_Effect", -1);
            else g.updateState(g.getMetaGadget().state);
        }
    }

    static final class Seeds {
        int count, until;
        void collect(int now) {
            if (now - until >= 0) count = 0;
            count = Math.min(3, count + 1);
            until = now + 15000;
        }
        boolean core(int now) {
            return count == 3 && now - until < 0;
        }
    }

    public void tick(Scene scene) {
        int now = scene.getSceneTime();
        if (now - nextCheck < 0) return;
        nextCheck = now + 200;
        tickTimers(now);
        collect(scene, now);
    }

    private synchronized void tickTimers(int now) {
        expire(now);
        for (var receiver : new ArrayList<>(beams.keySet())) {
            if (receiver != null && now - beams.getOrDefault(receiver, now) >= 3000) {
                beams.remove(receiver);
                signal(receiver, Puzzle.LASER, true);
            }
        }
    }

    private void collect(Scene scene, int now) {
        for (var entity : scene.getEntities().values()) {
            if (!(entity instanceof EntityGadget g)) continue;
            int id = g.getGadgetId();
            boolean fish = id == 70330488 || id == 70330477;
            boolean seed = id == 70330519;
            if (FontaineTravel.entrance(id) || FontaineCombat.seed(id)) {
                if (!active(g)) continue;
                for (var player : scene.getPlayers()) {
                    if (FontaineTravel.entrance(id)) scene.getFontaineTravel().enter(g, player);
                    else scene.getFontaineCombat().pickup(g, player);
                }
                continue;
            }
            if (!fish && !seed && !Puzzle.HYDRO.input(id)) continue;
            if (!active(g) || (!fish && puzzle(g.getGroupId()) != Puzzle.HYDRO)) continue;
            synchronized (this) {
                collectNearby(scene, now, g, id, fish, seed);
            }
        }
    }

    private void collectNearby(Scene scene, int now, EntityGadget g, int id, boolean fish, boolean seed) {
        for (var player : scene.getPlayers()) {
            var avatar = player.getTeamManager().getCurrentAvatarEntity();
            if (avatar == null || !avatar.isAlive()) continue;
            double d = avatar.getPosition().computeDistance(g.getPosition());
            if (fish && d <= 3 && g.getState() == Default && DiveAbilityHelper.isAttached(player)) {
                var team = player.getTeamManager().getEntity();
                boolean lynette = team != null && team.getGlobalAbilityValues()
                        .getOrDefault("_ABILITY_Linette_Diving_Fish_Buff", 0f) == 1f;
                player.getStaminaManager().recoverDiveStamina(id == 70330477, lynette);
                g.updateState(GearStart);
                expires.put(g, now + 60000);
            } else if (seed && d <= 1.5 && g.getState() == Default) {
                hydro.computeIfAbsent(player, k -> new Seeds()).collect(now);
                g.updateState(GearStop);
                expires.put(g, now + 21000);
            } else if (Puzzle.HYDRO.input(id) && d <= 3 && hydro.containsKey(player)
                    && hydro.get(player).core(now)) signal(g, Puzzle.HYDRO, true);
        }
    }

    // Resolve the ability's owning entity, never an arbitrary chest specified by the client.
    public synchronized void modifier(EntityGadget g, String name, boolean added) {
        if (name == null || !active(g)) return;
        switch (name) {
            // The receiver needs three continuous seconds. A counter can also be
            // removed by a broken beam, so removal alone must never unlock a chest.
            case "OnLaserHit", "UNIQUE_ActiveCounter" -> {
                if (added && g.getGadgetId() == 70900580 && puzzle(g.getGroupId()) == Puzzle.LASER)
                    beams.putIfAbsent(g, g.getScene().getSceneTime());
            }
            case "OnNoLaserHit" -> {
                if (added) {
                    beams.remove(g);
                    signal(g, Puzzle.LASER, false);
                }
            }
            case "WaterDetector_On" -> signal(g, Puzzle.HYDRO, added);
            case "ArkheState_GV_None", "ArkheGadget_FusionEffect" -> {
                if (added && (g.getState() == 501 || g.getState() == 502)) {
                    if (puzzle(g.getGroupId()) == Puzzle.ARKHE) signal(g, Puzzle.ARKHE, true);
                    else switch (g.getGadgetId()) {
                        case 70330516, 70330523 -> g.updateState(Default);
                        case 70320091 -> g.updateState(GearStart);
                    }
                }
            }
        }
    }

    public synchronized boolean callback(GameEntity owner, GameEntity target, String function) {
        if (!(owner instanceof EntityGadget g) || !active(g)) return false;
        var kind = puzzle(g.getGroupId());
        if ("SLC_HydroDetector_On".equals(function) && kind == Puzzle.HYDRO) {
            signal(g, kind, true);
            return true;
        }
        if ("SLC_SeaWeedHitPointDie".equals(function) && kind == Puzzle.GRASS) {
            signal(g, kind, true);
            return true;
        }
        if ("SLC_SealHornMark".equals(function) && g.getGadgetId() == 70330540) {
            reveal(g);
            return true;
        }
        return kind == Puzzle.TRANSFER && g.getGadgetId() == 70320089
                && terminal(g, target, function);
    }

    public static void worktop(EntityGadget g) {
        if (!region(g.getGroupId()) || !(g.getContent() instanceof GadgetWorktop top)) return;
        FontaineTravel.installCallSwitch(g);
        if (g.getGadgetId() == 70900518 || g.getGadgetId() == 70291462)
            top.getWorktopOptions().add(7);
        int group = g.getGroupId();
        if (puzzle(group) == Puzzle.TRANSFER && g.getGadgetId() == 70320089) {
            top.getWorktopOptions().add(7);
            top.setOnSelectWorktopOptionEvent((ignored, option) -> {
                if (option == 7 && active(g)) {
                    g.getScene().getFontaine().callback(g, g,
                            g.getState() == Action02 ? "SLC_ClosePage" : "SLC_OpenPage");
                }
                return false;
            });
            return;
        }
        if (group != 133401451 && group != 133401755 && group != 133402344 && group != 133409433)
            return;
        if (g.getGadgetId() != 70360001 && g.getGadgetId() != 70330691) return;
        top.getWorktopOptions().add(7);
        top.setOnSelectWorktopOptionEvent((ignored, option) -> {
            if (option != 7 || !active(g)) return false;
            var scene = g.getScene();
            for (var meta : g.getMetaGadget().group.gadgets.values())
                if (meta.gadget_id == 70330540
                        && scene.getEntityByConfigId(meta.config_id, group) instanceof EntityGadget horn)
                    scene.getFontaine().reveal(horn);
            return false;
        });
    }

    synchronized void reveal(EntityGadget horn) {
        if (!active(horn) || expires.containsKey(horn)) return;
        var scene = horn.getScene();
        int now = scene.getSceneTime();
        expires.put(horn, now + 1500);
        global(horn, "SGV_Effect", 4);
        for (var meta : horn.getMetaGadget().group.gadgets.values()) {
            if (meta.gadget_id != 70330539) continue;
            if (scene.getEntityByConfigId(meta.config_id, horn.getGroupId()) instanceof EntityGadget mark) {
                mark.updateState(GearStart);
                expires.put(mark, now + 30000);
            }
        }
    }

    // One source and one destination beside a gate or cage. Hold the selection
    // until the second click so abandoning the camera cannot lose or duplicate energy.
    private final Map<EntityGadget, Integer> selected = new WeakHashMap<>();

    static void global(GameEntity g, String key, float value) {
        g.getGlobalAbilityValues().put(key, value);
        g.getScene().broadcastPacket(new PacketServerGlobalValueChangeNotify(g, key, value));
    }

    private boolean terminal(EntityGadget operator, GameEntity target, String function) {
        var scene = operator.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(operator.getGroupId());
        if (instance == null || instance.getCachedVariables().containsKey(SOLVED)) return false;
        switch (function) {
            case "SLC_OperatorReady", "SLC_CameraAim", "SLC_OpenPage", "SLC_ClosePage" -> {
                var cameras = operator.getMetaGadget().group.gadgets.values().stream()
                        .filter(m -> m.gadget_id == 70320088)
                        .map(m -> scene.getEntityByConfigId(m.config_id, operator.getGroupId()))
                        .filter(EntityGadget.class::isInstance).map(EntityGadget.class::cast)
                        .filter(FontaineExploration::active).toList();
                if (cameras.isEmpty()) return false;
                boolean aim = function.equals("SLC_CameraAim");
                if (aim && (operator.getState() != Action02 || !cameras.contains(target))) return false;
                var first = cameras.stream().min(Comparator.comparingDouble(c ->
                        c.getPosition().computeDistance(operator.getPosition()))).orElseThrow();
                for (var camera : cameras) {
                    if (!aim) global(camera, "SGV_CASTER_TAG", camera == first ? 1 : 0);
                    if (!function.equals("SLC_OperatorReady"))
                        global(camera, "_Ability_CASTER_INUSE",
                                !function.equals("SLC_ClosePage") && camera == (aim ? target : first) ? 1 : 0);
                }
                if (aim || function.equals("SLC_OperatorReady")) return true;
                operator.updateState(function.equals("SLC_OpenPage") ? Action02 : GearStart);
                selected.remove(operator);
                global(operator, "SGV_EnergyCaster_CurEnergy", 0);
            }
            case "SLC_BulletHit" -> {
                if (!(target instanceof EntityGadget cell) || !active(cell)
                        || cell.getGroupId() != operator.getGroupId()
                        || cell.getGadgetId() != 70320091 || cell.getScene() != scene) return false;
                if (operator.getState() != Action02) return false;
                if (cell.getMetaGadget().state != Default && cell.getState() == GearStart) {
                    selected.put(operator, cell.getId());
                    global(operator, "SGV_EnergyCaster_CurEnergy", 1);
                } else if (cell.getMetaGadget().state == Default && cell.getState() == Default
                        && scene.getEntities().get(selected.getOrDefault(operator, -1)) instanceof EntityGadget source
                        && active(source) && source.getGroupId() == cell.getGroupId()
                        && source.getState() == GearStart) {
                    terminal(operator, operator, "SLC_ClosePage");
                    source.updateState(Default);
                    cell.updateState(GearStart);
                    finish(cell, Puzzle.TRANSFER);
                }
            }
            default -> { return false; }
        }
        return true;
    }

    public boolean hit(EntityGadget g, int attackerId, ElementType element) {
        var kind = puzzle(g.getGroupId());
        if (kind == null || !kind.input(g.getGadgetId()) || !active(g)) return false;
        var attacker = g.getScene().getEntityById(attackerId);
        if (attacker instanceof EntityGadget projectile) attacker = projectile.getOwner();
        if (attacker instanceof EntityClientGadget client && client.getOwner() != null)
            attacker = client.getOwner().getTeamManager().getCurrentAvatarEntity();
        if (attacker instanceof EntityAvatar avatar && avatar.isAlive()) {
            if (kind == Puzzle.HYDRO && element == ElementType.Water) signal(g, kind, true);
        }
        return true;
    }
}
