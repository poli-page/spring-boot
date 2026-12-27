package com.example.billing;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import page.poli.sdk.spring.PoliPageAutoConfiguration;
import page.poli.sdk.spring.web.PoliPageWebMvcAutoConfiguration;

@SpringBootApplication(
    exclude = {
      PoliPageAutoConfiguration.class,
      PoliPageWebMvcAutoConfiguration.class,
    })
public class MyApplication {}
