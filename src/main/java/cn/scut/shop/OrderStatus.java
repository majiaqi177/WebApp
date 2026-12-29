package cn.scut.shop;

public enum OrderStatus {
    PENDING_PAYMENT("待付款"), PAID("待发货"), SHIPPED("待收货"), COMPLETED("已完成");
    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
