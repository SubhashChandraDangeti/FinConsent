package com.finconsent.bank;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class BankModels {
  private BankModels() {}

  public enum Scope {
    BALANCES,
    TRANSACTIONS
  }

  public enum Simulation {
    NONE,
    FAIL,
    TIMEOUT,
    UNAVAILABLE,
    DUPLICATE
  }

  public record Request(
      @NotNull UUID requestId,
      @NotNull Scope scope,
      @NotNull LocalDate fromDate,
      @NotNull LocalDate toDate,
      @NotNull Simulation simulation) {}

  public record Transaction(
      LocalDate date, String type, BigDecimal amount, String merchant, String description) {}

  public record Data(
      UUID requestId,
      String accountId,
      String currency,
      BigDecimal balance,
      List<Transaction> transactions) {}

  public record Event(UUID eventId, UUID requestId, String eventType, Instant timestamp) {}

  public static Data synthetic(Request r) {
    List<Transaction> transactions = new ArrayList<>();
    if (r.scope() == Scope.TRANSACTIONS) {
      String[] names = {
        "Synthetic Payroll Ltd", "Demo Groceries", "Metro Transit", "Sample Utilities"
      };
      for (LocalDate day = r.fromDate();
          !day.isAfter(r.toDate()) && transactions.size() < 60;
          day = day.plusDays(3)) {
        int index = transactions.size() % 4;
        transactions.add(
            new Transaction(
                day,
                index == 0 ? "CREDIT" : "DEBIT",
                new BigDecimal(index == 0 ? "45000.00" : "1249.50"),
                names[index],
                index == 0 ? "Synthetic salary credit" : "Synthetic purchase"));
      }
    }
    return new Data(
        r.requestId(),
        "SYN-" + r.requestId().toString().substring(0, 8),
        "INR",
        new BigDecimal("82540.75"),
        transactions);
  }
}
