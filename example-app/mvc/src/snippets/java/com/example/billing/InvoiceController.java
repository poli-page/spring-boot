// #region invoice-controller
package com.example.billing;

import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.spring.web.PoliPageResponses;

@RestController
@RequestMapping("/invoices")
public class InvoiceController {

  private final PoliPageClient client;
  private final PoliPageResponses responses;

  public InvoiceController(PoliPageClient client, PoliPageResponses responses) {
    this.client = client;
    this.responses = responses;
  }

  // #region bytes
  @GetMapping(value = "/{id}.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
  public ResponseEntity<byte[]> invoice(@PathVariable String id) {
    byte[] pdf =
        client
            .render()
            .pdf(
                RenderInput.builder()
                    .project("billing")
                    .template("invoice")
                    .data(Map.of("invoiceNumber", id))
                    .build());
    return responses.bytes(pdf, "invoice-" + id + ".pdf");
  }
  // #endregion bytes
}
// #endregion invoice-controller
