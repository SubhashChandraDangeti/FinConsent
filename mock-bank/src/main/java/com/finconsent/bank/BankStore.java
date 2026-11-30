package com.finconsent.bank;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class BankStore {
  public final Map<UUID, BankModels.Request> requests = new ConcurrentHashMap<>();
  public final Map<UUID, BankModels.Data> results = new ConcurrentHashMap<>();
}
