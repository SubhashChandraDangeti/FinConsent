package com.finconsent.bank;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BankModelsTest {
  @Test
  void syntheticTransactionsStayInsideRequestedRange() {
    var start = LocalDate.now().minusDays(20);
    var end = LocalDate.now();
    var result =
        BankModels.synthetic(
            new BankModels.Request(
                UUID.randomUUID(),
                BankModels.Scope.TRANSACTIONS,
                start,
                end,
                BankModels.Simulation.NONE));
    assertFalse(result.transactions().isEmpty());
    assertTrue(result.accountId().startsWith("SYN-"));
    assertTrue(
        result.transactions().stream()
            .allMatch(t -> !t.date().isBefore(start) && !t.date().isAfter(end)));
    assertEquals(2, result.balance().scale());
  }

  @Test
  void balanceScopeDoesNotReturnTransactions() {
    assertTrue(
        BankModels.synthetic(
                new BankModels.Request(
                    UUID.randomUUID(),
                    BankModels.Scope.BALANCES,
                    LocalDate.now(),
                    LocalDate.now(),
                    BankModels.Simulation.NONE))
            .transactions()
            .isEmpty());
  }
}
