package Tomato_live.notification;

public enum NotificationType {

    ACCOUNT_SIGNED_IN,

    PASSWORD_CHANGED,

    ORDER_PLACED,

    PAYMENT_SUCCEEDED,

    RESTAURANT_ACCEPTED,

    FOOD_READY,

    RIDER_ASSIGNED,

    ORDER_PICKED_UP,

    ORDER_ARRIVED,

    ORDER_DELIVERED,

    ORDER_CANCELLED,

    REFUND_COMPLETED,

    CASHBACK_CREDITED,

    DAILY_CHECK_IN_REWARD,

    QUIZ_REWARD,

    WEEKLY_CHALLENGE_COMPLETED,

    WEEKLY_REWARD_CREDITED,

    DELIVERY_DELAYED,

    SYSTEM_ANNOUNCEMENT;

    // ==========================================
    // CUSTOMER VISIBLE NOTIFICATIONS
    // ==========================================

    public boolean isCustomerVisible() {

        return switch (this) {

            case ACCOUNT_SIGNED_IN,
                 PASSWORD_CHANGED,

                 PAYMENT_SUCCEEDED,

                 ORDER_ARRIVED,

                 ORDER_DELIVERED,

                 ORDER_CANCELLED,

                 DAILY_CHECK_IN_REWARD,

                 WEEKLY_REWARD_CREDITED,

                 QUIZ_REWARD -> true;

            default -> false;
        };
    }
}