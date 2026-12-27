package com.example.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import page.poli.sdk.spring.event.PoliPageErrorEvent;
import page.poli.sdk.spring.event.PoliPageRetryEvent;

@Component
public class PoliPageObservers {

  private static final Logger log = LoggerFactory.getLogger(PoliPageObservers.class);

  @EventListener
  public void onRetry(PoliPageRetryEvent event) {
    log.warn("retry attempt={} reason={}", event.sdkEvent().attempt(), event.sdkEvent().reason());
  }

  @EventListener
  public void onError(PoliPageErrorEvent event) {
    log.error(
        "gave up: code={} requestId={}", event.exception().code(), event.exception().requestId());
  }
}
