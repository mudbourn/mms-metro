package info.mudbourn.mmsmetro.client;

// Marks a humanoid render state whose entity sits in a metro car.
public interface MetroSeated {

    boolean mmsMetro$isSeated();

    void mmsMetro$setSeated(boolean seated);

    // Pitch in degrees of the car body the entity sits in.
    float mmsMetro$getPitch();

    void mmsMetro$setPitch(float pitch);

    // Degrees the car's seat heading turns past the entity's body heading.
    float mmsMetro$getYawOffset();

    void mmsMetro$setYawOffset(float yawOffset);
}
