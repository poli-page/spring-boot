package com.example.billing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.Render;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.spring.web.PoliPageResponses;

@WebMvcTest(InvoiceController.class)
@Import(
    PoliPageResponses.class) // the real helper; the SDK auto-configuration stays out of the slice
class InvoiceControllerTest {

  @Autowired MockMvc mvc;
  @MockitoBean PoliPageClient client;

  @Test
  void rendersInvoicePdf() throws Exception {
    byte[] pdf = "%PDF-1.4 fake-bytes".getBytes(StandardCharsets.ISO_8859_1);
    Render render = mock(Render.class);
    when(client.render()).thenReturn(render);
    when(render.pdf(any(RenderInput.class))).thenReturn(pdf);

    mvc.perform(get("/invoices/123.pdf"))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "application/pdf"))
        .andExpect(
            header()
                .string(
                    "Content-Disposition", Matchers.containsString("filename=\"invoice-123.pdf\"")))
        .andExpect(content().bytes(pdf));
  }
}
