package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.payment.controller.PaymentWebhookController;
import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.webhook.PaymentWebhookService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PaymentWebhookControllerTest {

    @Test
    void passesFormEncodedBayarcashCallbackToProviderVerifierWithoutRewritingIt() throws Exception {
        PaymentWebhookService service = mock(PaymentWebhookService.class);
        UUID paymentId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        when(service.process(eq("bayarcash"), eq("transaction_id=trx_123&status=3"), anyMap()))
            .thenReturn(new PaymentWebhookResponse(
                "bayarcash:trx_123:3",
                paymentId,
                PaymentStatus.SUCCESS,
                OrderStatus.PAYMENT_CONFIRMED,
                false
            ));
        MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PaymentWebhookController(service))
            .build();

        mockMvc.perform(post("/api/v1/webhooks/payments/bayarcash")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .content("transaction_id=trx_123&status=3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.providerEventId").value("bayarcash:trx_123:3"))
            .andExpect(jsonPath("$.paymentStatus").value("SUCCESS"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(service).process(eq("bayarcash"), payload.capture(), anyMap());
        assertThat(payload.getValue()).isEqualTo("transaction_id=trx_123&status=3");
    }
}
