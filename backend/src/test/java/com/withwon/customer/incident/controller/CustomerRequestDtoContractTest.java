package com.withwon.customer.incident.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CustomerRequestDtoContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void deserializesSupplementApplicationUpdateUsingCus04FormShape() throws Exception {
        String json = """
                {
                  "applicationUpdates": [
                    {
                      "applicationId": 10,
                      "compensationForm": {
                        "applicant": {"name": "Hong Gil-dong"},
                        "applicationReason": "Unauthorized transfer"
                      }
                    }
                  ],
                  "message": "Updated form",
                  "evidenceVersionIds": [101],
                  "version": 3
                }
                """;

        SupplementResponseRequest request = objectMapper.readValue(json, SupplementResponseRequest.class);

        assertEquals(10L, request.applicationUpdates().get(0).applicationId());
        assertEquals("Hong Gil-dong",
                request.applicationUpdates().get(0).compensationForm().applicant().name());
        assertEquals("Unauthorized transfer",
                request.applicationUpdates().get(0).compensationForm().applicationReason());
    }

    @Test
    void deserializesAmendmentRequestWithApplicationAndEvidenceIds() throws Exception {
        String json = """
                {
                  "amendmentType": "ADD_TRANSACTION",
                  "applicationIds": [10],
                  "reason": "Add missing transfer",
                  "changes": {"victimAccountTransfers": []},
                  "evidenceVersionIds": [101, 102],
                  "version": 3
                }
                """;

        CustomerAmendmentRequest request = objectMapper.readValue(json, CustomerAmendmentRequest.class);

        assertEquals("ADD_TRANSACTION", request.amendmentType());
        assertEquals(1, request.applicationIds().size());
        assertEquals(2, request.evidenceVersionIds().size());
        assertNotNull(request.changes());
    }
}
