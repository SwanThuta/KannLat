import { useEffect, useState, type FormEvent } from "react";
import { createRoot } from "react-dom/client";
import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type User } from "firebase/auth";
import { collection, doc, onSnapshot, serverTimestamp, writeBatch } from "firebase/firestore";
import { auth, db, usingEmulators } from "./firebase";
import { label, type Language, type Translate } from "./localization";
import { useLiveRows } from "./liveRows";
import { SosPortal, AuditTrail } from "./SosPortal";
import "./style.css";

type Application = { id: string; name: string; requesterName: string; email: string; status: string };
type Organization = { id: string; name: string; isActive: boolean; verificationStatus: string };
type Member = { id: string; name: string; email: string; organizationId: string; role: string; verificationStatus: string; isActive: boolean };
type Message = [string, string];
type Page = "monitor" | "review" | "organizations" | "accounts" | "audit";

function App() {
  const [language, setLanguage] = useState<Language>(() => localStorage.getItem("kannlat-language") === "my" ? "my" : "en");
  const t: Translate = (en, my) => language === "my" ? my : en;
  const [user, setUser] = useState<User | null>(null);
  const [authorized, setAuthorized] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<Message | null>(null);
  const [busy, setBusy] = useState(false);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [page, setPage] = useState<Page>("monitor");

  useEffect(() => {
    document.documentElement.lang = language;
    localStorage.setItem("kannlat-language", language);
  }, [language]);

  useEffect(() => {
    let stopAdmin = () => {};
    const stopAuth = onAuthStateChanged(auth, (current) => {
      stopAdmin();
      setUser(current); setAuthorized(false); setPage("monitor");
      setLoading(!!current);
      if (!current) return;
      if (current.isAnonymous) {
        setError(["Administrator access is required.", "စီမံသူ ဝင်ရောက်ခွင့် လိုအပ်ပါသည်။"]);
        void signOut(auth);
        return;
      }
      stopAdmin = onSnapshot(doc(db, "admins", current.uid), { includeMetadataChanges: true }, (snapshot) => {
        if (snapshot.metadata.fromCache) {
          setAuthorized(false); setLoading(true);
          return;
        }
        const admin = snapshot.data();
        const active = admin?.role === "PLATFORM_ADMIN" && admin.isActive === true;
        setAuthorized(active); setLoading(false);
        if (!active) {
          setError(["This account does not have active platform administrator access.", "ဤအကောင့်တွင် လက်ရှိ ပလက်ဖောင်းစီမံသူ ဝင်ရောက်ခွင့် မရှိပါ။"]);
          void signOut(auth);
        }
      }, () => {
        setAuthorized(false); setLoading(false);
        setError(["Could not verify administrator access. Check your connection.", "စီမံသူ ဝင်ရောက်ခွင့် မစစ်ဆေးနိုင်ပါ။ ချိတ်ဆက်မှုကို စစ်ဆေးပါ။"]);
        void signOut(auth);
      });
    });
    return () => { stopAdmin(); stopAuth(); };
  }, []);

  async function login(event: FormEvent) {
    event.preventDefault(); setBusy(true); setError(null);
    try {
      await signInWithEmailAndPassword(auth, email.trim(), password);
      setPassword("");
    } catch {
      setError(["Sign-in failed. Check your credentials or connection.", "ဝင်ရောက်မှု မအောင်မြင်ပါ။ အကောင့်အချက်အလက် သို့မဟုတ် ချိတ်ဆက်မှု စစ်ဆေးပါ။"]);
    } finally { setBusy(false); }
  }

  return <main>
    <header><span className="brand"><img src="/kannlat-logo.jpg" alt="" />KANNLAT</span><div className="actions"><label className="language-label">
      {t("Language", "ဘာသာစကား")}<select aria-label={t("Language", "ဘာသာစကား")} value={language} onChange={(e) => setLanguage(e.target.value as Language)}>
        <option value="en">English</option><option value="my">မြန်မာ</option>
      </select></label>
      {user && <button className="secondary" onClick={() => { setError(null); void signOut(auth); }}>{t("Sign out", "ထွက်ပါ")}</button>}
    </div></header>
    <section>
      <div className="report-meta"><h1>{t("Admin portal", "စီမံခန့်ခွဲမှု ပေါ်တယ်")}</h1>
      <span className="status">{usingEmulators ? t("Local emulators", "စမ်းသပ်စနစ်") : t("Firebase project", "Firebase ပရောဂျက်")}</span></div>
      {error && <p role="alert" className="error">{t(...error)}</p>}
      {loading ? <p role="status">{t("Checking administrator access…", "စီမံသူ ဝင်ရောက်ခွင့် စစ်ဆေးနေသည်…")}</p> : !authorized || !user ? (
        <form onSubmit={login}>
          <h2>{t("Administrator sign-in", "စီမံသူ ဝင်ရောက်ရန်")}</h2>
          <label>{t("Email", "အီးမေးလ်")}<input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} /></label>
          <label>{t("Password", "စကားဝှက်")}<input type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} /></label>
          <button disabled={busy}>{t("Sign in", "ဝင်ရောက်ပါ")}</button>
        </form>
      ) : <AuthorizedPortal key={user.uid} uid={user.uid} t={t} page={page} setPage={setPage} />}
    </section>
  </main>;
}

