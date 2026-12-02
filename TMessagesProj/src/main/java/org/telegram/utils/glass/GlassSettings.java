package org.telegram.utils.glass;

public class GlassSettings {

    public final boolean isBlurEnabled;
    public GlassSettings(boolean isBlurEnabled) {
        this.isBlurEnabled = isBlurEnabled;
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof GlassSettings)) {
            return false;
        }

        GlassSettings settings = (GlassSettings) object;
        return isBlurEnabled == settings.isBlurEnabled;
    }

    @Override
    public int hashCode() {
        return Boolean.hashCode(isBlurEnabled);
    }
}
