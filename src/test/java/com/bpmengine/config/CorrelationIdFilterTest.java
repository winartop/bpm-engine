package com.bpmengine.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<String> mdcDuringChain = new AtomicReference<>();

    @Test
    void generatesIdWhenHeaderMissing() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), response,
                (req, res) -> mdcDuringChain.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        String id = response.getHeader(CorrelationIdFilter.HEADER);
        assertThat(UUID.fromString(id)).isNotNull();
        assertThat(mdcDuringChain.get()).isEqualTo(id);
    }

    @Test
    void reusesValidIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER, "upstream-trace_42.a");

        filter.doFilter(request, response, (req, res) -> mdcDuringChain.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("upstream-trace_42.a");
        assertThat(mdcDuringChain.get()).isEqualTo("upstream-trace_42.a");
    }

    /** The header is written to every log line, so unsafe values must never reach the MDC (log injection). */
    @ParameterizedTest
    @ValueSource(strings = {"", "abc\nFAKE LOG LINE", "a b", "<script>",
            "0123456789012345678901234567890123456789012345678901234567890123456789"})
    void replacesUnsafeOrOversizedIdWithGeneratedOne(String unsafe) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER, unsafe);

        filter.doFilter(request, response, (req, res) -> { });

        String id = response.getHeader(CorrelationIdFilter.HEADER);
        assertThat(id).isNotEqualTo(unsafe);
        assertThat(UUID.fromString(id)).isNotNull();
    }

    @Test
    void clearsMdcAfterRequest() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> { });

        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }
}