function AuthorizedPortal({ uid, t, page, setPage }: { uid: string; t: Translate; page: Page; setPage: (page: Page) => void }) {
  const orgData = useLiveRows<Organization>("organizations");
  const memberData = useLiveRows<Member>("rescueMembers");
  const applicationData = useLiveRows<Application>(page === "organizations" ? "organizationRequests" : null);
  const organizations = orgData.rows;
  const members = memberData.rows;
  const applications = applicationData.rows.filter((row) => row.status === "PENDING");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<Message | null>(null);
  const tabs: [Page, string][] = [
    ["monitor", t("SOS monitoring", "SOS စောင့်ကြည့်မှု")], ["review", t("Review queue", "စိစစ်ရန် စာရင်း")],
    ["organizations", t("Organizations", "အဖွဲ့အစည်းများ")], ["accounts", t("Staff accounts", "ဝန်ထမ်း အကောင့်များ")],
    ["audit", t("Audit trail", "စီမံမှု မှတ်တမ်း")],
  ];
  const orgNames = Object.fromEntries(organizations.map((row) => [row.id, row.name ?? row.id]));
  const memberNames = Object.fromEntries(members.map((row) => [row.id, row.name ?? row.id]));

  async function review(application: Application, approve: boolean) {
    if (!window.confirm(`${approve ? t("Verify", "အတည်ပြု") : t("Reject", "ငြင်းပယ်")} ${application.name}?`)) return;
    setBusy(true); setError(null);
    try {
      const batch = writeBatch(db);
      const timestamp = serverTimestamp();
      batch.update(doc(db, "organizationRequests", application.id), {
        status: approve ? "VERIFIED" : "REJECTED", reviewedBy: uid, reviewedAt: timestamp,
      });
      if (approve) {
        batch.set(doc(db, "organizations", application.id), {
          name: application.name, verificationStatus: "VERIFIED", isActive: true, createdAt: timestamp,
        });
        batch.set(doc(db, "rescueMembers", application.id), {
          name: application.requesterName, email: application.email, organizationId: application.id,
          role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true, createdAt: timestamp,
        });
      }
      batch.set(doc(db, "auditEvents", `organization_${application.id}`), {
        actorUid: uid, action: approve ? "ORG_VERIFIED" : "ORG_REJECTED", targetId: application.id,
        organizationId: application.id, createdAt: timestamp,
      });
      await batch.commit();
    } catch {
      setError(["Review could not be saved. Check current status and try again.", "စိစစ်မှု မသိမ်းနိုင်ပါ။ လက်ရှိအခြေအနေ စစ်ဆေးပြီး ထပ်ကြိုးစားပါ။"]);
    } finally { setBusy(false); }
  }

  async function setAccess(kind: "organization" | "account", id: string, organizationId: string, active: boolean, name: string) {
    if (kind === "account" && id === uid) return;
    if (!window.confirm(`${active ? t("Restore access", "ဝင်ရောက်ခွင့် ပြန်ဖွင့်") : t("Suspend access", "ဝင်ရောက်ခွင့် ဆိုင်းငံ့")} — ${name}?`)) return;
    setBusy(true); setError(null);
    try {
      const batch = writeBatch(db);
      const event = doc(collection(db, "auditEvents"));
      batch.update(doc(db, kind === "organization" ? "organizations" : "rescueMembers", id), { isActive: active, auditEventId: event.id });
      const action = kind === "organization" ? (active ? "ORG_RESTORED" : "ORG_SUSPENDED") :
        (active ? "ACCOUNT_RESTORED" : "ACCOUNT_SUSPENDED");
      batch.set(event, { actorUid: uid, action, targetId: id, organizationId, createdAt: serverTimestamp() });
      await batch.commit();
    } catch {
      setError(["Access change failed. Check current status and try again.", "ဝင်ရောက်ခွင့် ပြောင်းလဲမှု မအောင်မြင်ပါ။ လက်ရှိအခြေအနေ စစ်ဆေးပြီး ထပ်ကြိုးစားပါ။"]);
    } finally { setBusy(false); }
  }

  const loadingMessage = (state: string) => state === "ready" ? null :
    <p role="status">{state === "loading" ? t("Waiting for server data…", "ဆာဗာအချက်အလက် စောင့်ဆိုင်းနေသည်…") :
      t("Data unavailable. Check access and connection.", "အချက်အလက် မရနိုင်ပါ။ ဝင်ရောက်ခွင့်နှင့် ချိတ်ဆက်မှု စစ်ဆေးပါ။")}</p>;

  return <>
    <nav aria-label={t("Administration", "စီမံခန့်ခွဲမှု")}>{tabs.map(([id, title]) =>
      <button key={id} className={page === id ? "nav-active" : "secondary"} aria-current={page === id ? "page" : undefined}
        onClick={() => { setPage(id); setError(null); }}>{title}</button>)}</nav>
    {error && <p role="alert" className="error">{t(...error)}</p>}
    {(page === "monitor" || page === "review") && <SosPortal key={page} t={t} uid={uid} queue={page === "review"}
      organizations={orgNames} members={memberNames} />}
    {page === "audit" && <AuditTrail t={t} />}
    {page === "organizations" && <>
      <h2>{t("Organization requests", "အဖွဲ့အစည်း တောင်းဆိုချက်များ")}</h2>
      <p>{t("Verify the organization and its representative before approving.", "လက်ခံမှုမပြုမီ အဖွဲ့အစည်းနှင့် ကိုယ်စားလှယ်ကို စစ်ဆေးပါ။")}</p>
      {loadingMessage(applicationData.state)}
      {applicationData.state === "ready" && !applications.length && <p>{t("No pending requests.", "စောင့်ဆိုင်းနေသော တောင်းဆိုချက် မရှိပါ။")}</p>}
      {applications.map((application) => <article key={application.id}>
        <h3>{application.name}</h3><p>{application.requesterName} · {application.email}</p>
        <div className="actions"><button disabled={busy} onClick={() => void review(application, true)}>{t("Verify", "အတည်ပြု")}</button>
        <button className="secondary" disabled={busy} onClick={() => void review(application, false)}>{t("Reject", "ငြင်းပယ်")}</button></div>
      </article>)}
      <h2>{t("Organizations", "အဖွဲ့အစည်းများ")}</h2>{loadingMessage(orgData.state)}
      {orgData.state === "ready" && !organizations.length && <p>{t("No organizations.", "အဖွဲ့အစည်း မရှိပါ။")}</p>}
      {organizations.map((organization) => <article key={organization.id}>
        <h3>{organization.name ?? organization.id}</h3>
        <p>{label(organization.verificationStatus, t)} · {organization.isActive ? t("Active", "အသုံးပြုနိုင်") : t("Suspended", "ဆိုင်းငံ့ထား")}</p>
        {organization.verificationStatus === "VERIFIED" && <button className="secondary" disabled={busy} onClick={() =>
          void setAccess("organization", organization.id, organization.id, !organization.isActive, organization.name ?? organization.id)}>
          {organization.isActive ? t("Suspend organization", "အဖွဲ့အစည်း ဆိုင်းငံ့") : t("Restore organization", "အဖွဲ့အစည်း ပြန်ဖွင့်")}</button>}
      </article>)}
    </>}
    {page === "accounts" && <>
      <h2>{t("Staff accounts", "ဝန်ထမ်း အကောင့်များ")}</h2>{loadingMessage(memberData.state)}
      {memberData.state === "ready" && !members.length && <p>{t("No staff accounts.", "ဝန်ထမ်း အကောင့် မရှိပါ။")}</p>}
      {members.map((member) => <article key={member.id}>
        <h3>{member.name ?? member.id}</h3><p>{member.email} · {label(member.role, t)} · {orgNames[member.organizationId] ?? member.organizationId}</p>
        <p>{label(member.verificationStatus, t)} · {member.isActive ? t("Active", "အသုံးပြုနိုင်") : t("Inactive", "အသုံးမပြုနိုင်")}</p>
        {member.verificationStatus === "APPROVED" && member.id !== uid && <button className="secondary" disabled={busy} onClick={() =>
          void setAccess("account", member.id, member.organizationId, !member.isActive, member.name ?? member.id)}>
          {member.isActive ? t("Suspend account", "အကောင့် ဆိုင်းငံ့") : t("Restore account", "အကောင့် ပြန်ဖွင့်")}</button>}
      </article>)}
    </>}
  </>;
}

createRoot(document.getElementById("root")!).render(<App />);
