package com.smartrestaurant.order.client.soap;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

import java.math.BigDecimal;

/** Mirrors the ProcessPaymentRequest element of contracts/soap/payment.xsd. */
@XmlRootElement(name = "ProcessPaymentRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {"orderId", "customerId", "amount", "currency", "method"})
public class ProcessPaymentRequest {

    private long orderId;
    private String customerId;
    private BigDecimal amount;
    private String currency;
    private String method;

    public ProcessPaymentRequest() {
    }

    public ProcessPaymentRequest(long orderId, String customerId, BigDecimal amount, String currency, String method) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.amount = amount;
        this.currency = currency;
        this.method = method;
    }

    public long getOrderId() { return orderId; }
    public String getCustomerId() { return customerId; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getMethod() { return method; }
}
