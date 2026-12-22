package Tomato_live.order;

public enum OrderStatus {

    PLACED,

    ACCEPTED,

    READY,

    PICKED_UP,

    DELIVERED,

    CANCELLED;

    public boolean canTransitionTo(OrderStatus nextStatus) {

        return switch (this) {

            case PLACED ->
                    nextStatus == ACCEPTED
                            || nextStatus == CANCELLED;

            case ACCEPTED ->
                    nextStatus == READY
                            || nextStatus == CANCELLED;

            case READY ->
                    nextStatus == PICKED_UP;

            case PICKED_UP ->
                    nextStatus == DELIVERED;

            case DELIVERED, CANCELLED -> false;
        };
    }

    public boolean isTerminal() {

        return this == DELIVERED
                || this == CANCELLED;
    }
}