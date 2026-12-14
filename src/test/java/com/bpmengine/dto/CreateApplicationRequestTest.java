package com.bpmengine.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CreateApplicationRequestTest {

    private final ObjectMapper json = new ObjectMapper();

    private String serialized(String amount) throws Exception {
        return json.writeValueAsString(
                new CreateApplicationRequest("Jane Doe", "3171000000000001", new BigDecimal(amount), 24));
    }

    @Test
    void amountScaleDoesNotChangeSerializedForm() throws Exception {
        assertThat(serialized("100")).isEqualTo(serialized("100.00"));
    }
}
