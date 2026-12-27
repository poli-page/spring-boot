package com.example.billing;

import static org.springframework.web.reactive.function.server.RequestPredicates.GET;
import static org.springframework.web.reactive.function.server.RouterFunctions.route;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerResponse;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.spring.reactive.PoliPageReactiveResponses;

@Configuration
public class PoliPageRoutes {

  @Bean
  RouterFunction<ServerResponse> routes(
      PoliPageClient client, PoliPageReactiveResponses responses) {
    return route(
        GET("/invoice.pdf"),
        req -> {
          CompletableFuture<byte[]> pdf =
              client
                  .renderAsync()
                  .pdf(
                      RenderInput.builder()
                          .project("billing")
                          .template("invoice")
                          .data(Map.of("invoiceNumber", req.queryParam("number").orElse("INV-1")))
                          .build());

          return responses
              .bytes(pdf, "invoice.pdf")
              .flatMap(
                  entity ->
                      ServerResponse.status(entity.getStatusCode())
                          .headers(h -> h.putAll(entity.getHeaders()))
                          .bodyValue(entity.getBody()));
        });
  }
}
