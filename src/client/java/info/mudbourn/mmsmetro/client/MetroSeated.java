package info.mudbourn.mmsmetro.client;

// Marks a humanoid render state whose entity sits in a metro car.
public interface MetroSeated {

    boolean mmsMetro$isSeated();

    void mmsMetro$setSeated(boolean seated);
}
