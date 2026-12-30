package com.moakiee.ae2lt.arc.block;

/**
 * High-Resistance Lattice (ballast): fixed resistance R=6, coldGap=1, base cost=1 (zero extra energy cost).
 */
public class ArcBallastBlock extends ArcTopologyBlock {
    public ArcBallastBlock(Properties properties) {
        super(properties.noOcclusion());
    }
}
