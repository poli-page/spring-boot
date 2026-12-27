package com.example.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import page.poli.sdk.spring.event.PoliPageRetryEvent;

@Component
public class LogPoliPageRetries {

  private static final Logger log = LoggerFactory.getLogger(LogPoliPageRetries.class);

  @EventListener
  public void onRetry(PoliPageRetryEvent event) {
    log.warn(
        "Poli Page retry attempt={} delay={} reason={} status={}",
        event.sdkEvent().attempt(),
        event.sdkEvent().delay(),
        event.sdkEvent().reason(),
        event.sdkEvent().statusCode());
  }
}
