package com.example.billing;

import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.spring.event.PoliPageErrorEvent;

@Component
public class ReportPoliPageFailures {

  /** Your error tracker, behind a bean of your own. */
  public interface ErrorReporter {
    void report(Throwable error, Map<String, String> tags);
  }

  private final ErrorReporter errors;

  public ReportPoliPageFailures(ErrorReporter errors) {
    this.errors = errors;
  }

  @EventListener
  public void onError(PoliPageErrorEvent event) {
    PoliPageException ex = event.exception();
    errors.report(
        ex,
        Map.of(
            "poli.code", ex.code(),
            "poli.status", String.valueOf(ex.statusCode()),
            "poli.request_id", String.valueOf(ex.requestId())));
  }
}
