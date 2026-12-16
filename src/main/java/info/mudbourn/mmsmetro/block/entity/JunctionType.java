package info.mudbourn.mmsmetro.block.entity;

import java.util.Arrays;
import java.util.List;

// The junction rails an operator can pick from, each with the turn it gives a train per approach slot.
public enum JunctionType {

    SPLIT_LEFT("Split left", "left", "", "straight", ""),
    SPLIT_RIGHT("Split right", "right", "", "straight", ""),
    MERGE_LEFT("Merge from left", "straight", "left", "", ""),
    MERGE_RIGHT("Merge from right", "straight", "", "", "right"),
    CROSSING("Crossing", "straight", "straight", "straight", "straight"),
    FOLLOW("Follow the track", "", "", "", ""),
    CUSTOM("Custom");

    private final String label;
    private final String[] turns;

    JunctionType(String label, String... turns) {
        this.label = label;
        this.turns = turns;
    }

    // Name shown in the editor.
    public String label() {
        return this.label;
    }

    // True when the type turns with the junction's direction, so picking a direction matters.
    public boolean directional() {
        return this != CROSSING && this != FOLLOW;
    }

    // The types an operator can pick, leaving out the one that only describes unmatched routes.
    public static List<JunctionType> choices() {
        return Arrays.stream(values()).filter(type -> type != CUSTOM).toList();
    }

    // The turn given to an approach slot.
    String turn(int slot) {
        return this.turns[slot];
    }

    // True when the turns are this type's, turned clockwise by the given number of quarters.
    boolean matches(String[] other, int quarters) {
        for (int i = 0; i < this.turns.length; i++) {
            if (!this.turns[i].equals(other[(i + quarters) % 4])) {
                return false;
            }
        }
        return this != CUSTOM;
    }
}
