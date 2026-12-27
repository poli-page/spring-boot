package com.example.billing;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import page.poli.sdk.spring.event.PoliPageErrorEvent;

@Component
public class SlackAlerts {

  /** Your Slack client, behind a bean of your own. */
  public interface SlackClient {
    void post(String channel, String message);
  }

  private final SlackClient slack;

  public SlackAlerts(SlackClient slack) {
    this.slack = slack;
  }

  @Async
  @EventListener
  public void onError(PoliPageErrorEvent event) {
    slack.post("#alerts", "Poli Page failed: " + event.exception().code());
  }
}
