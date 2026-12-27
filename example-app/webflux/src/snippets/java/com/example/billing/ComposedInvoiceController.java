package com.example.billing;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.spring.reactive.PoliPageReactiveResponses;
import reactor.core.publisher.Mono;

/** An invoice whose data comes from two other reactive sources. */
@RestController
public class ComposedInvoiceController {

  /** Your own types and services. */
  public record Customer(String name) {}

  public record LineItem(String label, int cents) {}

  public interface CustomerService {
    Mono<Customer> findByInvoice(String id);
  }

  public interface LineItemService {
    Mono<List<LineItem>> forInvoice(String id);
  }

  private final PoliPageClient client;
  private final PoliPageReactiveResponses responses;
  private final CustomerService customerService;
  private final LineItemService lineItemService;

  public ComposedInvoiceController(
      PoliPageClient client,
      PoliPageReactiveResponses responses,
      CustomerService customerService,
      LineItemService lineItemService) {
    this.client = client;
    this.responses = responses;
    this.customerService = customerService;
    this.lineItemService = lineItemService;
  }

  // #region compose
  @GetMapping("/{id}/invoice.pdf")
  public Mono<ResponseEntity<byte[]>> invoice(@PathVariable String id) {
    Mono<Customer> customer = customerService.findByInvoice(id);
    Mono<List<LineItem>> lines = lineItemService.forInvoice(id);

    return Mono.zip(customer, lines)
        .flatMap(
            tuple -> {
              CompletableFuture<byte[]> pdf =
                  client
                      .renderAsync()
                      .pdf(
                          RenderInput.builder()
                              .project("billing")
                              .template("invoice")
                              .data(
                                  Map.of(
                                      "invoiceNumber", id,
                                      "customer", tuple.getT1(),
                                      "lines", tuple.getT2()))
                              .build());
              return responses.bytes(pdf, "invoice-" + id + ".pdf");
            });
  }
  // #endregion compose
}
