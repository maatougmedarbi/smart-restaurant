package com.smartrestaurant.order.config;

import com.smartrestaurant.order.client.soap.ProcessPaymentRequest;
import com.smartrestaurant.order.client.soap.ProcessPaymentResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webservices.client.HttpWebServiceMessageSenderBuilder;
import org.springframework.boot.webservices.client.WebServiceTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.ws.client.core.WebServiceTemplate;

import java.time.Duration;

/** SOAP client configuration: JAXB marshalling and explicit timeouts. */
@Configuration
public class PaymentClientConfig {

    @Bean
    public Jaxb2Marshaller paymentMarshaller() {
        Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
        marshaller.setClassesToBeBound(ProcessPaymentRequest.class, ProcessPaymentResponse.class);
        return marshaller;
    }

    @Bean
    public WebServiceTemplate paymentWebServiceTemplate(
            WebServiceTemplateBuilder builder,
            Jaxb2Marshaller paymentMarshaller,
            @Value("${payment.service.url}") String url,
            @Value("${payment.service.connect-timeout-ms}") long connectTimeoutMs,
            @Value("${payment.service.read-timeout-ms}") long readTimeoutMs) {
        return builder
                .messageSenders(new HttpWebServiceMessageSenderBuilder()
                        .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                        .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                        .build())
                .setDefaultUri(url)
                .setMarshaller(paymentMarshaller)
                .setUnmarshaller(paymentMarshaller)
                .build();
    }
}