package com.smartrestaurant.order.client.soap;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

/** Mirrors the ProcessPaymentResponse element of contracts/soap/payment.xsd. */
@XmlRootElement(name = "ProcessPaymentResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {"transactionId", "orderId", "status", "message", "processedAt"})
public class ProcessPaymentResponse {

    private String transactionId;
    private long orderId;
    private String status;      // APPROVED | REJECTED
    private String message;
    private String processedAt; // xs:dateTime kept as text

    public String getTransactionId() { return transactionId; }
    public long getOrderId() { return orderId; }
    public String getStatus() { return status; }
    public String getMessage() { return message; }
    public String getProcessedAt() { return processedAt; }
}
