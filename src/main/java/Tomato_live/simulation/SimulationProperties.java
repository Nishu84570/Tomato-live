package Tomato_live.simulation;

import org.springframework.boot.context.properties
        .ConfigurationProperties;

import org.springframework.stereotype.Component;


@Component
@ConfigurationProperties(prefix = "tomato.simulation")
public class SimulationProperties {

    private boolean enabled = false;

    private boolean idleBatchEnabled = true;

    private boolean idleSingleQueryEnabled = false;

    private long tickMillis = 5000;

    private double speedMultiplier = 5.0;

    private double arrivalToleranceMeters = 30.0;

    private int offerAcceptanceDelaySeconds = 3;

    private int batchSize = 100;


    public boolean isEnabled() {

        return enabled;
    }


    public void setEnabled(boolean enabled) {

        this.enabled = enabled;
    }


    public boolean isIdleBatchEnabled() {
        return idleBatchEnabled;
    }

    public void setIdleBatchEnabled(boolean idleBatchEnabled) {
        this.idleBatchEnabled = idleBatchEnabled;
    }

    public boolean isIdleSingleQueryEnabled() {
        return idleSingleQueryEnabled;
    }

    public void setIdleSingleQueryEnabled(
            boolean idleSingleQueryEnabled
    ) {
        this.idleSingleQueryEnabled =
                idleSingleQueryEnabled;
    }

    public long getTickMillis() {

        return tickMillis;
    }


    public void setTickMillis(long tickMillis) {

        this.tickMillis = tickMillis;
    }


    public double getSpeedMultiplier() {

        return speedMultiplier;
    }


    public void setSpeedMultiplier(
            double speedMultiplier
    ) {

        this.speedMultiplier = speedMultiplier;
    }


    public double getArrivalToleranceMeters() {

        return arrivalToleranceMeters;
    }


    public void setArrivalToleranceMeters(
            double arrivalToleranceMeters
    ) {

        this.arrivalToleranceMeters =
                arrivalToleranceMeters;
    }


    public int getOfferAcceptanceDelaySeconds() {

        return offerAcceptanceDelaySeconds;
    }


    public void setOfferAcceptanceDelaySeconds(
            int offerAcceptanceDelaySeconds
    ) {

        this.offerAcceptanceDelaySeconds =
                offerAcceptanceDelaySeconds;
    }


    public int getBatchSize() {

        return batchSize;
    }


    public void setBatchSize(int batchSize) {

        this.batchSize = batchSize;
    }
}