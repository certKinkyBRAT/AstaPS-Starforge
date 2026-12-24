package emu.grasscutter.game.managers.forging;

import dev.morphia.annotations.Entity;

@Entity
public class ActiveForgeData {
    private int forgeId;
    private int avatarId;
    private int count;

    private int startTime;
    private int forgeTime;
    // Stored with the order so retries, partial collection and reconnects never reroll it.
    private java.util.List<Integer> oreOutputs;
    private Integer paidMoraPerCraft;

    public void quote(emu.grasscutter.data.excels.ForgeData data, java.util.random.RandomGenerator random) {
        paidMoraPerCraft = data.getScoinCost();
        if (!data.standardMystic()) return;
        oreOutputs = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int roll = random.nextInt(100);
            oreOutputs.add(roll < 20 ? 2 : roll < 60 ? 3 : roll < 90 ? 4 : 5);
        }
    }

    public int output(int finished, int normalCount) {
        if (oreOutputs == null) return Math.multiplyExact(finished, normalCount);
        return oreOutputs.subList(0, finished).stream().mapToInt(Integer::intValue).sum();
    }

    public int refundPerCraft(int currentPrice) {
        // Honor the recorded fee for pending orders. Legacy orders paid the native price.
        return paidMoraPerCraft == null ? currentPrice : paidMoraPerCraft;
    }

    public void carryOver(ActiveForgeData previous, int finished) {
        paidMoraPerCraft = previous.paidMoraPerCraft;
        if (previous.oreOutputs != null) {
            oreOutputs = new java.util.ArrayList<>(previous.oreOutputs.subList(finished, previous.count));
        }
    }

    private int lastUnfinishedCount;
    private boolean changed;

    public int getFinishedCount(int currentTime) {
        int timeDelta = currentTime - this.startTime;
        int finishedCount = timeDelta / this.forgeTime;

        return Math.min(finishedCount, this.count);
    }

    public int getUnfinishedCount(int currentTime) {
        return this.count - this.getFinishedCount(currentTime);
    }

    public int getNextFinishTimestamp(int currentTime) {
        return (currentTime >= this.getTotalFinishTimestamp())
                ? this.getTotalFinishTimestamp()
                : (this.getFinishedCount(currentTime) * this.forgeTime
                        + this.forgeTime
                        + this.startTime);
    }

    public int getTotalFinishTimestamp() {
        return this.startTime + this.forgeTime * this.count;
    }

    public int getForgeId() {
        return this.forgeId;
    }

    public void setForgeId(int value) {
        this.forgeId = value;
    }

    public int getAvatarId() {
        return this.avatarId;
    }

    public void setAvatarId(int value) {
        this.avatarId = value;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int value) {
        this.count = value;
    }

    public int getStartTime() {
        return this.startTime;
    }

    public void setStartTime(int value) {
        this.startTime = value;
    }

    public int getForgeTime() {
        return this.forgeTime;
    }

    public void setForgeTime(int value) {
        this.forgeTime = value;
    }

    public boolean isChanged() {
        return this.changed;
    }

    public void setChanged(boolean value) {
        this.changed = value;
    }

    public boolean updateChanged(int currentTime) {
        int currentUnfinished = this.getUnfinishedCount(currentTime);

        if (currentUnfinished != this.lastUnfinishedCount) {
            this.changed = true;
            this.lastUnfinishedCount = currentUnfinished;
        }

        return this.changed;
    }
}
