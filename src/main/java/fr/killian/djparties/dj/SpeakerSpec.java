package fr.killian.djparties.dj;

/** Parametres radio d'une enceinte (pas de dependance au renderer). */
public record SpeakerSpec(int x, int y, int z, float gain, int radius, int facing, int kind) {
    public double distanceSquared(double px, double py, double pz) {
        double dx=px-x-0.5, dy=py-y-0.5, dz=pz-z-0.5;
        return dx*dx+dy*dy+dz*dz;
    }
}
