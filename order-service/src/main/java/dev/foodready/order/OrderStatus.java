package dev.foodready.order;

public enum OrderStatus {
    NEW, PREPARING, READY, COMPLETED, CANCELLED;

    boolean canMoveTo(OrderStatus target) {
        return switch (this) {
            case NEW -> target == PREPARING || target == CANCELLED;
            case PREPARING -> target == READY || target == CANCELLED;
            case READY -> target == COMPLETED;
            case COMPLETED, CANCELLED -> false;
        };
    }
}
