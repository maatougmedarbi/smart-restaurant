package com.smartrestaurant.payment.config;

import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.config.annotation.EnableWs;
import org.springframework.ws.config.annotation.WsConfigurerAdapter;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.server.endpoint.interceptor.PayloadValidatingInterceptor;
import org.springframework.ws.transport.http.MessageDispatcherServlet;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

import java.util.List;

/**
 * SOAP infrastructure:
 *  - MessageDispatcherServlet receives SOAP messages on /ws/*
 *  - the WSDL is GENERATED from the XSD and served at /ws/payment.wsdl (bean name "payment")
 *  - every incoming request (and outgoing response) is validated against the XSD
 */
@EnableWs
@Configuration
public class WebServiceConfig extends WsConfigurerAdapter {

    public static final String NAMESPACE_URI = "http://smartrestaurant.com/payment";

    @Bean
    public ServletRegistrationBean<MessageDispatcherServlet> messageDispatcherServlet(ApplicationContext context) {
        MessageDispatcherServlet servlet = new MessageDispatcherServlet();
        servlet.setApplicationContext(context);
        // The <soap:address> in the WSDL follows the host the client used (localhost, payment-service...)
        servlet.setTransformWsdlLocations(true);
        return new ServletRegistrationBean<>(servlet, "/ws/*");
    }

    /** The bean name "payment" gives the URL /ws/payment.wsdl. */
    @Bean(name = "payment")
    public DefaultWsdl11Definition paymentWsdlDefinition(XsdSchema paymentSchema) {
        DefaultWsdl11Definition definition = new DefaultWsdl11Definition();
        definition.setPortTypeName("PaymentPort");
        definition.setLocationUri("/ws");
        definition.setTargetNamespace(NAMESPACE_URI);
        // Each XxxRequest / XxxResponse pair of the XSD becomes one WSDL operation:
        // ProcessPayment and VerifyPayment
        definition.setSchema(paymentSchema);
        return definition;
    }

    @Bean
    public XsdSchema paymentSchema() {
        return new SimpleXsdSchema(new ClassPathResource("xsd/payment.xsd"));
    }

    /**
     * Rejects any message that does not match the XSD (missing element, wrong type, unknown method...)
     * with a SOAP Client fault, before our code is even called.
     */
    @Override
    public void addInterceptors(List<EndpointInterceptor> interceptors) {
        PayloadValidatingInterceptor validatingInterceptor = new PayloadValidatingInterceptor();
        validatingInterceptor.setValidateRequest(true);
        validatingInterceptor.setValidateResponse(true);
        validatingInterceptor.setXsdSchema(paymentSchema());
        // Same "CODE: message" format as our business faults, so the Order Service can parse every fault
        validatingInterceptor.setFaultStringOrReason("INVALID_REQUEST: request does not match the payment XSD");
        interceptors.add(validatingInterceptor);
    }
}
