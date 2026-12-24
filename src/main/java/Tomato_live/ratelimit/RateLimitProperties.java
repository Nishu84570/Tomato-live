package Tomato_live.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "tomato.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;

    private boolean failOpen = true;

    private int windowSeconds = 60;

    private int authLimit = 10;

    private int orderLimit = 30;

    private int aiLimit = 10;

    private int quizLimit = 10;

    private int walletLimit = 60;

    private int riderLocationLimit = 60;

    private int generalLimit = 300;


    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isFailOpen() {
        return failOpen;
    }

    public void setFailOpen(boolean failOpen) {
        this.failOpen = failOpen;
    }

    public int getWindowSeconds() {
        return windowSeconds;
    }

    public void setWindowSeconds(int windowSeconds) {
        this.windowSeconds = windowSeconds;
    }

    public int getAuthLimit() {
        return authLimit;
    }

    public void setAuthLimit(int authLimit) {
        this.authLimit = authLimit;
    }

    public int getOrderLimit() {
        return orderLimit;
    }

    public void setOrderLimit(int orderLimit) {
        this.orderLimit = orderLimit;
    }

    public int getAiLimit() {
        return aiLimit;
    }

    public void setAiLimit(int aiLimit) {
        this.aiLimit = aiLimit;
    }

    public int getQuizLimit() {
        return quizLimit;
    }

    public void setQuizLimit(int quizLimit) {
        this.quizLimit = quizLimit;
    }

    public int getWalletLimit() {
        return walletLimit;
    }

    public void setWalletLimit(int walletLimit) {
        this.walletLimit = walletLimit;
    }

    public int getRiderLocationLimit() {
        return riderLocationLimit;
    }

    public void setRiderLocationLimit(int riderLocationLimit) {
        this.riderLocationLimit = riderLocationLimit;
    }

    public int getGeneralLimit() {
        return generalLimit;
    }

    public void setGeneralLimit(int generalLimit) {
        this.generalLimit = generalLimit;
    }
}