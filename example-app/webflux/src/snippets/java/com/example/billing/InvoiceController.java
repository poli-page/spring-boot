package com.example.billing;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.spring.reactive.PoliPageReactiveResponses;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/invoices")
public class InvoiceController {

  private final PoliPageClient client;
  private final PoliPageReactiveResponses responses;

  public InvoiceController(PoliPageClient client, PoliPageReactiveResponses responses) {
    this.client = client;
    this.responses = responses;
  }

  @GetMapping("/{id}.pdf")
  public Mono<ResponseEntity<byte[]>> invoice(@PathVariable String id) {
    CompletableFuture<byte[]> future =
        client
            .renderAsync()
            .pdf(
                RenderInput.builder()
                    .project("billing")
                    .template("invoice")
                    .data(Map.of("invoiceNumber", id))
                    .build());
    return responses.bytes(future, "invoice-" + id + ".pdf");
  }
}
