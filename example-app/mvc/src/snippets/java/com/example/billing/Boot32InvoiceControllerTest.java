package com.example.billing;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import page.poli.sdk.PoliPageClient;

/** How InvoiceControllerTest declares the client before Spring Boot 3.4. */
@SuppressWarnings("removal") // @MockBean is deprecated from Spring Boot 3.4
@WebMvcTest(InvoiceController.class)
class Boot32InvoiceControllerTest {

  @Autowired MockMvc mvc;

  // #region mock-bean
  @MockBean PoliPageClient client;
  // #endregion mock-bean
}
