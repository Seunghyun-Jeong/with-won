package com.withwon.customer.application.controller;

import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.checkitem.CheckItemConfigProjection;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomerApplicationConfigResponseTest {

    @Test
    void mapsCheckItemsToConfigurationResponse() {
        CustomerApplicationProperties properties = new CustomerApplicationProperties();
        properties.setSchemaVersion("v1");

        CheckItemConfigProjection item = mock(CheckItemConfigProjection.class);
        when(item.getItemCode()).thenReturn("CHECK-01");
        when(item.getQuestion()).thenReturn("question");
        when(item.getAnswerType()).thenReturn("BOOLEAN");
        when(item.getAnswerOptions()).thenReturn("[]");
        when(item.getRequired()).thenReturn(true);
        when(item.getScope()).thenReturn("CUSTOMER");

        var response = CustomerApplicationConfigResponse.from(properties, List.of(item));

        assertEquals("v1", response.schemaVersion());
        assertEquals("CHECK-01", response.checkItems().get(0).itemCode());
        assertEquals(true, response.checkItems().get(0).required());
    }

    @Test
    void 동의_문구와_버전은_ConsentType_값으로_낸다() {
        CustomerApplicationProperties properties = new CustomerApplicationProperties();
        properties.setSchemaVersion("v1");

        var response = CustomerApplicationConfigResponse.from(properties, List.of());

        assertEquals(1, response.consentForms().size());
        var form = response.consentForms().get(0);
        assertEquals("EXTERNAL_AI", form.consentType());
        assertEquals(ConsentType.EXTERNAL_AI.getPolicyVersion(), form.consentVersion());
        assertEquals(ConsentType.EXTERNAL_AI.getPolicyText(), form.content());
    }
}
