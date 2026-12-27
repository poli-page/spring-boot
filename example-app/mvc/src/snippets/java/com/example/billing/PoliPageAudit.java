package com.example.billing;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.spring.event.PoliPageErrorEvent;

@Component
public class PoliPageAudit {

  /** Your audit table. */
  public interface AuditRepository {
    void save(PoliPageException error);
  }

  private final AuditRepository audit;

  public PoliPageAudit(AuditRepository audit) {
    this.audit = audit;
  }

  @TransactionalEventListener
  public void onError(PoliPageErrorEvent event) {
    audit.save(event.exception());
  }
}
