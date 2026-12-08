package com.insureflow.common.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void cleanMdc() {
        MDC.clear();
    }

    @Test
    void generatesCorrelationIdWhenMissingAndCleansMdc() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInsideChain = new AtomicReference<>();

        FilterChain chain = (req, res) -> mdcInsideChain.set(MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID));
        filter.doFilter(request, response, chain);

        assertThat(mdcInsideChain.get()).isNotBlank();
        assertThat(response.getHeader(InsureFlowHeaders.CORRELATION_ID_HEADER)).isEqualTo(mdcInsideChain.get());
        assertThat(MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID)).isNull();
    }

    @Test
    void propagatesAndSanitizesIncomingCorrelationId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(InsureFlowHeaders.CORRELATION_ID_HEADER, "req-123\r\n-abc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInsideChain = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> mdcInsideChain.set(MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID)));

        assertThat(mdcInsideChain.get()).isEqualTo("req-123-abc");
        assertThat(response.getHeader(InsureFlowHeaders.CORRELATION_ID_HEADER)).isEqualTo("req-123-abc");
    }
}
