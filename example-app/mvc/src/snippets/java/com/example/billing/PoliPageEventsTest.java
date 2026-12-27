package com.example.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import page.poli.sdk.RetryEvent;
import page.poli.sdk.spring.PoliPageEventBridge;
import page.poli.sdk.spring.event.PoliPageRetryEvent;

@SpringBootTest
@RecordApplicationEvents
class PoliPageEventsTest {

  @Autowired ApplicationEvents events;
  @Autowired PoliPageEventBridge bridge;

  @Test
  void retryEventPublishedFromBridge() {
    bridge.onRetry(new RetryEvent(1, Duration.ofMillis(500), 502, "5xx"));

    assertThat(events.stream(PoliPageRetryEvent.class))
        .singleElement()
        .satisfies(
            e -> {
              assertThat(e.sdkEvent().attempt()).isEqualTo(1);
              assertThat(e.sdkEvent().reason()).isEqualTo("5xx");
            });
  }
}
