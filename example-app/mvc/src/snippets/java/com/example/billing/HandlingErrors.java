package com.example.billing;

import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageAuthException;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.exception.PoliPageNetworkException;
import page.poli.sdk.exception.PoliPageRateLimitException;
import page.poli.sdk.exception.PoliPageValidationException;
import page.poli.sdk.input.RenderInput;

/** Tells the SDK's error categories apart. */
class HandlingErrors {

  byte[] render(PoliPageClient client, RenderInput input) {
    try {
      return client.render().pdf(input);
    } catch (PoliPageAuthException e) {
      // re-check POLI_PAGE_API_KEY
      throw e;
    } catch (PoliPageRateLimitException e) {
      // honour e.retryAfter()
      throw e;
    } catch (PoliPageValidationException e) {
      // surface e.code() to the user
      throw e;
    } catch (PoliPageNetworkException e) {
      // network/timeout — safe to retry the whole request
      throw e;
    } catch (PoliPageException e) {
      // anything else from the SDK (5xx)
      throw e;
    }
  }
}
