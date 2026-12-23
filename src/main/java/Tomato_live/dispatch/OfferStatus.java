package Tomato_live.dispatch;

public enum OfferStatus {

    PENDING,

    ACCEPTED,

    REJECTED,

    EXPIRED;

    public boolean isTerminal() {

        return this != PENDING;
    }
}