package com.smartrestaurant.payment.endpoint;

import com.smartrestaurant.payment.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.ws.test.server.MockWebServiceClient;
import org.springframework.xml.transform.StringSource;

import javax.xml.transform.Source;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.ws.test.server.RequestCreators.withPayload;
import static org.springframework.ws.test.server.ResponseMatchers.clientOrSenderFault;
import static org.springframework.ws.test.server.ResponseMatchers.noFault;
import static org.springframework.ws.test.server.ResponseMatchers.validPayload;
import static org.springframework.ws.test.server.ResponseMatchers.xpath;

/**
 * Integration tests: the whole application starts on the in-memory H2 database ('test' profile).
 * - MockWebServiceClient sends real SOAP payloads through Spring WS (XSD validation, endpoint, faults)
 * - TestRestTemplate calls the real HTTP server, to check the WSDL and a SOAP Fault over HTTP
 * Each test uses its own orderId so the tests do not depend on each other.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PaymentEndpointIntegrationTest {

    private static final Map<String, String> NS = Map.of("pay", "http://smartrestaurant.com/payment");
    private static final ClassPathResource XSD = new ClassPathResource("xsd/payment.xsd");

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private TestRestTemplate restTemplate;

    private MockWebServiceClient client;

    @BeforeEach
    void setUp() {
        client = MockWebServiceClient.createClient(applicationContext);
    }

    private static Source processRequest(long orderId, String customerId, String amount, String method) {
        return new StringSource("""
                <pay:ProcessPaymentRequest xmlns:pay="http://smartrestaurant.com/payment">
                  <pay:orderId>%d</pay:orderId>
                  <pay:customerId>%s</pay:customerId>
                  <pay:amount>%s</pay:amount>
                  <pay:currency>TND</pay:currency>
                  <pay:method>%s</pay:method>
                </pay:ProcessPaymentRequest>
                """.formatted(orderId, customerId, amount, method));
    }

    private static Source verifyRequest(String transactionId) {
        return new StringSource("""
                <pay:VerifyPaymentRequest xmlns:pay="http://smartrestaurant.com/payment">
                  <pay:transactionId>%s</pay:transactionId>
                </pay:VerifyPaymentRequest>
                """.formatted(transactionId));
    }

    @Test
    void processPayment_validRequest_returnsApprovedTransaction() throws Exception {
        client.sendRequest(withPayload(processRequest(1001, "customer-1", "31.50", "CARD")))
                .andExpect(noFault())
                .andExpect(validPayload(XSD))
                .andExpect(xpath("/pay:ProcessPaymentResponse/pay:status", NS).evaluatesTo("APPROVED"))
                .andExpect(xpath("/pay:ProcessPaymentResponse/pay:orderId", NS).evaluatesTo("1001"))
                .andExpect(xpath("starts-with(/pay:ProcessPaymentResponse/pay:transactionId, 'TX-')", NS)
                        .evaluatesTo(true));
    }

    @Test
    void processPayment_aboveMaxAmount_isRejectedWithoutFault() throws Exception {
        client.sendRequest(withPayload(processRequest(1002, "customer-1", "600.00", "CARD")))
                .andExpect(noFault())
                .andExpect(xpath("/pay:ProcessPaymentResponse/pay:status", NS).evaluatesTo("REJECTED"));
    }

    @Test
    void processPayment_zeroAmount_returnsInvalidAmountFault() throws Exception {
        client.sendRequest(withPayload(processRequest(1003, "customer-1", "0", "CARD")))
                .andExpect(clientOrSenderFault("INVALID_AMOUNT: amount must be greater than 0"));
    }

    @Test
    void processPayment_unknownMethod_isRejectedByXsdValidation() throws Exception {
        client.sendRequest(withPayload(processRequest(1004, "customer-1", "10.00", "BITCOIN")))
                .andExpect(clientOrSenderFault("INVALID_REQUEST: request does not match the payment XSD"));
    }

    @Test
    void processPayment_sameOrderTwice_returnsTheSameTransaction() throws Exception {
        client.sendRequest(withPayload(processRequest(1005, "customer-1", "31.50", "CARD")))
                .andExpect(noFault());
        String firstTransactionId = paymentRepository.findByOrderId(1005L).orElseThrow().getTransactionId();

        client.sendRequest(withPayload(processRequest(1005, "customer-1", "31.50", "CARD")))
                .andExpect(noFault())
                .andExpect(xpath("/pay:ProcessPaymentResponse/pay:transactionId", NS)
                        .evaluatesTo(firstTransactionId));
    }

    @Test
    void verifyPayment_returnsTheStoredTransaction() throws Exception {
        client.sendRequest(withPayload(processRequest(1006, "customer-1", "31.50", "WALLET")))
                .andExpect(noFault());
        String transactionId = paymentRepository.findByOrderId(1006L).orElseThrow().getTransactionId();

        client.sendRequest(withPayload(verifyRequest(transactionId)))
                .andExpect(noFault())
                .andExpect(validPayload(XSD))
                .andExpect(xpath("/pay:VerifyPaymentResponse/pay:status", NS).evaluatesTo("APPROVED"))
                .andExpect(xpath("/pay:VerifyPaymentResponse/pay:orderId", NS).evaluatesTo("1006"))
                .andExpect(xpath("/pay:VerifyPaymentResponse/pay:amount", NS).evaluatesTo("31.50"))
                .andExpect(xpath("/pay:VerifyPaymentResponse/pay:currency", NS).evaluatesTo("TND"));
    }

    @Test
    void verifyPayment_unknownTransaction_returnsTransactionNotFoundFault() throws Exception {
        client.sendRequest(withPayload(verifyRequest("TX-does-not-exist")))
                .andExpect(clientOrSenderFault("TRANSACTION_NOT_FOUND: no payment with transactionId TX-does-not-exist"));
    }

    @Test
    void wsdl_isGeneratedAndServedWithBothOperations() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/ws/payment.wsdl", String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody())
                .contains("PaymentPort")
                .contains("name=\"ProcessPayment\"")
                .contains("name=\"VerifyPayment\"");
    }

    @Test
    void soapFaultOverRealHttp_hasClientFaultCodeAndCodeInFaultString() throws Exception {
        String envelope = """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                                  xmlns:pay="http://smartrestaurant.com/payment">
                  <soapenv:Header/>
                  <soapenv:Body>
                    <pay:ProcessPaymentRequest>
                      <pay:orderId>1007</pay:orderId>
                      <pay:customerId>customer-1</pay:customerId>
                      <pay:amount>-5.00</pay:amount>
                      <pay:currency>TND</pay:currency>
                      <pay:method>CASH</pay:method>
                    </pay:ProcessPaymentRequest>
                  </soapenv:Body>
                </soapenv:Envelope>
                """;
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_XML);

        ResponseEntity<String> response = restTemplate.postForEntity("/ws", new HttpEntity<>(envelope, headers),
                String.class);

        // SOAP 1.1: a fault is returned with HTTP 500
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody())
                .contains("SOAP-ENV:Client")
                .contains("INVALID_AMOUNT: amount must be greater than 0");
    }
}
