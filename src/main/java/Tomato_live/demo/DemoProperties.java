package Tomato_live.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "tomato.demo")
public class DemoProperties {

    private boolean enabled = false;

    private String city = "Meerut";

    private double centerLat = 28.9845;

    private double centerLng = 77.7064;

    private int riderCount = 12;

    private double riderRadiusKm = 2.0;

    private double riderSpeedKmh = 25.0;

    private boolean autoEnableRiders = false;


    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public double getCenterLat() {
        return centerLat;
    }

    public void setCenterLat(double centerLat) {
        this.centerLat = centerLat;
    }

    public double getCenterLng() {
        return centerLng;
    }

    public void setCenterLng(double centerLng) {
        this.centerLng = centerLng;
    }

    public int getRiderCount() {
        return riderCount;
    }

    public void setRiderCount(int riderCount) {
        this.riderCount = riderCount;
    }

    public double getRiderRadiusKm() {
        return riderRadiusKm;
    }

    public void setRiderRadiusKm(double riderRadiusKm) {
        this.riderRadiusKm = riderRadiusKm;
    }

    public double getRiderSpeedKmh() {
        return riderSpeedKmh;
    }

    public void setRiderSpeedKmh(double riderSpeedKmh) {
        this.riderSpeedKmh = riderSpeedKmh;
    }

    public boolean isAutoEnableRiders() {
        return autoEnableRiders;
    }

    public void setAutoEnableRiders(boolean autoEnableRiders) {
        this.autoEnableRiders = autoEnableRiders;
    }
}