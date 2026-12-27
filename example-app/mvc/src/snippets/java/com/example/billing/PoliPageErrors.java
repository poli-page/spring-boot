package com.example.billing;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import page.poli.sdk.exception.ErrorPayload;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.spring.PoliPageExceptionHandler;

/** Keeps the starter's answer to SDK errors in an application that has a catch-all advice. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class PoliPageErrors {

  private final PoliPageExceptionHandler poliPage;

  PoliPageErrors(PoliPageExceptionHandler poliPage) {
    this.poliPage = poliPage;
  }

  @ExceptionHandler(PoliPageException.class)
  ResponseEntity<ErrorPayload> handle(PoliPageException e) {
    return poliPage.handlePoliPageException(e);
  }
}
