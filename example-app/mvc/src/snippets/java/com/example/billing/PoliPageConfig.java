package com.example.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.spring.PoliPageProperties;

@Configuration
public class PoliPageConfig {

  private static final Logger log = LoggerFactory.getLogger(PoliPageConfig.class);

  @Bean
  PoliPageClient poliPageClient(PoliPageProperties props) {
    return PoliPageClient.builder()
        .apiKey(props.apiKey())
        .onError(error -> log.error("Poli Page call failed", error))
        .build();
  }
}
