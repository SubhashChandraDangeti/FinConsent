import React, { useState, useEffect, useCallback, useRef } from "react";
import { createRoot } from "react-dom/client";
import "./style.css";

function localDateTime(date) {
  const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 16);
}

// Keep the demo token in memory; a page reload deliberately requires login again.
function App() {
  const [session, setSession] = useState(null),
    [email, setEmail] = useState("lender@finconsent.demo"),
    [password, setPassword] = useState("");
  const [consents, setConsents] = useState([]),
    [requests, setRequests] = useState([]),
    [audit, setAudit] = useState([]),
    [users, setUsers] = useState([]);
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [loading, setLoading] = useState(false),
    [tab, setTab] = useState("Overview"),
    [financial, setFinancial] = useState(null),
    [notice, setNotice] = useState("");
  const [customerId, setCustomerId] = useState(""),
    [purpose, setPurpose] = useState("Loan eligibility assessment"),
    [scope, setScope] = useState("TRANSACTIONS");
  const [fromDate, setFromDate] = useState(
      new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10),
    ),
    [toDate, setToDate] = useState(new Date().toISOString().slice(0, 10));
  const [expiresAt, setExpiresAt] = useState(
      localDateTime(new Date(Date.now() + 86400000)),
    ),
    [simulation, setSimulation] = useState("NONE");
  const [pendingKeys, setPendingKeys] = useState({});
  const sessionRequests = useRef(new AbortController());
  const endSession = useCallback(() => {
    sessionRequests.current.abort();
    sessionRequests.current = new AbortController();
    setSession(null);
    setFinancial(null);
    setAudit([]);
    setRequests([]);
    setConsents([]);
    setUsers([]);
    setCustomerId("");
    setPurpose("Loan eligibility assessment");
    setError("");
    setNotice("");
    setPendingKeys({});
    setBusy(false);
    setLoading(false);
  }, []);
  const sessionSignal = sessionRequests.current.signal;
  const call = useCallback(
    async (path, options = {}) => {
      sessionSignal.throwIfAborted();
      const response = await fetch("/api" + path, {
        ...options,
        signal: sessionSignal,
        headers: {
          "Content-Type": "application/json",
          ...(session ? { Authorization: "Bearer " + session.token } : {}),
          ...options.headers,
        },
      });
      const data = await response.json().catch(() => ({}));
      sessionSignal.throwIfAborted();
      if (!response.ok) {
        if (response.status === 401 && session) endSession();
        throw new Error(
          `${data.message || "Request failed"} (${response.status}) · ${data.correlationId || response.headers.get("X-Correlation-ID") || ""}`,
        );
      }
      return data;
    },
    [endSession, session, sessionSignal],
  );
  const refresh = useCallback(async () => {
    if (!session) return;
    setLoading(true);
    try {
      const role = session.user.role;
      const c = await call("/consents");
      setConsents(c);
      if (role === "CUSTOMER") setAudit(await call("/audit-logs"));
      else setRequests(await call("/data-requests"));
      if (role === "ADMIN") {
        setUsers(await call("/admin/users"));
        setAudit(await call("/admin/audit-logs"));
      }
    } catch (e) {
      if (!sessionSignal.aborted) setError(e.message);
    } finally {
      if (!sessionSignal.aborted) setLoading(false);
    }
  }, [call, session, sessionSignal]);
  useEffect(() => {
    refresh();
  }, [refresh]);
  useEffect(() => {
    if (!requests.some((r) => ["PENDING", "PROCESSING"].includes(r.status)))
      return;
    const timer = setInterval(refresh, 2500);
    return () => clearInterval(timer);
  }, [requests, refresh]);
  async function action(fn) {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await fn();
      await refresh();
    } catch (e) {
      if (!sessionSignal.aborted) setError(e.message);
    } finally {
      if (!sessionSignal.aborted) setBusy(false);
    }
  }
  async function login(e) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      setSession(
        await call("/auth/login", {
          method: "POST",
          body: JSON.stringify({ email, password }),
        }),
      );
      setTab("Overview");
      setFinancial(null);
      setConsents([]);
      setRequests([]);
      setAudit([]);
      setPassword("");
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function createConsent(e) {
    e.preventDefault();
    await action(async () => {
      await call("/consents", {
        method: "POST",
        body: JSON.stringify({
          customerId,
          purpose,
          scope,
          fromDate,
          toDate,
          expiresAt: new Date(expiresAt).toISOString(),
        }),
      });
      setNotice("Consent request sent to the customer.");
      setTab("Consents");
    });
  }
  async function retrieve(c) {
    await action(async () => {
      const payload = {
        consentId: c.id,
        scope: c.scope,
        fromDate: c.fromDate,
        toDate: c.toDate,
        simulation,
      };
      const identity = JSON.stringify(payload);
      const key = pendingKeys[identity] || crypto.randomUUID();
      setPendingKeys((old) => ({ ...old, [identity]: key }));
      await call("/data-requests", {
        method: "POST",
        headers: { "Idempotency-Key": key },
        body: identity,
      });
      setNotice("Request accepted. Status refreshes while processing.");
      setTab("Data requests");
    });
  }
  const date = (value) => new Date(value).toLocaleString();
  const badge = (value) => (
    <span className={"badge " + value.toLowerCase()}>{value}</span>
  );
  const short = (value) => (value ? value.slice(0, 8) : "—");
  if (!session)
    return (
      <main className="login">
        <section className="login-story">
          <div className="brand">
            <span className="brandmark">F</span> FinConsent
          </div>
          <div>
            <span className="eyebrow">CONSENT COMES FIRST</span>
            <h1>
              Financial insights.
              <br />
              Customer control.
            </h1>
            <p>
              A clear path from permission to financial information. Explore a
              complete consent journey with synthetic data.
            </p>
            <div className="journey">
              <span>01 Request</span>
              <span>02 Approve</span>
              <span>03 Access</span>
            </div>
          </div>
          <small>Educational simulation · No real banking connection</small>
        </section>
        <section className="login-panel">
          <form onSubmit={login}>
            <span className="eyebrow">YOUR CONSENT WORKSPACE</span>
            <h2>Welcome back</h2>
            <p className="muted">Choose a demonstration role to get started.</p>
            <div className="role-switch">
              {["lender", "customer", "admin"].map((r) => (
                <button
                  type="button"
                  key={r}
                  className={email.startsWith(r + "@") ? "selected" : ""}
                  onClick={() => setEmail(r + "@finconsent.demo")}
                >
                  {r}
                </button>
              ))}
            </div>
            <label>
              Email address
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </label>
            <label>
              Password
              <input
                type="password"
                autoComplete="current-password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </label>
            <p className="hint">Use DEMO_PASSWORD from your local .env file.</p>
            {error && (
              <div role="alert" className="error">
                {error}
              </div>
            )}
            <button className="primary wide" disabled={busy}>
              {busy ? "Signing in…" : "Sign in →"}
            </button>
            <p className="hint">
              Customer ID is shown on the customer dashboard. Use it when
              requesting consent.
            </p>
          </form>
        </section>
      </main>
    );
  const role = session.user.role;
  const tabs = [
    "Overview",
    "Consents",
    ...(role === "LENDER"
      ? ["New consent", "Data requests"]
      : role === "ADMIN"
        ? ["Data requests", "Users", "Audit logs"]
        : ["Access history"]),
  ];
  return (
    <div className="shell">
      <aside>
        <div className="brand">
          <span className="brandmark">F</span> FinConsent
        </div>
        <div className="workspace-label">{role.toLowerCase()} workspace</div>
        <nav>
          {tabs.map((t, i) => (
            <button
              key={t}
              className={tab === t ? "active" : ""}
              onClick={() => setTab(t)}
            >
              <span>{["◫", "▤", "＋", "▥", "☷", "◎"][i]}</span>
              {t}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <span className="live-dot" /> Synthetic data only
          <p>Your permission. Your control.</p>
        </div>
      </aside>
      <div className="main">
        <header>
          <span>
            Workspace <span className="muted">/ {tab}</span>
          </span>
          <div className="profile">
            <span className="avatar">{session.user.name[0]}</span>
            <span>
              {session.user.name}
              <small>{role}</small>
            </span>
            <button className="text-button" onClick={endSession}>
              Sign out
            </button>
          </div>
        </header>
        <main className="content">
          <div className="page-title">
            <div>
              <span className="eyebrow">FINANCIAL DATA SHARING</span>
              <h1>
                {tab === "Overview" ? "Your workspace, at a glance" : tab}
              </h1>
              <p className="muted">
                {role === "CUSTOMER"
                  ? "Review requests and stay in control of access to your information."
                  : role === "LENDER"
                    ? "Request permission. Track progress. Access authorized insights."
                    : "Inspect users, consent activity, and integration outcomes."}
              </p>
            </div>
            <button disabled={loading || busy} onClick={refresh}>
              {loading ? "Refreshing…" : "↻ Refresh"}
            </button>
          </div>
          {error && (
            <div className="error" role="alert">
              {error}
            </div>
          )}
          {notice && (
            <div className="notice" role="status">
              {notice}
            </div>
          )}
          {role === "CUSTOMER" && (
            <div className="identity">
              Your customer ID <code>{session.user.id}</code>
              <button
                onClick={() =>
                  navigator.clipboard
                    .writeText(session.user.id)
                    .then(() => setNotice("Customer ID copied."))
                    .catch(() =>
                      setError("Copy unavailable; select the ID manually."),
                    )
                }
              >
                Copy
              </button>
            </div>
          )}
          {tab === "Overview" && (
            <>
              <div className="stats">
                <article>
                  <span>Total consents</span>
                  <strong>{consents.length}</strong>
                  <small>All permission requests</small>
                </article>
                <article>
                  <span>Active permissions</span>
                  <strong>
                    {consents.filter((c) => c.status === "ACTIVE").length}
                  </strong>
                  <small>Available for authorized access</small>
                </article>
                <article>
                  <span>Awaiting a decision</span>
                  <strong>
                    {consents.filter((c) => c.status === "PENDING").length}
                  </strong>
                  <small>Customer action required</small>
                </article>
                <article>
                  <span>
                    {role === "CUSTOMER"
                      ? "Recorded activity"
                      : "Completed requests"}
                  </span>
                  <strong>
                    {role === "CUSTOMER"
                      ? audit.length
                      : requests.filter((r) => r.status === "COMPLETED").length}
                  </strong>
                  <small>
                    {role === "CUSTOMER"
                      ? "Latest 200 audit entries"
                      : "Synthetic financial reports"}
                  </small>
                </article>
              </div>
              <div className="flow-card">
                <div>
                  <span className="eyebrow">
                    BUILT AROUND EXPLICIT PERMISSION
                  </span>
                  <h2>A transparent data journey</h2>
                  <p className="muted">
                    Every data access checks ownership, consent status, and
                    expiry.
                  </p>
                </div>
                <div className="flow">
                  <span>
                    <b>1</b>Request consent
                  </span>
                  <i>→</i>
                  <span>
                    <b>2</b>Customer approves
                  </span>
                  <i>→</i>
                  <span>
                    <b>3</b>Bank processes
                  </span>
                  <i>→</i>
                  <span>
                    <b>4</b>Authorized access
                  </span>
                </div>
              </div>
            </>
          )}
          {["Overview", "Consents"].includes(tab) && (
            <section className="panel">
              <div className="panel-heading">
                <h2>
                  {tab === "Overview"
                    ? "Recent consent activity"
                    : "Consent requests"}
                </h2>
                {role === "LENDER" && (
                  <button
                    className="primary"
                    onClick={() => setTab("New consent")}
                  >
                    ＋ New request
                  </button>
                )}
              </div>
              {role === "LENDER" && (
                <label className="simulation">
                  Bank demonstration mode
                  <select
                    value={simulation}
                    onChange={(e) => setSimulation(e.target.value)}
                  >
                    {[
                      "NONE",
                      "FAIL",
                      "TIMEOUT",
                      "UNAVAILABLE",
                      "DUPLICATE",
                    ].map((v) => (
                      <option key={v}>{v}</option>
                    ))}
                  </select>
                </label>
              )}
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Consent / counterparty</th>
                      <th>Purpose & scope</th>
                      <th>Data period</th>
                      <th>Expires</th>
                      <th>Status</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {(tab === "Overview" ? consents.slice(0, 6) : consents).map(
                      (c) => (
                        <tr key={c.id}>
                          <td>
                            <strong>
                              {role === "CUSTOMER"
                                ? c.lenderName
                                : c.customerName}
                            </strong>
                            <small title={c.id}>{short(c.id)}</small>
                          </td>
                          <td>
                            {c.purpose}
                            <small>{c.scope}</small>
                          </td>
                          <td>
                            {c.fromDate}
                            <small>to {c.toDate}</small>
                          </td>
                          <td>{date(c.expiresAt)}</td>
                          <td>{badge(c.status)}</td>
                          <td>
                            <div className="actions">
                              {role === "CUSTOMER" &&
                                c.status === "PENDING" && (
                                  <>
                                    <button
                                      disabled={busy}
                                      className="positive"
                                      onClick={() =>
                                        action(() =>
                                          call(
                                            "/consents/" + c.id + "/approve",
                                            { method: "POST" },
                                          ),
                                        )
                                      }
                                    >
                                      Approve
                                    </button>
                                    <button
                                      disabled={busy}
                                      onClick={() =>
                                        action(() =>
                                          call(
                                            "/consents/" + c.id + "/reject",
                                            { method: "POST" },
                                          ),
                                        )
                                      }
                                    >
                                      Reject
                                    </button>
                                  </>
                                )}
                              {role === "CUSTOMER" && c.status === "ACTIVE" && (
                                <button
                                  disabled={busy}
                                  className="danger"
                                  onClick={() =>
                                    action(() =>
                                      call("/consents/" + c.id + "/revoke", {
                                        method: "POST",
                                      }),
                                    )
                                  }
                                >
                                  Revoke
                                </button>
                              )}
                              {role === "LENDER" && c.status === "ACTIVE" && (
                                <button
                                  disabled={busy}
                                  onClick={() => retrieve(c)}
                                >
                                  Fetch data
                                </button>
                              )}
                            </div>
                          </td>
                        </tr>
                      ),
                    )}
                  </tbody>
                </table>
                {!consents.length && (
                  <div className="empty">
                    No consent requests yet.{" "}
                    {role === "LENDER"
                      ? "Create one to begin the data journey."
                      : "Incoming requests will appear here."}
                  </div>
                )}
              </div>
            </section>
          )}
          {tab === "New consent" && (
            <section className="panel form-panel">
              <h2>Request financial data access</h2>
              <p className="muted">
                The customer must explicitly approve before data can be
                requested.
              </p>
              <form onSubmit={createConsent}>
                <label>
                  Customer ID
                  <input
                    required
                    value={customerId}
                    onChange={(e) => setCustomerId(e.target.value)}
                    placeholder="UUID from the customer workspace"
                  />
                </label>
                <label>
                  Purpose
                  <input
                    required
                    maxLength={255}
                    value={purpose}
                    onChange={(e) => setPurpose(e.target.value)}
                  />
                </label>
                <label>
                  Data scope
                  <select
                    value={scope}
                    onChange={(e) => setScope(e.target.value)}
                  >
                    <option>TRANSACTIONS</option>
                    <option>BALANCES</option>
                  </select>
                </label>
                <div className="form-row">
                  <label>
                    From date
                    <input
                      type="date"
                      required
                      value={fromDate}
                      onChange={(e) => setFromDate(e.target.value)}
                    />
                  </label>
                  <label>
                    To date
                    <input
                      type="date"
                      required
                      value={toDate}
                      onChange={(e) => setToDate(e.target.value)}
                    />
                  </label>
                </div>
                <label>
                  Permission expires (local time)
                  <input
                    type="datetime-local"
                    required
                    value={expiresAt}
                    onChange={(e) => setExpiresAt(e.target.value)}
                  />
                </label>
                <button className="primary" disabled={busy}>
                  {busy ? "Sending…" : "Send consent request →"}
                </button>
              </form>
            </section>
          )}
          {tab === "Data requests" && (
            <section className="panel">
              <div className="panel-heading">
                <h2>Financial data requests</h2>
                <span className="muted">Refreshes while processing</span>
              </div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Request</th>
                      <th>Scope / period</th>
                      <th>Created</th>
                      <th>Status</th>
                      <th>Details</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {requests.map((r) => (
                      <tr key={r.id}>
                        <td title={r.id}>
                          {short(r.id)}
                          <small>Consent {short(r.consentId)}</small>
                        </td>
                        <td>
                          {r.scope}
                          <small>
                            {r.fromDate} → {r.toDate}
                          </small>
                        </td>
                        <td>{date(r.createdAt)}</td>
                        <td>{badge(r.status)}</td>
                        <td>{r.failureReason || "—"}</td>
                        <td>
                          {role === "LENDER" && r.status === "COMPLETED" && (
                            <button
                              disabled={busy}
                              onClick={() =>
                                action(async () => {
                                  setFinancial(null);
                                  setFinancial(
                                    await call(
                                      "/data-requests/" + r.id + "/data",
                                    ),
                                  );
                                })
                              }
                            >
                              View data
                            </button>
                          )}
                          {role === "LENDER" && r.status === "PENDING" && (
                            <button
                              disabled={busy}
                              onClick={() =>
                                action(() =>
                                  call("/data-requests/" + r.id + "/dispatch", {
                                    method: "POST",
                                  }),
                                )
                              }
                            >
                              Resume
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {!requests.length && (
                  <div className="empty">
                    Approve a consent, then use Fetch data to create a request.
                  </div>
                )}
              </div>
            </section>
          )}
          {financial && tab === "Data requests" && (
            <section className="panel financial">
              <div className="panel-heading">
                <h2>Synthetic account report</h2>
                <button onClick={() => setFinancial(null)}>Close report</button>
              </div>
              <div className="balance">
                <span>Available balance · {financial.accountId}</span>
                <strong>
                  {new Intl.NumberFormat("en-IN", {
                    style: "currency",
                    currency: financial.currency,
                  }).format(financial.balance)}
                </strong>
                <small>Synthetic demonstration data</small>
              </div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Date</th>
                      <th>Merchant</th>
                      <th>Description</th>
                      <th>Type</th>
                      <th>Amount (INR)</th>
                    </tr>
                  </thead>
                  <tbody>
                    {financial.transactions.map((t, i) => (
                      <tr key={i}>
                        <td>{t.date}</td>
                        <td>{t.merchant}</td>
                        <td>{t.description}</td>
                        <td>{badge(t.type)}</td>
                        <td>
                          {t.amount.toLocaleString("en-IN", {
                            minimumFractionDigits: 2,
                          })}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {!financial.transactions.length && (
                  <div className="empty">
                    This balance-only report contains no transactions.
                  </div>
                )}
              </div>
              <p className="hint">
                Revocation blocks future reads. Information already displayed or
                downloaded cannot be erased remotely. Close this report when
                finished.
              </p>
            </section>
          )}
          {tab === "Users" && (
            <section className="panel">
              <h2>Demonstration users</h2>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Name</th>
                      <th>Email</th>
                      <th>Role</th>
                      <th>User ID</th>
                    </tr>
                  </thead>
                  <tbody>
                    {users.map((u) => (
                      <tr key={u.id}>
                        <td>{u.name}</td>
                        <td>{u.email}</td>
                        <td>{badge(u.role)}</td>
                        <td>
                          <code>{u.id}</code>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          )}
          {["Audit logs", "Access history"].includes(tab) && (
            <section className="panel">
              <h2>
                {role === "CUSTOMER"
                  ? "Your consent and access history"
                  : "Application audit trail"}
              </h2>
              <p className="muted">
                Latest 200 records. Identifiers and outcomes only.
              </p>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Time</th>
                      <th>Action</th>
                      <th>Outcome</th>
                      <th>Actor</th>
                      <th>Consent / request</th>
                    </tr>
                  </thead>
                  <tbody>
                    {audit.map((a) => (
                      <tr key={a.id}>
                        <td>{date(a.createdAt)}</td>
                        <td>{a.action}</td>
                        <td>{a.outcome}</td>
                        <td title={a.actorId}>{short(a.actorId)}</td>
                        <td
                          title={
                            (a.consentId || "") + " / " + (a.requestId || "")
                          }
                        >
                          {short(a.consentId)} / {short(a.requestId)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {!audit.length && (
                  <div className="empty">No recorded activity yet.</div>
                )}
              </div>
            </section>
          )}
          <footer>
            FinConsent · Educational Account Aggregator simulation{" "}
            <span>No real accounts. No regulatory compliance claim.</span>
          </footer>
        </main>
      </div>
    </div>
  );
}
createRoot(document.getElementById("root")).render(<App />);
