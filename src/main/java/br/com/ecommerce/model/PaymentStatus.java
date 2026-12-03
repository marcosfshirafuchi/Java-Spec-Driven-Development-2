package br.com.ecommerce.model;

public enum PaymentStatus {
    AWAITING_CONFIRMATION,
    PAID,
    CANCELED,
    REFUND_PENDING,
    REFUNDED;

    /**
     * Define o estado do pagamento quando o pedido associado é cancelado.
     */
    public PaymentStatus statusOnOrderCancellation() {
        return switch (this) {
            case AWAITING_CONFIRMATION -> CANCELED;
            case PAID -> REFUND_PENDING;
            case CANCELED, REFUND_PENDING, REFUNDED -> this;
        };
    }

    public boolean canConfirmRefund() {
        return this == REFUND_PENDING;
    }

    public boolean isAlreadyRefunded() {
        return this == REFUNDED;
    }
}
