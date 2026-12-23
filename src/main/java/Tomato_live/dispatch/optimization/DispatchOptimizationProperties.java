package Tomato_live.dispatch.optimization;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "tomato.dispatch.optimization")
public class DispatchOptimizationProperties {

    private boolean enabled = false;

    private boolean batchingEnabled = false;

    private boolean surgeEnabled = false;

    private double defaultRadiusKm = 5.0;

    private double maximumRadiusKm = 12.0;


    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isBatchingEnabled() {
        return batchingEnabled;
    }

    public void setBatchingEnabled(boolean batchingEnabled) {
        this.batchingEnabled = batchingEnabled;
    }

    public boolean isSurgeEnabled() {
        return surgeEnabled;
    }

    public void setSurgeEnabled(boolean surgeEnabled) {
        this.surgeEnabled = surgeEnabled;
    }

    public double getDefaultRadiusKm() {
        return defaultRadiusKm;
    }

    public void setDefaultRadiusKm(double defaultRadiusKm) {
        this.defaultRadiusKm = defaultRadiusKm;
    }

    public double getMaximumRadiusKm() {
        return maximumRadiusKm;
    }

    public void setMaximumRadiusKm(double maximumRadiusKm) {
        this.maximumRadiusKm = maximumRadiusKm;
    }
}