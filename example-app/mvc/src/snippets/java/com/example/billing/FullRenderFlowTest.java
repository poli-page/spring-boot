package com.example.billing;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FullRenderFlowTest {

  static WireMockServer wiremock;

  @Autowired TestRestTemplate rest;

  @DynamicPropertySource
  static void poliPageBaseUrl(DynamicPropertyRegistry registry) {
    wiremock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    wiremock.start();
    registry.add("poli-page.base-url", wiremock::baseUrl);
    registry.add("poli-page.api-key", () -> "pp_sandbox_0123456789abcdef0123456789abcdef");
  }

  @AfterAll
  static void stopWiremock() {
    wiremock.stop();
  }

  @Test
  void controllerReturnsPdfFromStubbedApi() {
    wiremock.stubFor(
        post("/v1/render")
            .willReturn(
                okJson(
                    """
                    {
                      "documentId": "doc_x",
                      "presignedPdfUrl": "%s/files/doc_x.pdf"
                    }
                    """
                        .formatted(wiremock.baseUrl()))));
    wiremock.stubFor(
        get("/files/doc_x.pdf")
            .willReturn(
                aResponse().withHeader("Content-Type", "application/pdf").withBody("%PDF-fake")));

    byte[] body = rest.getForObject("/invoices/123.pdf", byte[].class);

    assertThat(new String(body, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-fake");
  }
}
