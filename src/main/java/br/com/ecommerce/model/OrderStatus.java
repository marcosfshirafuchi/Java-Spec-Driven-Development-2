package br.com.ecommerce.model;

public enum OrderStatus {
    PENDING,
    PAID,
    PACKING,
    SHIPPED,
    DELIVERED,
    CANCELED;

    /**
     * Valida transições operacionais de avanço permitidas ao ADMIN (PAID -> PACKING -> SHIPPED).
     */
    public boolean canTransitionToAdmin(OrderStatus target) {
        if (target == null) {
            return false;
        }
        return (this == PAID && target == PACKING)
                || (this == PACKING && target == SHIPPED);
    }

    /**
     * Apenas pedidos enviados podem ser marcados como entregues pelo cliente titular.
     */
    public boolean canDeliver() {
        return this == SHIPPED;
    }

    /**
     * Verifica se o ator informado tem permissão para cancelar o pedido neste estado.
     */
    public boolean isCancelableBy(Role role) {
        if (role == null) {
            return false;
        }
        return switch (this) {
            case PENDING -> role == Role.USER || role == Role.ADMIN;
            case PAID, PACKING -> role == Role.ADMIN;
            case SHIPPED, DELIVERED, CANCELED -> false;
        };
    }

    /**
     * Indica se o cancelamento a partir deste estado deve restaurar o estoque dos itens.
     */
    public boolean restoresStockOnCancel() {
        return this == PENDING || this == PAID || this == PACKING;
    }
}
