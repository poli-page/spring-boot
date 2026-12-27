package com.example.billing;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.spring.PoliPageProperties;
import page.poli.sdk.spring.event.PoliPageErrorEvent;
import page.poli.sdk.spring.event.PoliPageRetryEvent;

@Configuration
public class EventPublishingClientConfig {

  @Bean
  PoliPageClient poliPageClient(PoliPageProperties props, ApplicationEventPublisher publisher) {
    PoliPageClient.Builder builder =
        PoliPageClient.builder()
            .apiKey(props.apiKey())
            .onRetry(event -> publisher.publishEvent(new PoliPageRetryEvent(this, event)))
            .onError(
                t -> {
                  if (t instanceof PoliPageException ppe) {
                    publisher.publishEvent(new PoliPageErrorEvent(this, ppe));
                  }
                });
    // Keep the poli-page.* settings of application.yml in effect.
    if (props.baseUrl() != null) {
      builder.baseUrl(props.baseUrl());
    }
    if (props.requestTimeout() != null) {
      builder.requestTimeout(props.requestTimeout());
    }
    if (props.retries().maxRetries() != null) {
      builder.maxRetries(props.retries().maxRetries());
    }
    if (props.retries().delay() != null) {
      builder.retryDelay(props.retries().delay());
    }
    return builder.build();
  }
}
