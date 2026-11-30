package com.finconsent.controller;

import com.finconsent.dto.Api;
import com.finconsent.entity.Role;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.*;
import com.finconsent.security.CurrentUser;
import com.finconsent.service.*;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AdminController {
  private final UserRepository users;
  private final AuditLogRepository audit;
  private final CurrentUser actor;
  private final ConsentService consents;
  private final DataRequestService requests;

  public AdminController(
      UserRepository users,
      AuditLogRepository audit,
      CurrentUser actor,
      ConsentService consents,
      DataRequestService requests) {
    this.users = users;
    this.audit = audit;
    this.actor = actor;
    this.consents = consents;
    this.requests = requests;
  }

  @GetMapping("/admin/users")
  public List<Api.UserView> users() {
    return users.findAll().stream().map(Api.UserView::of).toList();
  }

  @GetMapping("/admin/consents")
  public List<Api.ConsentView> consents() {
    return consents.list(actor.get());
  }

  @GetMapping("/admin/data-requests")
  public List<Api.RequestView> requests() {
    return requests.list(actor.get());
  }

  @GetMapping("/admin/audit-logs")
  public List<Api.AuditView> audit() {
    return audit.findTop200ByOrderByCreatedAtDesc().stream().map(Api.AuditView::of).toList();
  }

  @GetMapping("/audit-logs")
  @Transactional(readOnly = true)
  public List<Api.AuditView> customerAudit() {
    var u = actor.get();
    if (u.role != Role.CUSTOMER) throw ApiException.forbidden();
    return audit.forCustomer(u.id).stream().map(Api.AuditView::of).toList();
  }
}
